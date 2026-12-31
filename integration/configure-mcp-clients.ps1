[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $InstallRoot,

    [ValidateSet('Install', 'Uninstall', 'Detect', 'Roots')]
    [string] $Action = 'Install',

    [switch] $CopilotJetBrains,
    [switch] $CopilotCli,
    [switch] $ClaudeCode,
    [switch] $ClaudeDesktop,
    [switch] $Codex,
    [switch] $Strict,

    # Install: return what each selected client holds once the run is over. 'current': the requested values; 'kept': another
    # entry, which was read; 'absent': no entry. A client that is not returned, or 'unverified', could not be examined.
    [switch] $PassThru,

    [ValidateRange(1, 300)]
    [int] $NativeCommandTimeoutSeconds = 20,

    [string] $DataRoot = '',
    [string] $ConfigRoot = '',
    [string] $StatePath = '',
    [string] $LogPath = '',
    [string] $BackupRoot = '',
    [string] $CopilotJetBrainsConfigPath = '',
    [string] $ClaudeDesktopConfigPath = '',

    # Detect and Roots: where to write the INI report the installer wizard reads via GetIniString.
    [string] $Out = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

# Started from a PowerShell 7 terminal, Windows PowerShell inherits that edition's module path and would load modules
# it cannot run (Expand-Archive, Get-FileHash): the modules of the running edition come first.
$env:PSModulePath = (Join-Path $PSHOME 'Modules') + ';' + $env:PSModulePath

if ($env:OS -ne 'Windows_NT') {
    throw 'MORPHEUS native MCP client integration currently targets Windows hosts. See docs/user/MCP_CLIENTS.md for Linux manual configuration.'
}

$InstallRoot = [System.IO.Path]::GetFullPath($InstallRoot)
$MorpheusExe = Join-Path $InstallRoot 'morpheus.exe'
if ($Action -eq 'Install' -and -not (Test-Path -LiteralPath $MorpheusExe -PathType Leaf)) {
    throw "MORPHEUS native executable not found: $MorpheusExe"
}

$LocalAppData = [Environment]::GetFolderPath('LocalApplicationData')
$RoamingAppData = [Environment]::GetFolderPath('ApplicationData')

# Claude Desktop ships both as a classic per-user installer (%APPDATA%\Claude) and, on some Windows machines,
# as an MSIX/Store package whose real profile lives under %LOCALAPPDATA%\Packages\<package family>. Checking only
# the classic path misreports a Store install as absent. A Packages\Claude_* directory outlives the uninstall of
# its package, so its presence proves nothing: the MSIX profile is chosen only when its package family is
# registered for the current user (one installed package under the AppModel repository family key). Defined this
# early because it must run before the parameter-defaulting block below, and PowerShell does not hoist functions.
$PackageFamiliesKey = 'HKCU:\Software\Classes\Local Settings\Software\Microsoft\Windows\CurrentVersion\AppModel\Repository\Families'

function Resolve-ClaudeDesktopConfigPath(
    [string] $LocalAppDataRoot,
    [string] $RoamingAppDataRoot,
    [string] $PackageFamiliesRoot
) {
    $PackagesDir = Join-Path $LocalAppDataRoot 'Packages'
    if (Test-Path -LiteralPath $PackagesDir -PathType Container) {
        $Candidates = @(Get-ChildItem -LiteralPath $PackagesDir -Directory -Filter 'Claude_*' -ErrorAction SilentlyContinue |
            Sort-Object -Property Name)
        foreach ($MsixDir in $Candidates) {
            $FamilyKey = Join-Path $PackageFamiliesRoot $MsixDir.Name
            $Registered = (Test-Path -LiteralPath $FamilyKey) -and
                (@(Get-ChildItem -LiteralPath $FamilyKey -ErrorAction SilentlyContinue).Count -gt 0)
            if (-not $Registered) { continue }
            $MsixConfig = Join-Path $MsixDir.FullName 'LocalCache\Roaming\Claude\claude_desktop_config.json'
            if (Test-Path -LiteralPath (Split-Path -Parent $MsixConfig) -PathType Container) {
                return $MsixConfig
            }
        }
    }
    return Join-Path $RoamingAppDataRoot 'Claude\claude_desktop_config.json'
}

if ([string]::IsNullOrWhiteSpace($DataRoot)) {
    $DataRoot = Join-Path $LocalAppData 'MORPHEUS\data'
}
if ([string]::IsNullOrWhiteSpace($ConfigRoot)) {
    $ConfigRoot = Join-Path $LocalAppData 'MORPHEUS\config'
}
$DataRoot = [System.IO.Path]::GetFullPath($DataRoot)
$ConfigRoot = [System.IO.Path]::GetFullPath($ConfigRoot)

if ([string]::IsNullOrWhiteSpace($StatePath)) {
    $StatePath = Join-Path $LocalAppData 'MORPHEUS\mcp-client-integrations.json'
}
if ([string]::IsNullOrWhiteSpace($LogPath)) {
    $LogPath = Join-Path $LocalAppData 'MORPHEUS\mcp-clients.log'
}
if ([string]::IsNullOrWhiteSpace($BackupRoot)) {
    $BackupRoot = Join-Path $LocalAppData 'MORPHEUS\backups\mcp-clients'
}
if ([string]::IsNullOrWhiteSpace($CopilotJetBrainsConfigPath)) {
    $CopilotJetBrainsConfigPath = Join-Path $LocalAppData 'github-copilot\intellij\mcp.json'
}
if ([string]::IsNullOrWhiteSpace($ClaudeDesktopConfigPath)) {
    $ClaudeDesktopConfigPath = Resolve-ClaudeDesktopConfigPath -LocalAppDataRoot $LocalAppData `
        -RoamingAppDataRoot $RoamingAppData -PackageFamiliesRoot $PackageFamiliesKey
}

$StatePath = [System.IO.Path]::GetFullPath($StatePath)
$LogPath = [System.IO.Path]::GetFullPath($LogPath)
$BackupRoot = [System.IO.Path]::GetFullPath($BackupRoot)
$CopilotJetBrainsConfigPath = [System.IO.Path]::GetFullPath($CopilotJetBrainsConfigPath)
$ClaudeDesktopConfigPath = [System.IO.Path]::GetFullPath($ClaudeDesktopConfigPath)

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $LogPath) | Out-Null

function Write-IntegrationLog([string] $Message) {
    $Line = '{0} {1}' -f ([DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')), $Message
    Add-Content -LiteralPath $LogPath -Value $Line -Encoding UTF8
}

function Fail-Or-Warn([string] $Message) {
    Write-IntegrationLog "WARN $Message"
    if ($Strict) {
        throw $Message
    }
    Write-Warning $Message
}

function Read-JsonObject([string] $Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        return [pscustomobject]@{}
    }
    $Raw = [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::UTF8)
    if ([string]::IsNullOrWhiteSpace($Raw)) {
        return [pscustomobject]@{}
    }
    try {
        $Value = $Raw | ConvertFrom-Json
        if ($null -eq $Value) {
            return [pscustomobject]@{}
        }
        return $Value
    }
    catch {
        throw "Invalid JSON configuration '$Path': $($_.Exception.Message)"
    }
}

function Format-JsonText([string] $Json) {
    if ([string]::IsNullOrWhiteSpace($Json)) {
        return $Json
    }

    $Builder = New-Object System.Text.StringBuilder
    $Indent = 0
    $InString = $false
    $Escaped = $false

    for ($Index = 0; $Index -lt $Json.Length; $Index++) {
        $Char = $Json[$Index]
        if ($InString) {
            [void]$Builder.Append($Char)
            if ($Escaped) {
                $Escaped = $false
            }
            elseif ($Char -eq '\') {
                $Escaped = $true
            }
            elseif ($Char -eq '"') {
                $InString = $false
            }
            continue
        }

        switch ($Char) {
            '"' {
                $InString = $true
                [void]$Builder.Append($Char)
            }
            '{' {
                [void]$Builder.Append($Char)
                $Indent++
                $Next = if ($Index + 1 -lt $Json.Length) { $Json[$Index + 1] } else { [char]0 }
                if ($Next -ne '}') {
                    [void]$Builder.Append([Environment]::NewLine)
                    [void]$Builder.Append('  ' * $Indent)
                }
            }
            '[' {
                [void]$Builder.Append($Char)
                $Indent++
                $Next = if ($Index + 1 -lt $Json.Length) { $Json[$Index + 1] } else { [char]0 }
                if ($Next -ne ']') {
                    [void]$Builder.Append([Environment]::NewLine)
                    [void]$Builder.Append('  ' * $Indent)
                }
            }
            '}' {
                $Indent--
                $Previous = if ($Index -gt 0) { $Json[$Index - 1] } else { [char]0 }
                if ($Previous -ne '{') {
                    [void]$Builder.Append([Environment]::NewLine)
                    [void]$Builder.Append('  ' * $Indent)
                }
                [void]$Builder.Append($Char)
            }
            ']' {
                $Indent--
                $Previous = if ($Index -gt 0) { $Json[$Index - 1] } else { [char]0 }
                if ($Previous -ne '[') {
                    [void]$Builder.Append([Environment]::NewLine)
                    [void]$Builder.Append('  ' * $Indent)
                }
                [void]$Builder.Append($Char)
            }
            ',' {
                [void]$Builder.Append($Char)
                [void]$Builder.Append([Environment]::NewLine)
                [void]$Builder.Append('  ' * $Indent)
            }
            ':' {
                [void]$Builder.Append(': ')
            }
            default {
                if (-not [char]::IsWhiteSpace($Char)) {
                    [void]$Builder.Append($Char)
                }
            }
        }
    }
    return $Builder.ToString()
}

function Write-JsonObject([string] $Path, [object] $Value) {
    $Parent = Split-Path -Parent $Path
    if (-not [string]::IsNullOrWhiteSpace($Parent)) {
        New-Item -ItemType Directory -Force -Path $Parent | Out-Null
    }
    $CompactJson = $Value | ConvertTo-Json -Depth 32 -Compress
    $Json = Format-JsonText -Json $CompactJson
    [System.IO.File]::WriteAllText($Path, $Json + [Environment]::NewLine, [System.Text.UTF8Encoding]::new($false))
}

function Ensure-ObjectProperty([object] $Root, [string] $Name) {
    $Property = $Root.PSObject.Properties[$Name]
    if ($null -eq $Property -or $null -eq $Property.Value) {
        $Container = [pscustomobject]@{}
        $Root | Add-Member -MemberType NoteProperty -Name $Name -Value $Container -Force
        return $Container
    }
    return $Property.Value
}

function Get-ObjectPropertyValue([object] $Root, [string] $Name) {
    if ($null -eq $Root) {
        return $null
    }
    $Property = $Root.PSObject.Properties[$Name]
    if ($null -eq $Property) {
        return $null
    }
    return $Property.Value
}

function Backup-Configuration([string] $ClientId, [string] $Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        return ''
    }
    $Stamp = [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmssfff')
    $Directory = Join-Path $BackupRoot $Stamp
    New-Item -ItemType Directory -Force -Path $Directory | Out-Null
    $SafeName = ($ClientId -replace '[^A-Za-z0-9_.-]', '_') + '-' + [System.IO.Path]::GetFileName($Path)
    $Backup = Join-Path $Directory $SafeName
    Copy-Item -LiteralPath $Path -Destination $Backup -Force
    Write-IntegrationLog "BACKUP client=$ClientId source='$Path' target='$Backup'"
    return $Backup
}

function New-MorpheusServerConfig {
    return [pscustomobject][ordered]@{
        command = $MorpheusExe
        args = @('mcp', '--stdio')
        env = [pscustomobject][ordered]@{
            MORPHEUS_DATA_DIR = $DataRoot
            MORPHEUS_CONFIG_DIR = $ConfigRoot
        }
    }
}

# The registry is the only proof of which entries MORPHEUS wrote. One that cannot be read is kept as it is, and nothing is
# written: neither the registry, which would forget the entries it described, nor a client.
$ManagedEntries = @()
$RegistryDataRoot = ''
$RegistryConfigRoot = ''
$RegistryUnread = $false
if (Test-Path -LiteralPath $StatePath -PathType Leaf) {
    try {
        $ExistingState = Read-JsonObject -Path $StatePath
        $ManagedEntries = @(Get-ObjectPropertyValue -Root $ExistingState -Name 'clients' | Where-Object { $null -ne $_ })
        if ($ManagedEntries.Count -eq 0 -or
                @($ManagedEntries | Where-Object { [string]::IsNullOrWhiteSpace([string](Get-ObjectPropertyValue -Root $_ -Name 'id')) }).Count -gt 0) {
            throw "it names no client."
        }
        $RegistryDataRoot = [string](Get-ObjectPropertyValue -Root $ExistingState -Name 'dataRoot')
        $RegistryConfigRoot = [string](Get-ObjectPropertyValue -Root $ExistingState -Name 'configRoot')
    }
    catch {
        $ManagedEntries = @()
        $RegistryUnread = $true
        Fail-Or-Warn ("The registry of the MCP clients, '$StatePath', cannot be read: $($_.Exception.Message) It was kept, and no client is " +
            'changed. Repair it, or move it away: the entries it described then no longer belong to MORPHEUS.')
    }
}

function Get-ManagedEntry([string] $Id) {
    return $script:ManagedEntries | Where-Object { $_.id -eq $Id } | Select-Object -First 1
}

function Get-EntryOwnership([object] $Entry) {
    if ($null -ne $Entry -and $Entry.PSObject.Properties['ownership']) {
        return [string]$Entry.ownership
    }
    return 'managed'
}

function Test-ClientCarriesRoots([string] $Data, [string] $Config) {
    return @($script:ManagedEntries | Where-Object {
            ([string](Get-ObjectPropertyValue -Root $_ -Name 'dataRoot')).Equals($Data, [StringComparison]::OrdinalIgnoreCase) -and
            ([string](Get-ObjectPropertyValue -Root $_ -Name 'configRoot')).Equals($Config, [StringComparison]::OrdinalIgnoreCase) }).Count -gt 0
}

# The roots at the head of the registry are those a wizard that remembers none starts from: they are the ones of a client. The
# requested ones come first, then those already there, then those of the last client written.
function Save-ManagedState {
    if ($script:ManagedEntries.Count -eq 0) {
        Remove-Item -LiteralPath $StatePath, "$StatePath.new" -Force -ErrorAction SilentlyContinue
        return
    }
    if (Test-ClientCarriesRoots $DataRoot $ConfigRoot) {
        $script:RegistryDataRoot = $DataRoot
        $script:RegistryConfigRoot = $ConfigRoot
    }
    elseif (-not (Test-ClientCarriesRoots $script:RegistryDataRoot $script:RegistryConfigRoot)) {
        $Last = $script:ManagedEntries[-1]
        $script:RegistryDataRoot = [string](Get-ObjectPropertyValue -Root $Last -Name 'dataRoot')
        $script:RegistryConfigRoot = [string](Get-ObjectPropertyValue -Root $Last -Name 'configRoot')
    }
    $State = [pscustomobject][ordered]@{
        formatVersion = 1
        updatedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
        installRoot = $InstallRoot
        dataRoot = $script:RegistryDataRoot
        configRoot = $script:RegistryConfigRoot
        clients = @($script:ManagedEntries)
    }
    # Written beside and put in place in one step: a run stopped while it writes leaves the previous registry whole.
    # Should the replacement fail with the previous one already gone, the new copy is the only registry left: it takes its place.
    $Written = "$StatePath.new"
    $Whole = $false
    try {
        Write-JsonObject -Path $Written -Value $State
        $Whole = $true
        if (Test-Path -LiteralPath $StatePath -PathType Leaf) { [System.IO.File]::Replace($Written, $StatePath, [NullString]::Value) }
        else { [System.IO.File]::Move($Written, $StatePath) }
    }
    finally {
        if ($Whole -and (Test-Path -LiteralPath $Written) -and -not (Test-Path -LiteralPath $StatePath)) { [System.IO.File]::Move($Written, $StatePath) }
        else { Remove-Item -LiteralPath $Written -Force -ErrorAction SilentlyContinue }
    }
}

# The registry outlives a run: what it says of a client proves nothing of what this run found there.
$Outcomes = [ordered]@{}

function Upsert-ManagedEntry([object] $Entry) {
    $script:ManagedEntries = @($script:ManagedEntries | Where-Object { $_.id -ne $Entry.id }) + @($Entry)
    Save-ManagedState
    $script:Outcomes[[string]$Entry.id] = 'current'
}

function Remove-ManagedEntry([string] $Id) {
    $script:ManagedEntries = @($script:ManagedEntries | Where-Object { $_.id -ne $Id })
    Save-ManagedState
}

function Test-PropertyNames([object] $Value, [string[]] $Names) {
    if ($null -eq $Value) { return $false }
    $Found = @($Value.PSObject.Properties | ForEach-Object { $_.Name })
    return $Found.Count -eq $Names.Count -and @($Found | Where-Object { $_ -cnotin $Names }).Count -eq 0
}

# The entry starts the same program on the same roots, whatever else its user added.
function Test-JsonEntryCarries([object] $Entry, [object] $Current) {
    if ($null -eq $Current) { return $false }
    $CurrentCommand = [string](Get-ObjectPropertyValue -Root $Current -Name 'command')
    if ([string]::IsNullOrWhiteSpace($CurrentCommand) -or
            -not $CurrentCommand.Equals([string]$Entry.command, [StringComparison]::OrdinalIgnoreCase)) {
        return $false
    }
    $CurrentArgs = @(Get-ObjectPropertyValue -Root $Current -Name 'args')
    if ($CurrentArgs.Count -ne 2 -or [string]$CurrentArgs[0] -ne 'mcp' -or [string]$CurrentArgs[1] -ne '--stdio') {
        return $false
    }
    $CurrentEnv = Get-ObjectPropertyValue -Root $Current -Name 'env'
    $CurrentData = [string](Get-ObjectPropertyValue -Root $CurrentEnv -Name 'MORPHEUS_DATA_DIR')
    $CurrentConfig = [string](Get-ObjectPropertyValue -Root $CurrentEnv -Name 'MORPHEUS_CONFIG_DIR')
    $ExpectedData = if ($Entry.PSObject.Properties['dataRoot']) { [string]$Entry.dataRoot } else { $DataRoot }
    $ExpectedConfig = if ($Entry.PSObject.Properties['configRoot']) { [string]$Entry.configRoot } else { $ConfigRoot }
    return -not [string]::IsNullOrWhiteSpace($CurrentData) -and
            -not [string]::IsNullOrWhiteSpace($CurrentConfig) -and
            $CurrentData.Equals($ExpectedData, [StringComparison]::OrdinalIgnoreCase) -and
            $CurrentConfig.Equals($ExpectedConfig, [StringComparison]::OrdinalIgnoreCase)
}

# Exactly what MORPHEUS writes: an entry with anything else in it was completed by its user, and replacing or removing it would
# lose that. Only a repair and a removal ask for it.
function Test-ManagedJsonEntryMatches([object] $Entry, [object] $Current) {
    if (-not (Test-PropertyNames $Current @('command', 'args', 'env')) -or
            -not (Test-PropertyNames $Current.env @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR'))) { return $false }
    return (Test-JsonEntryCarries $Entry $Current) -and ($Current.args -join ' ') -ceq 'mcp --stdio'
}

function Test-DesiredJsonEntryMatches([object] $Current) {
    $Expected = [pscustomobject]@{ command = $MorpheusExe; dataRoot = $DataRoot; configRoot = $ConfigRoot }
    return Test-JsonEntryCarries -Entry $Expected -Current $Current
}

function New-JsonStateEntry(
    [string] $Id,
    [string] $DisplayName,
    [string] $ConfigPath,
    [string] $ContainerName,
    [string] $Ownership,
    [string] $BackupPath
) {
    return [pscustomobject][ordered]@{
        id = $Id
        displayName = $DisplayName
        kind = 'json'
        ownership = $Ownership
        configPath = $ConfigPath
        container = $ContainerName
        command = $MorpheusExe
        dataRoot = $DataRoot
        configRoot = $ConfigRoot
        backupPath = $BackupPath
        configuredAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    }
}

function Install-JsonClient(
    [string] $Id,
    [string] $DisplayName,
    [string] $ConfigPath,
    [string] $ContainerName
) {
    try {
        $Root = Read-JsonObject -Path $ConfigPath
        $Container = Ensure-ObjectProperty -Root $Root -Name $ContainerName
        $ExistingProperty = $Container.PSObject.Properties['morpheus']
        $Existing = if ($null -eq $ExistingProperty) { $null } else { $ExistingProperty.Value }
        $Managed = Get-ManagedEntry -Id $Id

        if ($null -ne $Existing) {
            $script:Outcomes[$Id] = 'kept'
            if (Test-DesiredJsonEntryMatches -Current $Existing) {
                $Ownership = if ($null -eq $Managed) { 'preexisting' } else { Get-EntryOwnership -Entry $Managed }
                $BackupPath = if ($null -ne $Managed -and $Managed.PSObject.Properties['backupPath']) { [string]$Managed.backupPath } else { '' }
                Upsert-ManagedEntry (New-JsonStateEntry -Id $Id -DisplayName $DisplayName -ConfigPath $ConfigPath `
                    -ContainerName $ContainerName -Ownership $Ownership -BackupPath $BackupPath)
                Write-IntegrationLog "KEEP client=$Id reason=already-compatible path='$ConfigPath'"
                Write-Host "MORPHEUS MCP already configured for $DisplayName" -ForegroundColor Green
                return
            }
            if ($null -eq $Managed) {
                Write-IntegrationLog "SKIP client=$Id reason=existing-unmanaged-morpheus-entry path='$ConfigPath'"
                Fail-Or-Warn "$DisplayName already contains a different unmanaged MCP server named 'morpheus'; MORPHEUS did not overwrite it."
                return
            }
            if ((Get-EntryOwnership -Entry $Managed) -eq 'preexisting') {
                Write-IntegrationLog "PRESERVE client=$Id reason=preexisting-entry-changed path='$ConfigPath'"
                Fail-Or-Warn "$DisplayName had a pre-existing MORPHEUS MCP entry and it no longer matches; preserving it."
                return
            }
            if (-not (Test-ManagedJsonEntryMatches -Entry $Managed -Current $Existing)) {
                Write-IntegrationLog "PRESERVE client=$Id reason=managed-entry-modified path='$ConfigPath'"
                Fail-Or-Warn "$DisplayName MCP entry 'morpheus' was modified after MORPHEUS configured it; preserving the user's entry."
                return
            }
        }

        $Backup = Backup-Configuration -ClientId $Id -Path $ConfigPath
        $Container | Add-Member -MemberType NoteProperty -Name 'morpheus' -Value (New-MorpheusServerConfig) -Force
        Write-JsonObject -Path $ConfigPath -Value $Root
        Upsert-ManagedEntry (New-JsonStateEntry -Id $Id -DisplayName $DisplayName -ConfigPath $ConfigPath `
            -ContainerName $ContainerName -Ownership 'managed' -BackupPath $Backup)
        Write-IntegrationLog "INSTALL client=$Id kind=json path='$ConfigPath'"
        Write-Host "MORPHEUS MCP configured for $DisplayName" -ForegroundColor Green
    }
    catch {
        Fail-Or-Warn "Failed to configure ${DisplayName}: $($_.Exception.Message)"
    }
}

function Uninstall-JsonClient([object] $Entry) {
    if ((Get-EntryOwnership -Entry $Entry) -eq 'preexisting') {
        Write-IntegrationLog "PRESERVE client=$($Entry.id) reason=preexisting-compatible-entry"
        Remove-ManagedEntry -Id ([string]$Entry.id)
        return
    }
    $Path = [string]$Entry.configPath
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        Remove-ManagedEntry -Id ([string]$Entry.id)
        return
    }
    try {
        $Root = Read-JsonObject -Path $Path
        $Container = Get-ObjectPropertyValue -Root $Root -Name ([string]$Entry.container)
        if ($null -eq $Container) { Remove-ManagedEntry -Id ([string]$Entry.id); return }
        $Property = $Container.PSObject.Properties['morpheus']
        if ($null -eq $Property) { Remove-ManagedEntry -Id ([string]$Entry.id); return }
        if (-not (Test-ManagedJsonEntryMatches -Entry $Entry -Current $Property.Value)) {
            Write-IntegrationLog "PRESERVE client=$($Entry.id) reason=entry-modified path='$Path'"
            Fail-Or-Warn "$($Entry.displayName) MCP entry 'morpheus' no longer matches the entry managed by MORPHEUS; it was preserved."
            return
        }
        Backup-Configuration -ClientId ([string]$Entry.id) -Path $Path | Out-Null
        $Container.PSObject.Properties.Remove('morpheus')
        Write-JsonObject -Path $Path -Value $Root
        Write-IntegrationLog "UNINSTALL client=$($Entry.id) kind=json path='$Path'"
        Remove-ManagedEntry -Id ([string]$Entry.id)
    }
    catch {
        Fail-Or-Warn "Failed to remove MORPHEUS from $($Entry.displayName): $($_.Exception.Message)"
    }
}

function Resolve-CommandPath([string] $Name) {
    $Command = Get-Command $Name -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $Command) { return '' }
    if (-not [string]::IsNullOrWhiteSpace($Command.Source)) { return $Command.Source }
    if ($Command.PSObject.Properties['Path'] -and -not [string]::IsNullOrWhiteSpace($Command.Path)) { return $Command.Path }
    return $Command.Name
}

# A name on PATH is not an installation: an editor extension routinely ships a same-named launcher/shim that
# either fails MORPHEUS's probe outright or, worse, silently no-ops. Every candidate is tried in PATH order and
# the first one that actually answers a real command wins; a bare name match is never treated as sufficient.
function Test-VsCodeShimPath([string] $Path) {
    if ([string]::IsNullOrWhiteSpace($Path)) { return $false }
    $Lower = $Path.ToLowerInvariant()
    return $Lower.Contains('microsoft vs code') -or $Lower.Contains('\code\bin\') -or $Lower.Contains('vscode\bin\') `
        -or $Lower.Contains('\code - insiders\')
}

function Resolve-CliCandidate([string] $Name) {
    $Candidates = @(Get-Command $Name -All -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandType -in @('Application', 'ExternalScript') } |
        Select-Object -ExpandProperty Source -Unique)
    foreach ($Candidate in $Candidates) {
        if (Test-VsCodeShimPath -Path $Candidate) { continue }
        $Probe = Invoke-NativeCapture -File $Candidate -Arguments @('--version')
        if ($Probe.ExitCode -eq 0) { return $Candidate }
    }
    return ''
}

