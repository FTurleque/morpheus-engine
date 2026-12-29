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

$ManagedEntries = @()
if (Test-Path -LiteralPath $StatePath -PathType Leaf) {
    try {
        $ExistingState = Read-JsonObject -Path $StatePath
        $ExistingClients = Get-ObjectPropertyValue -Root $ExistingState -Name 'clients'
        if ($null -ne $ExistingClients) {
            $ManagedEntries = @($ExistingClients)
        }
    }
    catch {
        Fail-Or-Warn "Unable to read existing MCP integration state: $($_.Exception.Message)"
        $ManagedEntries = @()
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

function Save-ManagedState {
    if ($script:ManagedEntries.Count -eq 0) {
        Remove-Item -LiteralPath $StatePath -Force -ErrorAction SilentlyContinue
        return
    }
    $State = [pscustomobject][ordered]@{
        formatVersion = 1
        updatedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
        installRoot = $InstallRoot
        dataRoot = $DataRoot
        configRoot = $ConfigRoot
        clients = @($script:ManagedEntries)
    }
    Write-JsonObject -Path $StatePath -Value $State
}

function Upsert-ManagedEntry([object] $Entry) {
    $script:ManagedEntries = @($script:ManagedEntries | Where-Object { $_.id -ne $Entry.id }) + @($Entry)
    Save-ManagedState
}

function Remove-ManagedEntry([string] $Id) {
    $script:ManagedEntries = @($script:ManagedEntries | Where-Object { $_.id -ne $Id })
    Save-ManagedState
}

function Test-ManagedJsonEntryMatches([object] $Entry, [object] $Current) {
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

function Test-DesiredJsonEntryMatches([object] $Current) {
    $Expected = [pscustomobject]@{ command = $MorpheusExe; dataRoot = $DataRoot; configRoot = $ConfigRoot }
    return Test-ManagedJsonEntryMatches -Entry $Expected -Current $Current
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

function Invoke-NativeCapture([string] $File, [string[]] $Arguments) {
    $PowerShellHost = [System.Diagnostics.Process]::GetCurrentProcess().MainModule.FileName
    if ([System.IO.Path]::GetExtension($File).Equals('.ps1', [StringComparison]::OrdinalIgnoreCase)) {
        $PowerShellHost = Resolve-CommandPath -Name 'pwsh'
        if ([string]::IsNullOrWhiteSpace($PowerShellHost)) {
            return [pscustomobject]@{ ExitCode = -2; Output = "PowerShell 6+ (pwsh.exe) is required to invoke '$File'." }
        }
    }

    $Payload = [pscustomobject][ordered]@{ file = $File; arguments = @($Arguments) } | ConvertTo-Json -Depth 4 -Compress
    $PayloadBase64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($Payload))
    $ChildScript = @'
$ErrorActionPreference = 'Continue'
try {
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
    $StartInfo.CreateNoWindow = $true
    $StartInfo.RedirectStandardInput = $true
    $StartInfo.RedirectStandardOutput = $true
    $StartInfo.RedirectStandardError = $true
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
            return [pscustomobject]@{ ExitCode = -3; Output = "Command '$File' timed out after $NativeCommandTimeoutSeconds seconds." }
        }
        $Process.WaitForExit()
        $OutputParts = @()
        if (-not [string]::IsNullOrWhiteSpace($StandardOutput.Result)) { $OutputParts += $StandardOutput.Result.Trim() }
        if (-not [string]::IsNullOrWhiteSpace($StandardError.Result)) { $OutputParts += $StandardError.Result.Trim() }
        return [pscustomobject]@{ ExitCode = $Process.ExitCode; Output = ($OutputParts -join [Environment]::NewLine).Trim() }
    }
    catch {
        Stop-NativeProcessTree -Process $Process
        return [pscustomobject]@{ ExitCode = -1; Output = $_.Exception.Message }
    }
    finally { $Process.Dispose() }
}

function Test-ManagedCliProbeMatches([object] $Entry, [object] $Probe) {
    if ($Probe.ExitCode -ne 0 -or [string]::IsNullOrWhiteSpace([string]$Probe.Output)) { return $false }
    $Normalized = ([string]$Probe.Output).Replace('\\', '\')
    $ExpectedData = if ($Entry.PSObject.Properties['dataRoot']) { [string]$Entry.dataRoot } else { $DataRoot }
    $ExpectedConfig = if ($Entry.PSObject.Properties['configRoot']) { [string]$Entry.configRoot } else { $ConfigRoot }
    return $Normalized.IndexOf([string]$Entry.command, [StringComparison]::OrdinalIgnoreCase) -ge 0 -and
            $Normalized.IndexOf($ExpectedData, [StringComparison]::OrdinalIgnoreCase) -ge 0 -and
            $Normalized.IndexOf($ExpectedConfig, [StringComparison]::OrdinalIgnoreCase) -ge 0 -and
            $Normalized.IndexOf('--stdio', [StringComparison]::OrdinalIgnoreCase) -ge 0
}

function Test-DesiredCliProbeMatches([object] $Probe) {
    $Expected = [pscustomobject]@{ command = $MorpheusExe; dataRoot = $DataRoot; configRoot = $ConfigRoot }
    return Test-ManagedCliProbeMatches -Entry $Expected -Probe $Probe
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

function Install-CliClient(
    [string] $Id, [string] $DisplayName, [string] $ToolName,
    [string[]] $GetArguments, [string[]] $AddArguments, [string[]] $RemoveArguments
) {
    try {
        $ToolPath = Resolve-CliCandidate -Name $ToolName
        if ([string]::IsNullOrWhiteSpace($ToolPath)) {
            Fail-Or-Warn "$DisplayName was selected, but no working '$ToolName' executable was found on PATH."
            return
        }
        $Managed = Get-ManagedEntry -Id $Id
        $Probe = Invoke-NativeCapture -File $ToolPath -Arguments $GetArguments
        if ($Probe.ExitCode -eq 0) {
            if (Test-DesiredCliProbeMatches -Probe $Probe) {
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
            if ((Get-EntryOwnership -Entry $Managed) -eq 'preexisting') {
                Fail-Or-Warn "$DisplayName had a pre-existing MORPHEUS MCP entry and it no longer matches; preserving it."
                return
            }
            if (-not (Test-ManagedCliProbeMatches -Entry $Managed -Probe $Probe)) {
                Fail-Or-Warn "$DisplayName MCP entry 'morpheus' was modified after MORPHEUS configured it; preserving it."
                return
            }
            # Outdated, and written by MORPHEUS: this manager updates the entries of JSON clients only (RepairSupported).
            Write-IntegrationLog ("PRESERVE client=$Id reason=outdated-entry-not-updated changed=$(Get-RepairCause -Entry $Managed)" +
                " command='$($Managed.command)' dataRoot='$($Managed.dataRoot)' configRoot='$($Managed.configRoot)'")
            Fail-Or-Warn ("$DisplayName keeps its outdated MORPHEUS entry, with data '$($Managed.dataRoot)' and configuration " +
                "'$($Managed.configRoot)'. To update it, run '$ToolName $($RemoveArguments -join ' ')', then configure this client again.")
            return
        }
        if ($Probe.ExitCode -eq -2) { throw $Probe.Output }
        $Add = Invoke-NativeCapture -File $ToolPath -Arguments $AddArguments
        if ($Add.ExitCode -ne 0) { throw "add command failed (exit=$($Add.ExitCode)): $($Add.Output)" }
        Upsert-ManagedEntry (New-CliStateEntry -Id $Id -DisplayName $DisplayName -ToolName $ToolName `
            -ToolPath $ToolPath -GetArguments $GetArguments -RemoveArguments $RemoveArguments -Ownership 'managed')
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
        $Probe = Invoke-NativeCapture -File $ToolPath -Arguments @($Entry.getArguments)
        if ($Probe.ExitCode -ne 0) { Remove-ManagedEntry -Id ([string]$Entry.id); return }
        if (-not (Test-ManagedCliProbeMatches -Entry $Entry -Probe $Probe)) {
            Fail-Or-Warn "$($Entry.displayName) MCP entry 'morpheus' no longer matches the entry managed by MORPHEUS; it was preserved."
            return
        }
        $Remove = Invoke-NativeCapture -File $ToolPath -Arguments @($Entry.removeArguments)
        if ($Remove.ExitCode -ne 0) { throw "remove command failed (exit=$($Remove.ExitCode)): $($Remove.Output)" }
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

function Get-JsonClientState(
    [string] $Id, [string] $DisplayName, [string] $ConfigPath, [string] $ContainerName, [bool] $ClientPresent
) {
    if (-not $ClientPresent) {
        return New-ClientState $false $false $false $false "$DisplayName is not detected on this machine."
    }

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
    if (-not (Test-ManagedJsonEntryMatches -Entry $Managed -Current $Existing)) {
        return New-ClientState $false $false $false $true "$DisplayName - the 'morpheus' MCP entry was modified manually; left as-is."
    }
    return New-ManagedState -Entry $Managed -DisplayName $DisplayName -RepairSupported $true
}

function Get-CliClientState([string] $Id, [string] $DisplayName, [string] $ToolName, [string[]] $GetArguments) {
    $ToolPath = Resolve-CliCandidate -Name $ToolName
    if ([string]::IsNullOrWhiteSpace($ToolPath)) {
        return New-ClientState $false $false $false $false "$DisplayName is not detected (no working '$ToolName' executable found on PATH)."
    }
    $Managed = Get-ManagedEntry -Id $Id
    $Probe = Invoke-NativeCapture -File $ToolPath -Arguments $GetArguments
    if ($Probe.ExitCode -ne 0) {
        return New-ClientState $true $false $false $false "$DisplayName detected - available for configuration."
    }
    if ($null -eq $Managed) {
        return New-ClientState $false $false $false $true "An MCP configuration named 'morpheus' already exists and does not belong to MORPHEUS."
    }
    if ((Get-EntryOwnership -Entry $Managed) -eq 'preexisting') {
        return New-ClientState $false $true $false $false "$DisplayName - already configured."
    }
    if (-not (Test-ManagedCliProbeMatches -Entry $Managed -Probe $Probe)) {
        return New-ClientState $false $false $false $true "$DisplayName - the 'morpheus' MCP entry was modified manually; left as-is."
    }
    return New-ManagedState -Entry $Managed -DisplayName $DisplayName -RepairSupported $false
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
            -GetArguments @('mcp', 'get', 'morpheus', '--json')
        'claude-code' = Get-CliClientState -Id 'claude-code' -DisplayName 'Claude Code' -ToolName 'claude' `
            -GetArguments @('mcp', 'get', 'morpheus')
        'codex' = Get-CliClientState -Id 'codex' -DisplayName 'OpenAI Codex' -ToolName 'codex' `
            -GetArguments @('mcp', 'get', 'morpheus')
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
            -GetArguments @('mcp', 'get', 'morpheus', '--json') `
            -AddArguments @('mcp', 'add', 'morpheus', '--env', "MORPHEUS_DATA_DIR=$DataRoot", '--env', "MORPHEUS_CONFIG_DIR=$ConfigRoot", '--', $MorpheusExe, 'mcp', '--stdio') `
            -RemoveArguments @('mcp', 'remove', 'morpheus')
    }
    if ($ClaudeCode) {
        Install-CliClient -Id 'claude-code' -DisplayName 'Claude Code' -ToolName 'claude' `
            -GetArguments @('mcp', 'get', 'morpheus') `
            -AddArguments @('mcp', 'add', 'morpheus', '--scope', 'user', '--env', "MORPHEUS_DATA_DIR=$DataRoot", '--env', "MORPHEUS_CONFIG_DIR=$ConfigRoot", '--', $MorpheusExe, 'mcp', '--stdio') `
            -RemoveArguments @('mcp', 'remove', 'morpheus')
    }
    if ($Codex) {
        Install-CliClient -Id 'codex' -DisplayName 'OpenAI Codex' -ToolName 'codex' `
            -GetArguments @('mcp', 'get', 'morpheus') `
            -AddArguments @('mcp', 'add', 'morpheus', '--env', "MORPHEUS_DATA_DIR=$DataRoot", '--env', "MORPHEUS_CONFIG_DIR=$ConfigRoot", '--', $MorpheusExe, 'mcp', '--stdio') `
            -RemoveArguments @('mcp', 'remove', 'morpheus')
    }
    Save-ManagedState
    Write-IntegrationLog "END action=Install managed=$($ManagedEntries.Count)"
    Write-Host "MORPHEUS native MCP client integration complete. Managed clients: $($ManagedEntries.Count)"
    Write-Host "Log: $LogPath"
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