function Test-ClaudeDesktopPresent([string] $ConfigPath) {
    $Directory = Split-Path -Parent $ConfigPath
    if (Test-Path -LiteralPath $Directory -PathType Container) { return $true }
    return Test-Path -LiteralPath (Join-Path $Directory 'logs') -PathType Container
}

# The JetBrains plugin, not MORPHEUS, owns this directory's existence. Writing an mcp.json into a directory
# that only a theoretical future plugin install would create is exactly the "blind write" this must never do.
function Test-JetBrainsCopilotPresent([string] $ConfigPath) {
    return Test-Path -LiteralPath (Split-Path -Parent $ConfigPath) -PathType Container
}

function Stop-NativeProcessTree([System.Diagnostics.Process] $Process) {
    if ($null -eq $Process) { return }
    try { if ($Process.HasExited) { return } } catch { return }
    # taskkill's exit code is deliberately ignored, but a native call still writes the global $LASTEXITCODE, and
    # /T races children that exit during enumeration (128 when a process is already gone). Restore it, or a caller
    # that reads $LASTEXITCODE after this script sees a failure that never happened. In a process where no native
    # command has run yet the variable does not exist and strict mode refuses to read it; no native command has
    # failed there, so it starts at 0.
    if (-not (Test-Path -LiteralPath 'Variable:global:LASTEXITCODE')) { $global:LASTEXITCODE = 0 }
    $PreviousExitCode = $global:LASTEXITCODE
    try {
        $TaskKill = Join-Path ([Environment]::SystemDirectory) 'taskkill.exe'
        if (Test-Path -LiteralPath $TaskKill -PathType Leaf) {
            & $TaskKill /PID ([string]$Process.Id) /T /F 2>&1 | Out-Null
        }
    } catch { }
    finally { $global:LASTEXITCODE = $PreviousExitCode }
    try { if (-not $Process.HasExited) { $Process.Kill() } } catch { }
}

# ExitCode is the one of the command, or negative when the command gave none: not started, or stopped at the time limit.
# Output joins both streams for a message; StandardOutput alone is what an answer is read from.
function New-NativeResult([int] $ExitCode, [string] $Output, [string] $StandardOutput = '') {
    return [pscustomobject]@{ ExitCode = $ExitCode; Output = $Output; StandardOutput = $StandardOutput }
}

function Invoke-NativeCapture([string] $File, [string[]] $Arguments) {
    $PowerShellHost = [System.Diagnostics.Process]::GetCurrentProcess().MainModule.FileName
    if ([System.IO.Path]::GetExtension($File).Equals('.ps1', [StringComparison]::OrdinalIgnoreCase)) {
        $PowerShellHost = Resolve-CommandPath -Name 'pwsh'
        if ([string]::IsNullOrWhiteSpace($PowerShellHost)) {
            return New-NativeResult -2 "PowerShell 6+ (pwsh.exe) is required to invoke '$File'."
        }
    }

    $Payload = [pscustomobject][ordered]@{ file = $File; arguments = @($Arguments) } | ConvertTo-Json -Depth 4 -Compress
    $PayloadBase64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($Payload))
    # The clients answer in UTF-8, whatever the code page of the console: an accent read otherwise is another path.
    $ChildScript = @'
$ErrorActionPreference = 'Continue'
try {
    [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false
    $PayloadJson = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($env:MORPHEUS_MCP_NATIVE_INVOCATION))
    $Request = $PayloadJson | ConvertFrom-Json
    $InvocationArguments = @($Request.arguments | ForEach-Object { [string]$_ })
    & ([string]$Request.file) @InvocationArguments
    $ExitCode = $LASTEXITCODE
    if ($null -eq $ExitCode) { $ExitCode = if ($?) { 0 } else { 1 } }
    exit ([int]$ExitCode)
}
catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 1
}
'@
    $EncodedCommand = [Convert]::ToBase64String([System.Text.Encoding]::Unicode.GetBytes($ChildScript))
    $StartInfo = New-Object System.Diagnostics.ProcessStartInfo
    $StartInfo.FileName = $PowerShellHost
    $StartInfo.Arguments = "-NoLogo -NoProfile -NonInteractive -EncodedCommand $EncodedCommand"
    $StartInfo.UseShellExecute = $false
    # A client reads the configuration of the directory it starts in, and can start the servers of a directory its user
    # trusts: the answer must not depend on where the setup was opened.
    $StartInfo.WorkingDirectory = [Environment]::SystemDirectory
    $StartInfo.CreateNoWindow = $true
    $StartInfo.RedirectStandardInput = $true
    $StartInfo.RedirectStandardOutput = $true
    $StartInfo.RedirectStandardError = $true
    $StartInfo.StandardOutputEncoding = [System.Text.UTF8Encoding]::new($false)
    $StartInfo.StandardErrorEncoding = [System.Text.UTF8Encoding]::new($false)
    $StartInfo.EnvironmentVariables['MORPHEUS_MCP_NATIVE_INVOCATION'] = $PayloadBase64
    $Process = New-Object System.Diagnostics.Process
    $Process.StartInfo = $StartInfo
    try {
        if (-not $Process.Start()) { throw "Failed to start '$PowerShellHost'." }
        $Process.StandardInput.Close()
        $StandardOutput = $Process.StandardOutput.ReadToEndAsync()
        $StandardError = $Process.StandardError.ReadToEndAsync()
        $TimeoutMilliseconds = [int]([Math]::Min([int]::MaxValue, $NativeCommandTimeoutSeconds * 1000))
        if (-not $Process.WaitForExit($TimeoutMilliseconds)) {
            Stop-NativeProcessTree -Process $Process
            [void]$Process.WaitForExit(5000)
            return New-NativeResult -3 "Command '$File' timed out after $NativeCommandTimeoutSeconds seconds."
        }
        $Process.WaitForExit()
        $OutputParts = @()
        if (-not [string]::IsNullOrWhiteSpace($StandardOutput.Result)) { $OutputParts += $StandardOutput.Result.Trim() }
        if (-not [string]::IsNullOrWhiteSpace($StandardError.Result)) { $OutputParts += $StandardError.Result.Trim() }
        return New-NativeResult $Process.ExitCode ($OutputParts -join [Environment]::NewLine).Trim() $StandardOutput.Result
    }
    catch {
        Stop-NativeProcessTree -Process $Process
        return New-NativeResult -1 $_.Exception.Message
    }
    finally { $Process.Dispose() }
}

# What 'mcp get' prints was observed on these clients (docs/developer/specifications/installer-mcp-client-repair.md). An
# entry is replaced only for them: for any other client, nothing proves what a removal or an addition does.
function Test-ObservedClient([string] $Id) { return $Id -in @('copilot-cli', 'claude-code') }

function New-CliEntryContent([string] $Command, [string] $Arguments, [string[]] $Variables) {
    return [pscustomobject]@{ Command = $Command; Arguments = $Arguments; Variables = @($Variables) }
}

# Every line is accounted for: a line this form does not know is something the user, or a new version of the client, added.
# The health of the server (Status, Issue) says nothing of the entry. Claude Code joins the arguments with spaces.
function ConvertFrom-ClaudeCodeEntry([string] $Text) {
    $Form = '\Amorpheus:\n  Scope: User config[^\n]*\n  Status: [^\n]*\n(?:  Issue: [^\n]*\n(?:(?!  Type: )[^\n]*\n)*)?' +
        '  Type: stdio\n  Command: (?<command>[^\n]+)\n  Args: (?<arguments>[^\n]*)\n' +
        '(?:  Environment:\n(?<variables>(?:    [^\n]+\n)*))?\n?To remove this server, run: [^\n]*\s*\z'
    $Match = [regex]::Match($Text.Replace("`r`n", "`n"), $Form)
    if (-not $Match.Success) { return $null }
    $Variables = @($Match.Groups['variables'].Value -split "`n" | Where-Object { $_ -ne '' } | ForEach-Object { $_.Substring(4) })
    return New-CliEntryContent $Match.Groups['command'].Value $Match.Groups['arguments'].Value $Variables
}

function ConvertFrom-CopilotEntry([string] $Text) {
    try { $Root = $Text | ConvertFrom-Json } catch { return $null }
    $Server = Get-ObjectPropertyValue -Root $Root -Name 'morpheus'
    if ($null -eq $Server) { return $null }
    $Known = @('tools', 'type', 'command', 'args', 'env', 'source', 'enabled')
    if (@($Server.PSObject.Properties | Where-Object { $_.Name -cnotin $Known }).Count -gt 0) { return $null }
    if ((Get-ObjectPropertyValue -Root $Server -Name 'type') -cne 'local' -or
            (Get-ObjectPropertyValue -Root $Server -Name 'source') -cne 'user' -or
            (Get-ObjectPropertyValue -Root $Server -Name 'enabled') -ne $true -or
            (@(Get-ObjectPropertyValue -Root $Server -Name 'tools') -join ',') -cne '*') {
        return $null
    }
    # An argument that holds a space is not two arguments.
    $Arguments = @(Get-ObjectPropertyValue -Root $Server -Name 'args' | ForEach-Object { if ("$_" -match '\s') { "'$_'" } else { "$_" } }) -join ' '
    $Environment = Get-ObjectPropertyValue -Root $Server -Name 'env'
    $Variables = if ($null -eq $Environment) { @() } else { @($Environment.PSObject.Properties | ForEach-Object { "$($_.Name)=$($_.Value)" }) }
    return New-CliEntryContent ([string](Get-ObjectPropertyValue -Root $Server -Name 'command')) $Arguments $Variables
}

# State: 'read', 'unreadable' (an answer in a form this manager does not know), 'absent' (the client says so), 'unanswered'.
function Read-CliEntry([string] $Id, [string] $ToolPath, [string[]] $GetArguments) {
    $Probe = Invoke-NativeCapture -File $ToolPath -Arguments $GetArguments
    $Content = $null
    $State = 'unanswered'
    if ($Probe.ExitCode -eq 0) {
        if ($Id -eq 'claude-code') { $Content = ConvertFrom-ClaudeCodeEntry -Text $Probe.StandardOutput }
        elseif ($Id -eq 'copilot-cli') { $Content = ConvertFrom-CopilotEntry -Text $Probe.StandardOutput }
        $State = if ($null -eq $Content) { 'unreadable' } else { 'read' }
    }
    elseif ($Probe.ExitCode -gt 0 -and (-not (Test-ObservedClient $Id) -or
            $Probe.Output -match 'No MCP server|Server "morpheus" not found')) { $State = 'absent' }
    return [pscustomobject]@{ Id = $Id; State = $State; Content = $Content; ExitCode = $Probe.ExitCode; Text = $Probe.StandardOutput }
}

function New-EntryValues([string] $Command, [string] $Data, [string] $Config) {
    return [pscustomobject]@{ Command = $Command; DataRoot = $Data; ConfigRoot = $Config }
}

function Get-RecordedValues([object] $Entry) {
    $Data = if ($Entry.PSObject.Properties['dataRoot']) { [string]$Entry.dataRoot } else { $DataRoot }
    $Config = if ($Entry.PSObject.Properties['configRoot']) { [string]$Entry.configRoot } else { $ConfigRoot }
    return New-EntryValues ([string]$Entry.command) $Data $Config
}

# OpenAI Codex, as its public source prints an entry (codex-rs/cli/src/mcp_cmd.rs), not as a trial showed it: one 'name: value'
# line per field, and the variables on one line in the order of their names, with '*****' for each value. 0.40 gave the values.
# 'same', 'different' (it shows something else than what MORPHEUS writes), 'hidden' (what it shows does not settle it).
function Compare-UnobservedEntry([string] $Text, [object] $Values) {
    $Lines = @($Text -split '\r?\n' | ForEach-Object { $_.TrimEnd() } | Where-Object { $_ -ne '' })
    $Expected = [ordered]@{
        command = $Values.Command; args = 'mcp --stdio'
        env = "MORPHEUS_CONFIG_DIR=$($Values.ConfigRoot), MORPHEUS_DATA_DIR=$($Values.DataRoot)"
    }
    $Known = @('morpheus', '  enabled: true', '  transport: stdio', '  cwd: -', '  remove: codex mcp remove morpheus')
    $Verdict = 'same'
    foreach ($Field in $Expected.Keys) {
        $Line = @($Lines | Where-Object { $_.StartsWith("  ${Field}: ", [StringComparison]::Ordinal) })
        if ($Line.Count -ne 1) { $Verdict = 'hidden'; continue }
        $Known += $Line[0]
        $Shown = $Line[0].Substring($Field.Length + 4)
        if ($Field -eq 'env' -and $Shown -ceq 'MORPHEUS_CONFIG_DIR=*****, MORPHEUS_DATA_DIR=*****') { $Verdict = 'hidden' }
        elseif ($Shown -ne $Expected[$Field] -or ($Field -eq 'args' -and $Shown -cne $Expected[$Field])) { return 'different' }
    }
    if (@($Lines | Where-Object { $_ -cnotin $Known }).Count -gt 0) { return 'hidden' }
    return $Verdict
}

# The client holds an entry and does not show enough of it to be compared, without showing anything MORPHEUS did not write.
function Test-CliEntryHidden([object] $Read, [object] $Values) {
    return $Read.State -eq 'unreadable' -and -not (Test-ObservedClient $Read.Id) -and
        (Compare-UnobservedEntry ([string]$Read.Text) $Values) -eq 'hidden'
}

# The one judgement of the detection, the installation and the uninstallation: does the client hold exactly what MORPHEUS
# writes for these values? Windows ignores the case of a path, and of nothing else here.
function Test-CliEntryCarries([object] $Read, [object] $Values) {
    $Expected = @("MORPHEUS_DATA_DIR=$($Values.DataRoot)", "MORPHEUS_CONFIG_DIR=$($Values.ConfigRoot)")
    if ($Read.State -eq 'read') {
        $Content = $Read.Content
        if (-not $Content.Command.Equals($Values.Command, [StringComparison]::OrdinalIgnoreCase) -or
                $Content.Arguments -cne 'mcp --stdio' -or $Content.Variables.Count -ne 2) { return $false }
        foreach ($Variable in $Expected) {
            $Name = $Variable.Substring(0, $Variable.IndexOf('=') + 1)
            if (@($Content.Variables | Where-Object { $_.StartsWith($Name, [StringComparison]::Ordinal) -and
                    $_.Equals($Variable, [StringComparison]::OrdinalIgnoreCase) }).Count -ne 1) { return $false }
        }
        return $true
    }
    if ($Read.State -ne 'unreadable' -or (Test-ObservedClient $Read.Id)) { return $false }
    return (Compare-UnobservedEntry ([string]$Read.Text) $Values) -eq 'same'
}

function New-CliAddArguments([string] $Id, [object] $Values) {
    $Scope = if ($Id -eq 'claude-code') { @('--scope', 'user') } else { @() }
    return @('mcp', 'add', 'morpheus') + $Scope + @('--env', "MORPHEUS_DATA_DIR=$($Values.DataRoot)",
        '--env', "MORPHEUS_CONFIG_DIR=$($Values.ConfigRoot)", '--', $Values.Command, 'mcp', '--stdio')
}

# The command interpreter reads these characters again in the arguments of a .cmd file.
function Test-ArgumentsReachTool([string] $ToolPath, [string[]] $Arguments) {
    return [System.IO.Path]::GetExtension($ToolPath) -notin @('.cmd', '.bat') -or
        @($Arguments | Where-Object { $_ -match '[%&|<>^]' }).Count -eq 0
}

# PowerShell also ends a string on the typographic apostrophes, which a directory can hold: it is asked which ones to double.
function Format-Quoted([string] $Text) {
    return "'" + [System.Management.Automation.Language.CodeGeneration]::EscapeSingleQuotedStringContent($Text) + "'"
}

# A command the user can paste in PowerShell. When the client is a script, as npm installs it, PowerShell keeps an unquoted
# '--' for itself: the client would then take '--stdio' for one of its own options, and write an entry without it.
function Format-CliCommand([string] $Call, [string[]] $Arguments) {
    $Shown = @($Arguments | ForEach-Object { if ($_ -match '^[A-Za-z0-9_-]+$' -and $_ -ne '--') { $_ } else { Format-Quoted $_ } })
    return "$Call $($Shown -join ' ')"
}

# How the user can call the client with these arguments: by its name when the name leads to it, by its path when PATH gives
# something else first, by the path of a program or script that receives them whole when it is a .cmd file, or not at all ('').
function Get-ManualCall([string] $ToolName, [string] $ToolPath, [string[]] $Arguments) {
    if (Test-ArgumentsReachTool $ToolPath $Arguments) {
        if ((Resolve-CommandPath -Name $ToolName) -eq $ToolPath) { return $ToolName }
        return "& $(Format-Quoted $ToolPath)"
    }
    $Whole = Get-Command $ToolName -All -ErrorAction SilentlyContinue |
        Where-Object { $_.CommandType -in @('Application', 'ExternalScript') -and -not (Test-VsCodeShimPath -Path $_.Source) -and
            [System.IO.Path]::GetExtension($_.Source) -in @('.ps1', '.exe') } | Select-Object -First 1
    if ($null -eq $Whole) { return '' }
    return "& $(Format-Quoted $Whole.Source)"
}

function Format-CliAdd([string] $ToolName, [string] $ToolPath, [string[]] $AddArguments) {
    $Call = Get-ManualCall $ToolName $ToolPath $AddArguments
    if ($Call -eq '') { return '' }
    return Format-CliCommand $Call $AddArguments
}

# The command that updates an entry. For a client that was not observed, only its removal: MORPHEUS could not read the entry
# written by hand, and its registry would go on describing the previous one. The setup writes the new one.
function Format-CliUpdate([string] $Id, [string] $ToolName, [string] $ToolPath, [string[]] $RemoveArguments, [string[]] $AddArguments) {
    if (-not (Test-ObservedClient $Id)) { return Format-CliCommand (Get-ManualCall $ToolName $ToolPath $RemoveArguments) $RemoveArguments }
    $Call = Get-ManualCall $ToolName $ToolPath $AddArguments
    if ($Call -eq '') { return '' }
    return "$(Format-CliCommand $Call $RemoveArguments); $(Format-CliCommand $Call $AddArguments)"
}

# The command comes last in a message, whole. No command is given when none would write the entry the user asked for.
function Get-CommandAdvice([string] $Purpose, [string] $Command) {
    if ($Command -eq '') {
        return 'No command can be given for these directories: run the MORPHEUS setup again and choose others, without any of the characters % & | < > ^'
    }
    return "$Purpose, run in PowerShell: $Command"
}

function Get-UpdateAdvice([string] $Id, [string] $Purpose, [string] $Command) {
    if (Test-ObservedClient $Id) { return Get-CommandAdvice $Purpose $Command }
    return "$Purpose, remove it, then run the MORPHEUS setup again and select this client. $(Get-CommandAdvice 'To remove it' $Command)"
}

# An entry pasted by hand is one MORPHEUS did not write: the setup is the way back to an entry it updates and removes.
function Get-MissingEntryAdvice([string] $Command) {
    if ($Command -eq '') { return Get-CommandAdvice '' '' }
    return 'Run the MORPHEUS setup again and select this client. An entry added by hand is neither updated nor removed by ' +
        "MORPHEUS; $(Get-CommandAdvice 'to add it anyway' $Command)"
}

# The answer of a client can carry a variable of the user: a message keeps its first line only.
function Get-FirstLine([string] $Text) { return @($Text -split '\r?\n')[0] }

# What a client that gave no entry did. Its own words stay out of the log: they can hold a value of the user.
function Get-UnansweredText([object] $Read) {
    if ($Read.ExitCode -gt 0) { return "refused to give its MCP configuration (exit=$($Read.ExitCode)): it" }
    return 'did not answer: its MCP configuration'
}

function Get-KeptEntryReason([object] $Read) {
    if ($Read.State -eq 'unreadable' -and (Test-ObservedClient $Read.Id)) { return 'entry-not-readable' }
    return 'managed-entry-modified'
}

function New-CliStateEntry(
    [string] $Id, [string] $DisplayName, [string] $ToolName, [string] $ToolPath,
    [string[]] $GetArguments, [string[]] $RemoveArguments, [string] $Ownership
) {
    return [pscustomobject][ordered]@{
        id = $Id
        displayName = $DisplayName
        kind = 'cli'
        ownership = $Ownership
        toolName = $ToolName
        toolPath = $ToolPath
        command = $MorpheusExe
        dataRoot = $DataRoot
        configRoot = $ConfigRoot
        getArguments = @($GetArguments)
        removeArguments = @($RemoveArguments)
        configuredAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    }
}

# Replaces an entry that carries exactly the values of the registry. No client replaces an entry in one step, so the entry is
# removed, added and read again; what is read decides, not an exit code: a command stopped at the time limit may have acted.
# When the new entry is not in place, the previous one is written again. The registry changes last, and only to say what
# is there: a run stopped before that leaves either no entry, or the requested one, and the next run settles both.
function Repair-CliClient(
    [string] $Id, [string] $DisplayName, [string] $ToolName, [string] $ToolPath, [object] $Managed,
    [string[]] $GetArguments, [string[]] $RemoveArguments
) {
    $Requested = New-EntryValues $MorpheusExe $DataRoot $ConfigRoot
    $Previous = Get-RecordedValues $Managed
    $AddRequested = New-CliAddArguments $Id $Requested
    $AddPrevious = New-CliAddArguments $Id $Previous
    $AddCommand = Format-CliAdd $ToolName $ToolPath $AddRequested
    $UpdateCommand = Format-CliUpdate $Id $ToolName $ToolPath $RemoveArguments $AddRequested
    $UpdateAdvice = Get-CommandAdvice 'To update it' $UpdateCommand
    $Cause = Get-RepairCause -Entry $Managed

    if (-not (Test-ArgumentsReachTool $ToolPath ($AddRequested + $AddPrevious))) {
        Write-IntegrationLog "PRESERVE client=$Id reason=arguments-not-passable tool='$ToolPath' update=$UpdateCommand"
        Fail-Or-Warn ("$DisplayName keeps its outdated MORPHEUS entry: one of its directories holds a character that cannot be given to " +
            "'$ToolPath'. $UpdateAdvice")
        return
    }

    $script:Outcomes[$Id] = 'unverified'
    Write-IntegrationLog "BEGIN-REPAIR client=$Id changed=$Cause tool='$ToolPath'"
    $Remove = Invoke-NativeCapture -File $ToolPath -Arguments $RemoveArguments
    if ($Remove.ExitCode -ne 0) {
        $Read = Read-CliEntry -Id $Id -ToolPath $ToolPath -GetArguments $GetArguments
        if ($Read.State -ne 'absent') {
            $Unchanged = Test-CliEntryCarries $Read $Previous
            if ($Unchanged) { $script:Outcomes[$Id] = 'kept' }
            $Result = if ($Unchanged) { 'its entry is unchanged' } else { 'its entry could not be verified' }
            Write-IntegrationLog "FAILED client=$Id step=remove exit=$($Remove.ExitCode) entry=$(if ($Unchanged) { 'unchanged' } else { $Read.State })"
            Fail-Or-Warn "$DisplayName could not be updated, $Result (exit=$($Remove.ExitCode)): $(Get-FirstLine $Remove.Output) $UpdateAdvice"
            return
        }
    }

    $Add = Invoke-NativeCapture -File $ToolPath -Arguments $AddRequested
    $Read = Read-CliEntry -Id $Id -ToolPath $ToolPath -GetArguments $GetArguments
    if ($Read.State -in @('read', 'absent') -and -not (Test-CliEntryCarries $Read $Requested) -and -not (Test-CliEntryCarries $Read $Previous)) {
        # The client held nothing after the removal: another entry comes from the addition that has just failed. An entry that
        # cannot be read may be the requested one, or one the user added in another scope: it is left where it is.
        if ($Read.State -eq 'read') { [void](Invoke-NativeCapture -File $ToolPath -Arguments $RemoveArguments) }
        [void](Invoke-NativeCapture -File $ToolPath -Arguments $AddPrevious)
        $Read = Read-CliEntry -Id $Id -ToolPath $ToolPath -GetArguments $GetArguments
    }

    if (Test-CliEntryCarries $Read $Requested) {
        Upsert-ManagedEntry (New-CliStateEntry -Id $Id -DisplayName $DisplayName -ToolName $ToolName `
            -ToolPath $ToolPath -GetArguments $GetArguments -RemoveArguments $RemoveArguments -Ownership 'managed')
        Write-IntegrationLog "REPAIR client=$Id changed=$Cause tool='$ToolPath'"
        Write-Host "MORPHEUS MCP updated for $DisplayName" -ForegroundColor Green
        return
    }
    $Refusal = "$DisplayName could not be updated (exit=$($Add.ExitCode)): $(Get-FirstLine $Add.Output)"
    if (Test-CliEntryCarries $Read $Previous) {
        $script:Outcomes[$Id] = 'kept'
        Write-IntegrationLog "RESTORE client=$Id command='$($Previous.Command)' dataRoot='$($Previous.DataRoot)' configRoot='$($Previous.ConfigRoot)'"
        Fail-Or-Warn "$Refusal Its previous entry was put back. $UpdateAdvice"
    }
    elseif ($Read.State -eq 'absent') {
        $script:Outcomes[$Id] = 'absent'
        Remove-ManagedEntry -Id $Id
        Write-IntegrationLog "LOST client=$Id reason=previous-entry-not-restored"
        Fail-Or-Warn "$Refusal $DisplayName no longer has a 'morpheus' entry. $(Get-MissingEntryAdvice $AddCommand)"
    }
    else {
        Write-IntegrationLog "UNVERIFIED client=$Id entry=$($Read.State)"
        Fail-Or-Warn "$Refusal Its entry could not be verified. Look at it with: $(Format-CliCommand (Get-ManualCall $ToolName $ToolPath $GetArguments) $GetArguments) $(Get-CommandAdvice 'To write it again' $UpdateCommand)"
    }
}

function Install-CliClient(
    [string] $Id, [string] $DisplayName, [string] $ToolName,
    [string[]] $GetArguments, [string[]] $RemoveArguments
) {
    try {
        $Requested = New-EntryValues $MorpheusExe $DataRoot $ConfigRoot
        $AddArguments = New-CliAddArguments $Id $Requested
        $ToolPath = Resolve-CliCandidate -Name $ToolName
        if ([string]::IsNullOrWhiteSpace($ToolPath)) {
            Fail-Or-Warn "$DisplayName was selected, but no working '$ToolName' executable was found on PATH."
            return
        }
        $UpdateCommand = Format-CliUpdate $Id $ToolName $ToolPath $RemoveArguments $AddArguments
        $Managed = Get-ManagedEntry -Id $Id
        $Read = Read-CliEntry -Id $Id -ToolPath $ToolPath -GetArguments $GetArguments
        if ($Read.State -eq 'unanswered') {
            Write-IntegrationLog "PRESERVE client=$Id reason=entry-not-answered exit=$($Read.ExitCode) tool='$ToolPath'"
            Fail-Or-Warn "$DisplayName $(Get-UnansweredText $Read) could not be read, and nothing was changed."
            return
        }
        if ($Read.State -ne 'absent') {
            $script:Outcomes[$Id] = 'kept'
            if (Test-CliEntryCarries $Read $Requested) {
                $Ownership = if ($null -eq $Managed) { 'preexisting' } else { Get-EntryOwnership -Entry $Managed }
                Upsert-ManagedEntry (New-CliStateEntry -Id $Id -DisplayName $DisplayName -ToolName $ToolName `
                    -ToolPath $ToolPath -GetArguments $GetArguments -RemoveArguments $RemoveArguments -Ownership $Ownership)
                Write-IntegrationLog "KEEP client=$Id reason=already-compatible tool='$ToolPath'"
                Write-Host "MORPHEUS MCP already configured for $DisplayName" -ForegroundColor Green
                return
            }
            if ($null -eq $Managed) {
                Write-IntegrationLog "SKIP client=$Id reason=existing-unmanaged-morpheus-entry tool='$ToolPath'"
                Fail-Or-Warn "$DisplayName already contains a different unmanaged MCP server named 'morpheus'; MORPHEUS did not overwrite it."
                return
            }
            $Hidden = Test-CliEntryHidden $Read (Get-RecordedValues $Managed)
            if ($Hidden -and (Get-RepairCause -Entry $Managed) -eq '') {
                $script:Outcomes[$Id] = 'hidden'
                Write-IntegrationLog "PRESERVE client=$Id reason=entry-values-hidden remove=$UpdateCommand"
                Write-Host "$DisplayName keeps its MORPHEUS entry, which cannot be read back: the client does not show its values."
                return
            }
            if ((Get-EntryOwnership -Entry $Managed) -eq 'preexisting') {
                Fail-Or-Warn "$DisplayName had a pre-existing MORPHEUS MCP entry and it no longer matches; preserving it."
                return
            }
            if (-not $Hidden) {
                if (-not (Test-CliEntryCarries $Read (Get-RecordedValues $Managed))) {
                    Write-IntegrationLog "PRESERVE client=$Id reason=$(Get-KeptEntryReason $Read) update=$UpdateCommand"
                    $Finding = if ((Get-KeptEntryReason $Read) -eq 'entry-not-readable') { 'could not be read' } else { 'was modified after MORPHEUS configured it' }
                    Fail-Or-Warn "$DisplayName MCP entry 'morpheus' $Finding; preserving it. $(Get-UpdateAdvice $Id 'To replace it, without what was added to it' $UpdateCommand)"
                    return
                }
            }
            if (Test-ObservedClient $Id) {
                Repair-CliClient -Id $Id -DisplayName $DisplayName -ToolName $ToolName -ToolPath $ToolPath -Managed $Managed `
                    -GetArguments $GetArguments -RemoveArguments $RemoveArguments
                return
            }
            Write-IntegrationLog ("PRESERVE client=$Id reason=outdated-entry-not-updated changed=$(Get-RepairCause -Entry $Managed)" +
                " command='$($Managed.command)' dataRoot='$($Managed.dataRoot)' configRoot='$($Managed.configRoot)' update=$UpdateCommand")
            Fail-Or-Warn ("$DisplayName keeps its outdated MORPHEUS entry, with data '$($Managed.dataRoot)' and configuration " +
                "'$($Managed.configRoot)'. $(Get-UpdateAdvice $Id 'To update it' $UpdateCommand)")
            return
        }
        # An observed client said that the entry is absent: the registry forgets it before the addition, which can fail. Any
        # refusal of another client reads the same, a damaged configuration included: what MORPHEUS wrote there stays its own.
        $script:Outcomes[$Id] = if (Test-ObservedClient $Id) { 'absent' } else { 'unverified' }
        if ($null -ne $Managed -and (Test-ObservedClient $Id)) { Remove-ManagedEntry -Id $Id }
        $MissingAdvice = Get-MissingEntryAdvice (Format-CliAdd $ToolName $ToolPath $AddArguments)
        if (-not (Test-ArgumentsReachTool $ToolPath $AddArguments)) {
            throw "one of the directories holds a character that cannot be given to '$ToolPath'. $MissingAdvice"
        }
        # The exit code proves nothing: a command stopped at the time limit may have acted, and one that succeeded may have
        # written something else. The entry read again decides.
        $Add = Invoke-NativeCapture -File $ToolPath -Arguments $AddArguments
        $Read = Read-CliEntry -Id $Id -ToolPath $ToolPath -GetArguments $GetArguments
        $Carries = Test-CliEntryCarries $Read $Requested
        # What is there now was not there before: it is recorded as written by MORPHEUS, or nothing would ever remove it. For a
        # client that was not observed, no answer says that the entry is absent: the success of the addition is all there is.
        $Written = $Carries -or ($Add.ExitCode -le 0 -and $Read.State -ne 'absent') -or
            ($Add.ExitCode -eq 0 -and -not (Test-ObservedClient $Id))
        if (-not $Written) {
            if ($Read.State -ne 'absent') { $script:Outcomes[$Id] = 'unverified' }
            throw "the entry was not added (exit=$($Add.ExitCode)): $(Get-FirstLine $Add.Output) $MissingAdvice"
        }
        Upsert-ManagedEntry (New-CliStateEntry -Id $Id -DisplayName $DisplayName -ToolName $ToolName `
            -ToolPath $ToolPath -GetArguments $GetArguments -RemoveArguments $RemoveArguments -Ownership 'managed')
        if ($Add.ExitCode -eq 0 -and (Test-CliEntryHidden $Read $Requested)) {
            $script:Outcomes[$Id] = 'hidden'
            Write-IntegrationLog "ACCEPTED client=$Id entry=values-hidden tool='$ToolPath' remove=$UpdateCommand"
            Write-Host "$DisplayName accepted the MORPHEUS entry, which cannot be read back: the client does not show its values."
            return
        }
        if (-not $Carries) {
            $script:Outcomes[$Id] = 'unverified'
            Write-IntegrationLog "UNVERIFIED client=$Id entry=$($Read.State) exit=$($Add.ExitCode) tool='$ToolPath'"
            Fail-Or-Warn ("$DisplayName received its entry, which could not be verified. Look at it with: " +
                "$(Format-CliCommand (Get-ManualCall $ToolName $ToolPath $GetArguments) $GetArguments) $(Get-UpdateAdvice $Id 'To write it again' $UpdateCommand)")
            return
        }
        Write-IntegrationLog "INSTALL client=$Id kind=cli tool='$ToolPath'"
        Write-Host "MORPHEUS MCP configured for $DisplayName" -ForegroundColor Green
    }
    catch { Fail-Or-Warn "Failed to configure ${DisplayName}: $($_.Exception.Message)" }
}

function Uninstall-CliClient([object] $Entry) {
    if ((Get-EntryOwnership -Entry $Entry) -eq 'preexisting') {
        Remove-ManagedEntry -Id ([string]$Entry.id)
        return
    }
    try {
        $ToolPath = Resolve-CliCandidate -Name ([string]$Entry.toolName)
        if ([string]::IsNullOrWhiteSpace($ToolPath)) {
            Fail-Or-Warn "Cannot remove MORPHEUS from $($Entry.displayName): '$($Entry.toolName)' is no longer available in PATH."
            return
        }
        $Read = Read-CliEntry -Id ([string]$Entry.id) -ToolPath $ToolPath -GetArguments @($Entry.getArguments)
        if ($Read.State -eq 'absent') { Remove-ManagedEntry -Id ([string]$Entry.id); return }
        if ($Read.State -eq 'unanswered') {
            Write-IntegrationLog "PRESERVE client=$($Entry.id) reason=entry-not-answered exit=$($Read.ExitCode) tool='$ToolPath'"
            Fail-Or-Warn "$($Entry.displayName) $(Get-UnansweredText $Read) could not be read, and nothing was changed."
            return
        }
        if (Test-CliEntryHidden $Read (Get-RecordedValues $Entry)) {
            $Command = Format-CliCommand (Get-ManualCall ([string]$Entry.toolName) $ToolPath @($Entry.removeArguments)) @($Entry.removeArguments)
            Write-IntegrationLog "PRESERVE client=$($Entry.id) reason=entry-values-hidden remove=$Command"
            Fail-Or-Warn ("$($Entry.displayName) does not show the values of its MCP entry 'morpheus': MORPHEUS cannot tell that it is still its own, " +
                "and did not remove it. $(Get-CommandAdvice 'To remove it' $Command)")
            return
        }
        if (-not (Test-CliEntryCarries $Read (Get-RecordedValues $Entry))) {
            Write-IntegrationLog "PRESERVE client=$($Entry.id) reason=$(Get-KeptEntryReason $Read)"
            Fail-Or-Warn "$($Entry.displayName) MCP entry 'morpheus' no longer matches the entry managed by MORPHEUS; it was preserved."
            return
        }
        $Remove = Invoke-NativeCapture -File $ToolPath -Arguments @($Entry.removeArguments)
        if ($Remove.ExitCode -ne 0) {
            # Stopped at the time limit, the command may have acted.
            $Read = Read-CliEntry -Id ([string]$Entry.id) -ToolPath $ToolPath -GetArguments @($Entry.getArguments)
            if ($Read.State -ne 'absent') { throw "remove command failed (exit=$($Remove.ExitCode)): $(Get-FirstLine $Remove.Output)" }
        }
        Write-IntegrationLog "UNINSTALL client=$($Entry.id) kind=cli tool='$ToolPath'"
        Remove-ManagedEntry -Id ([string]$Entry.id)
    }
    catch { Fail-Or-Warn "Failed to remove MORPHEUS from $($Entry.displayName): $($_.Exception.Message)" }
}

# A tracked entry can be exactly what its own record says and still be wrong: if this invocation's install
# root, data root or config root differ from what was tracked, the live client still points at a location that
# may no longer hold a running MORPHEUS. That is "needs repair", distinct from "a human edited the entry" --
# the latter must never be touched automatically, the former is exactly what MORPHEUS itself should offer to
# fix. A repair of the roots moves the client to another database: the cause says so ('command', 'roots',
# 'command,roots', or nothing when the entry is current).
function Get-RepairCause([object] $Entry) {
    $Causes = @()
    if (-not ([string]$Entry.command).Equals($MorpheusExe, [StringComparison]::OrdinalIgnoreCase)) { $Causes += 'command' }
    if (-not ([string](Get-ObjectPropertyValue -Root $Entry -Name 'dataRoot')).Equals($DataRoot, [StringComparison]::OrdinalIgnoreCase) -or
            -not ([string](Get-ObjectPropertyValue -Root $Entry -Name 'configRoot')).Equals($ConfigRoot, [StringComparison]::OrdinalIgnoreCase)) {
        $Causes += 'roots'
    }
    return $Causes -join ','
}

function New-ClientState(
    [bool] $Available, [bool] $AlreadyManaged, [bool] $NeedsRepair, [bool] $Conflict, [string] $Reason,
    [string] $RepairCause = '', [bool] $RepairSupported = $false
) {
    return [pscustomobject]@{
        Available = $Available; AlreadyManaged = $AlreadyManaged; NeedsRepair = $NeedsRepair
        Conflict = $Conflict; Reason = $Reason; RepairCause = $RepairCause; RepairSupported = $RepairSupported
    }
}

# RepairSupported says whether Install updates such an entry: the wizard offers a repair only then.
function New-ManagedState([object] $Entry, [string] $DisplayName, [bool] $RepairSupported) {
    $Cause = Get-RepairCause -Entry $Entry
    if ($Cause -eq '') { return New-ClientState $false $true $false $false "$DisplayName - already configured." }
    return New-ClientState $false $false $true $false "$DisplayName - configuration needs to be updated (changed: $Cause)." $Cause $RepairSupported
}

# Nobody can tell whose the entry is, nor whether there is one to add: nothing is offered.
function New-UnreadRegistryState([string] $DisplayName) {
    return New-ClientState $false $false $false $true "$DisplayName - the registry of the MCP clients cannot be read; left as-is. See $LogPath"
}

function Get-JsonClientState(
    [string] $Id, [string] $DisplayName, [string] $ConfigPath, [string] $ContainerName, [bool] $ClientPresent
) {
    if (-not $ClientPresent) {
        return New-ClientState $false $false $false $false "$DisplayName is not detected on this machine."
    }
    if ($RegistryUnread) { return New-UnreadRegistryState $DisplayName }

    $Root = $null
    try { $Root = Read-JsonObject -Path $ConfigPath }
    catch {
        return New-ClientState $false $false $false $true "$DisplayName configuration is invalid JSON; automatic configuration disabled."
    }
    $Container = Get-ObjectPropertyValue -Root $Root -Name $ContainerName
    $ExistingProperty = if ($null -ne $Container) { $Container.PSObject.Properties['morpheus'] } else { $null }
    $Existing = if ($null -eq $ExistingProperty) { $null } else { $ExistingProperty.Value }
    $Managed = Get-ManagedEntry -Id $Id

    if ($null -eq $Existing) {
        return New-ClientState $true $false $false $false "$DisplayName detected - available for configuration."
    }
    if ($null -eq $Managed) {
        return New-ClientState $false $false $false $true "An MCP configuration named 'morpheus' already exists and does not belong to MORPHEUS."
    }
    if ((Get-EntryOwnership -Entry $Managed) -eq 'preexisting') {
        return New-ClientState $false $true $false $false "$DisplayName - already configured."
    }
    if (Test-DesiredJsonEntryMatches -Current $Existing) {
        return New-ClientState $false $true $false $false "$DisplayName - already configured."
    }
    if (-not (Test-ManagedJsonEntryMatches -Entry $Managed -Current $Existing)) {
        return New-ClientState $false $false $false $true "$DisplayName - the 'morpheus' MCP entry was modified manually; left as-is."
    }
    return New-ManagedState -Entry $Managed -DisplayName $DisplayName -RepairSupported $true
}

function Get-CliClientState(
    [string] $Id, [string] $DisplayName, [string] $ToolName, [string[]] $GetArguments, [string[]] $RemoveArguments
) {
    $ToolPath = Resolve-CliCandidate -Name $ToolName
    if ([string]::IsNullOrWhiteSpace($ToolPath)) {
        return New-ClientState $false $false $false $false "$DisplayName is not detected (no working '$ToolName' executable found on PATH)."
    }
    if ($RegistryUnread) { return New-UnreadRegistryState $DisplayName }
    $Managed = Get-ManagedEntry -Id $Id
    $Read = Read-CliEntry -Id $Id -ToolPath $ToolPath -GetArguments $GetArguments
    if ($Read.ExitCode -ne 0) {
        return New-ClientState $true $false $false $false "$DisplayName detected - available for configuration."
    }
    if ($null -eq $Managed) {
        return New-ClientState $false $false $false $true "An MCP configuration named 'morpheus' already exists and does not belong to MORPHEUS."
    }
    if ((Get-EntryOwnership -Entry $Managed) -eq 'preexisting') {
        return New-ClientState $false $true $false $false "$DisplayName - already configured."
    }
    # The requested entry is in place although the registry says otherwise: a repair was stopped before it wrote the registry.
    # The installation, which runs for a client already configured, corrects it.
    $Requested = New-EntryValues $MorpheusExe $DataRoot $ConfigRoot
    if (Test-CliEntryCarries $Read $Requested) {
        return New-ClientState $false $true $false $false "$DisplayName - already configured."
    }
    $Hidden = Test-CliEntryHidden $Read (Get-RecordedValues $Managed)
    if ($Hidden -and (Get-RepairCause -Entry $Managed) -eq '') {
        Write-IntegrationLog "PRESERVE client=$Id reason=entry-values-hidden"
        return New-ClientState $false $false $false $true "$DisplayName - the client does not show the values of its MORPHEUS entry, which cannot be read back; left as-is."
    }
    if (-not $Hidden -and -not (Test-CliEntryCarries $Read (Get-RecordedValues $Managed))) {
        $KeptReason = Get-KeptEntryReason $Read
        Write-IntegrationLog "PRESERVE client=$Id reason=$KeptReason update=$(Format-CliUpdate $Id $ToolName $ToolPath $RemoveArguments (New-CliAddArguments $Id $Requested))"
        $Finding = if ($KeptReason -eq 'entry-not-readable') { 'could not be read' } else { 'was modified manually' }
        return New-ClientState $false $false $false $true "$DisplayName - the 'morpheus' MCP entry $Finding; left as-is. See $LogPath"
    }
    return New-ManagedState -Entry $Managed -DisplayName $DisplayName -RepairSupported (Test-ObservedClient $Id)
}

function Write-IniValue([System.Text.StringBuilder] $Builder, [string] $Key, [object] $Value) {
    $Text = if ($Value -is [bool]) { if ($Value) { '1' } else { '0' } } else { [string]$Value }
    $Text = $Text -replace "`r?`n", ' '
    [void]$Builder.Append($Key).Append('=').Append($Text).Append([Environment]::NewLine)
}

# UTF-16 with its mark is the one form the Windows INI functions, hence GetIniString, read whole: they take a UTF-8 mark
# for text in front of the first section, and every accent for two characters.
function Write-IniReport([System.Text.StringBuilder] $Builder) {
    $Parent = Split-Path -Parent $Out
    if (-not [string]::IsNullOrWhiteSpace($Parent)) {
        New-Item -ItemType Directory -Force -Path $Parent | Out-Null
    }
    [System.IO.File]::WriteAllText($Out, $Builder.ToString(), [System.Text.Encoding]::Unicode)
}

# The roots of the last installation that managed a client, for a wizard that remembers none. No client is started.
function Write-RootsReport {
    $Registry = [pscustomobject]@{}
    try { $Registry = Read-JsonObject -Path $StatePath }
    catch { Write-IntegrationLog "WARN the registry names no root: $($_.Exception.Message)" }
    $Builder = New-Object System.Text.StringBuilder
    [void]$Builder.Append('[Roots]').Append([Environment]::NewLine)
    Write-IniValue $Builder 'DataRoot' (Get-ObjectPropertyValue -Root $Registry -Name 'dataRoot')
    Write-IniValue $Builder 'ConfigRoot' (Get-ObjectPropertyValue -Root $Registry -Name 'configRoot')
    Write-IniReport -Builder $Builder
}

function Write-DetectReport {
    $States = [ordered]@{
        'copilot-jetbrains' = Get-JsonClientState -Id 'copilot-jetbrains' -DisplayName 'GitHub Copilot (JetBrains / IntelliJ)' `
            -ConfigPath $CopilotJetBrainsConfigPath -ContainerName 'servers' `
            -ClientPresent (Test-JetBrainsCopilotPresent -ConfigPath $CopilotJetBrainsConfigPath)
        'claude-desktop' = Get-JsonClientState -Id 'claude-desktop' -DisplayName 'Claude Desktop' `
            -ConfigPath $ClaudeDesktopConfigPath -ContainerName 'mcpServers' `
            -ClientPresent (Test-ClaudeDesktopPresent -ConfigPath $ClaudeDesktopConfigPath)
        'copilot-cli' = Get-CliClientState -Id 'copilot-cli' -DisplayName 'GitHub Copilot CLI' -ToolName 'copilot' `
            -GetArguments @('mcp', 'get', 'morpheus', '--json') -RemoveArguments @('mcp', 'remove', 'morpheus')
        'claude-code' = Get-CliClientState -Id 'claude-code' -DisplayName 'Claude Code' -ToolName 'claude' `
            -GetArguments @('mcp', 'get', 'morpheus') -RemoveArguments @('mcp', 'remove', 'morpheus')
        'codex' = Get-CliClientState -Id 'codex' -DisplayName 'OpenAI Codex' -ToolName 'codex' `
            -GetArguments @('mcp', 'get', 'morpheus') -RemoveArguments @('mcp', 'remove', 'morpheus')
    }

    $Builder = New-Object System.Text.StringBuilder
    foreach ($Key in $States.Keys) {
        $State = $States[$Key]
        [void]$Builder.Append('[').Append($Key).Append(']').Append([Environment]::NewLine)
        Write-IniValue $Builder 'Available' $State.Available
        Write-IniValue $Builder 'AlreadyManaged' $State.AlreadyManaged
        Write-IniValue $Builder 'NeedsRepair' $State.NeedsRepair
        Write-IniValue $Builder 'Conflict' $State.Conflict
        Write-IniValue $Builder 'Reason' $State.Reason
        $Managed = Get-ManagedEntry -Id $Key
        Write-IniValue $Builder 'RepairCause' $State.RepairCause
        Write-IniValue $Builder 'RepairSupported' $State.RepairSupported
        Write-IniValue $Builder 'CurrentDataRoot' (Get-ObjectPropertyValue -Root $Managed -Name 'dataRoot')
        Write-IniValue $Builder 'CurrentConfigRoot' (Get-ObjectPropertyValue -Root $Managed -Name 'configRoot')
        [void]$Builder.Append([Environment]::NewLine)
    }
    Write-IniReport -Builder $Builder
}

Write-IntegrationLog "BEGIN action=$Action installRoot='$InstallRoot' dataRoot='$DataRoot' configRoot='$ConfigRoot'"

if ($Action -in @('Detect', 'Roots')) {
    if ([string]::IsNullOrWhiteSpace($Out)) {
        throw "-Out is required for -Action $Action"
    }
    $Out = [System.IO.Path]::GetFullPath($Out)
    if ($Action -eq 'Detect') { Write-DetectReport } else { Write-RootsReport }
    Write-IntegrationLog "END action=$Action out='$Out'"
    return
}

if ($RegistryUnread) {
    Write-IntegrationLog "END action=$Action registry=unread"
    return
}

if ($Action -eq 'Install') {
    if ($CopilotJetBrains) {
        if (Test-JetBrainsCopilotPresent -ConfigPath $CopilotJetBrainsConfigPath) {
            Install-JsonClient -Id 'copilot-jetbrains' -DisplayName 'GitHub Copilot (JetBrains / IntelliJ)' `
                -ConfigPath $CopilotJetBrainsConfigPath -ContainerName 'servers'
        }
        else {
            Fail-Or-Warn "GitHub Copilot (JetBrains / IntelliJ) was selected, but the plugin's own configuration directory does not exist; nothing was created."
        }
    }
    if ($ClaudeDesktop) {
        Install-JsonClient -Id 'claude-desktop' -DisplayName 'Claude Desktop' `
            -ConfigPath $ClaudeDesktopConfigPath -ContainerName 'mcpServers'
    }
    if ($CopilotCli) {
        Install-CliClient -Id 'copilot-cli' -DisplayName 'GitHub Copilot CLI' -ToolName 'copilot' `
            -GetArguments @('mcp', 'get', 'morpheus', '--json') -RemoveArguments @('mcp', 'remove', 'morpheus')
    }
    if ($ClaudeCode) {
        Install-CliClient -Id 'claude-code' -DisplayName 'Claude Code' -ToolName 'claude' `
            -GetArguments @('mcp', 'get', 'morpheus') -RemoveArguments @('mcp', 'remove', 'morpheus')
    }
    if ($Codex) {
        Install-CliClient -Id 'codex' -DisplayName 'OpenAI Codex' -ToolName 'codex' `
            -GetArguments @('mcp', 'get', 'morpheus') -RemoveArguments @('mcp', 'remove', 'morpheus')
    }
    Save-ManagedState
    Write-IntegrationLog "END action=Install managed=$($ManagedEntries.Count)"
    Write-Host "MORPHEUS native MCP client integration complete. Managed clients: $($ManagedEntries.Count)"
    Write-Host "Log: $LogPath"
    if ($PassThru) { foreach ($Id in $Outcomes.Keys) { [pscustomobject]@{ Id = $Id; Outcome = $Outcomes[$Id] } } }
    return
}

# Uninstall is state-driven. MORPHEUS never removes an identically named entry
# that it did not create, and compatible pre-existing entries are never removed.
foreach ($Entry in @($ManagedEntries)) {
    if ([string]$Entry.kind -eq 'json') {
        Uninstall-JsonClient -Entry $Entry
    }
    elseif ([string]$Entry.kind -eq 'cli') {
        Uninstall-CliClient -Entry $Entry
    }
    else {
        Fail-Or-Warn "Unknown managed MCP client integration kind '$($Entry.kind)' for '$($Entry.id)'."
    }
}

Save-ManagedState
Write-IntegrationLog "END action=Uninstall remaining=$($ManagedEntries.Count)"
if ($ManagedEntries.Count -eq 0) {
    Write-Host 'MORPHEUS native MCP client integrations removed.' -ForegroundColor Green
}
else {
    Write-Warning "Some MORPHEUS MCP client integrations could not be removed. See $LogPath"
}
