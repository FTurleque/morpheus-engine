[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $SmokeSetupExePath
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

if ($env:OS -ne 'Windows_NT') {
    throw 'MORPHEUS Windows setup MCP smoke verification must run on Windows.'
}
if (-not (Test-Path -LiteralPath $SmokeSetupExePath -PathType Leaf)) {
    throw "Smoke setup executable not found: $SmokeSetupExePath"
}
$SmokeSetupExePath = (Resolve-Path -LiteralPath $SmokeSetupExePath).Path

function Assert-True([bool] $Condition, [string] $Message) {
    if (-not $Condition) { throw $Message }
}

function Write-Utf8Json([string] $Path, [object] $Value) {
    $Parent = Split-Path -Parent $Path
    New-Item -ItemType Directory -Force -Path $Parent | Out-Null
    $Json = $Value | ConvertTo-Json -Depth 32
    [System.IO.File]::WriteAllText($Path, $Json + [Environment]::NewLine, [System.Text.UTF8Encoding]::new($false))
}

function Read-Json([string] $Path) {
    return Get-Content -Raw -LiteralPath $Path | ConvertFrom-Json
}

. (Join-Path $PSScriptRoot 'lib\New-FakeMcpCli.ps1')

# This is the exact code path a real user drives interactively (wizard -> detect -> select ->
# CurStepChanged -> ConfigureNativeMcpClients -> configure-mcp-clients-setup.ps1 -> the manager); the only
# thing this script does differently is provide the selection via /MORPHEUSMCPCLIENTS instead of a mouse
# click, because a silent install never shows wizard pages. MORPHEUS_SMOKE_* env vars are what let a smoke
# build point that same code path at sandboxed files instead of the real Claude Desktop configuration.
function Invoke-SmokeSetup([string] $InstallDirValue, [string] $LogPath, [string] $Clients, [string[]] $Roots = @()) {
    $InstallArgs = @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/CURRENTUSER', '/NOICONS',
        '/TASKS=', ('/DIR="' + $InstallDirValue + '"'), ('/LOG="' + $LogPath + '"')) + $Roots
    if ($Clients -ne '') { $InstallArgs += '/MORPHEUSMCPCLIENTS=' + $Clients }
    $Process = Start-Process -FilePath $SmokeSetupExePath -ArgumentList $InstallArgs -Wait -PassThru -NoNewWindow
    return $Process.ExitCode
}

# The smoke build's AppId (MORPHEUS.iss, #ifdef SmokeMode) is deliberately distinct and stable so this test's
# HKCU uninstall key can never be confused with -- or collide with -- the real production installation's.
$SmokeRegistryKey = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{6BF23F0E-6C9B-4B5A-9E51-8B6D1F0C7E42}_is1'

# The user environment of the smoke build, compiled into it: it has no way to reach HKCU\Environment.
$SmokeSoftwareKey = 'HKCU:\Software\MORPHEUS Setup Smoke'
$SmokeEnvironmentKey = Join-Path $SmokeSoftwareKey 'Environment'

function Get-SmokeVariable([string] $Name) {
    if (-not (Test-Path -LiteralPath $SmokeEnvironmentKey)) { return $null }
    return (Get-Item -LiteralPath $SmokeEnvironmentKey).GetValue($Name, $null, 'DoNotExpandEnvironmentNames')
}

function Get-RememberedValue([string] $Name) {
    if (-not (Test-Path -LiteralPath $SmokeRegistryKey)) { return $null }
    return (Get-Item -LiteralPath $SmokeRegistryKey).GetValue("Inno Setup CodeFile: $Name", $null)
}

# What a run may not change on the machine, as fingerprints: a value of the user environment can be a secret, so a failure
# names the item and never shows a value.
function Get-Fingerprint([string] $Text) {
    $Sha256 = [System.Security.Cryptography.SHA256]::Create()
    try { return [BitConverter]::ToString($Sha256.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($Text))) }
    finally { $Sha256.Dispose() }
}

function Get-RealMachineState {
    $LocalAppData = [Environment]::GetFolderPath('LocalApplicationData')
    $UserHome = [Environment]::GetFolderPath('UserProfile')
    $State = [ordered]@{}
    foreach ($Key in @('HKCU:\Environment',
            'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{4D0DC052-2FD6-49F5-88F4-E32C9B1EB67A}_is1')) {
        $State[$Key] = 'absent'
        if (Test-Path -LiteralPath $Key) {
            $Item = Get-Item -LiteralPath $Key
            $State[$Key] = Get-Fingerprint -Text (@($Item.GetValueNames() | Sort-Object | ForEach-Object {
                        "$_|$($Item.GetValueKind($_))|$($Item.GetValue($_, $null, 'DoNotExpandEnvironmentNames'))" }) -join "`n")
        }
    }
    foreach ($File in @($RealClaudeDesktopConfig, $RealFailureLog,
            (Join-Path $LocalAppData 'github-copilot\intellij\mcp.json'),
            (Join-Path $LocalAppData 'MORPHEUS\mcp-client-integrations.json'),
            (Join-Path $LocalAppData 'MORPHEUS\mcp-clients.log'),
            (Join-Path $LocalAppData 'Programs\MORPHEUS\.morpheus-install.json'),
            (Join-Path ([Environment]::GetFolderPath('Programs')) 'MORPHEUS\MORPHEUS.lnk'),
            (Join-Path $UserHome '.claude.json'),
            (Join-Path $UserHome '.codex\config.toml'),
            (Join-Path $UserHome '.copilot\mcp-config.json'))) {
        $State[$File] = if (Test-Path -LiteralPath $File) { (Get-FileHash -LiteralPath $File -Algorithm SHA256).Hash } else { 'absent' }
    }
    return $State
}

function Assert-RealMachineUntouched([object] $Before, [string] $When) {
    $After = Get-RealMachineState
    foreach ($Name in $Before.Keys) {
        Assert-True ($After[$Name] -ceq $Before[$Name]) "The real machine changed during the smoke run ($When): $Name. An AI client left open writes into its own file: close it, then run again."
    }
}

$Root = Join-Path ([System.IO.Path]::GetTempPath()) ("morpheus-setup-mcp-smoke-" + [Guid]::NewGuid())
New-Item -ItemType Directory -Force -Path $Root | Out-Null
$InstallDir = Join-Path $Root 'MORPHEUS smoke install'
$ClaudeDesktopConfig = Join-Path $Root 'claude-desktop\claude_desktop_config.json'
$DataRoot = Join-Path $Root 'data'
$ConfigRoot = Join-Path $Root 'config'
$StatePath = Join-Path $Root 'state\mcp-client-integrations.json'
$LogPathRoot = Join-Path $Root 'logs\mcp-clients.log'
$BackupRoot = Join-Path $Root 'backups'
$RealClaudeDesktopConfig = Join-Path $env:APPDATA 'Claude\claude_desktop_config.json'
$FailureLog = Join-Path $Root 'logs\install.log'
$RealFailureLog = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'MORPHEUS\install.log'

$SmokeEnvNames = @(
    'MORPHEUS_SMOKE_MODE', 'MORPHEUS_SMOKE_DATA_ROOT', 'MORPHEUS_SMOKE_CONFIG_ROOT',
    'MORPHEUS_SMOKE_STATE_PATH', 'MORPHEUS_SMOKE_LOG_PATH', 'MORPHEUS_SMOKE_BACKUP_ROOT',
    'MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH', 'MORPHEUS_SMOKE_INSTALL_LOG_PATH',
    'MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH', 'MORPHEUS_SMOKE_DEFAULT_DATA_ROOT', 'MORPHEUS_SMOKE_DEFAULT_CONFIG_ROOT',
    'MORPHEUS_SMOKE_HOME', 'Path',
    # Settings of the machine that the installed program would follow to a real database or real logs.
    'MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR', 'MORPHEUS_DB', 'MORPHEUS_LOGS_DIR', 'MORPHEUS_BACKUPS_DIR'
)
$DefaultDataRoot = Join-Path $Root 'default\data'
$DefaultConfigRoot = Join-Path $Root 'default\config'
$SavedEnv = @{}
foreach ($Name in $SmokeEnvNames) { $SavedEnv[$Name] = [Environment]::GetEnvironmentVariable($Name) }

# Before the try: its cleanup removes these keys, which belong to another run here.
# An interrupted run leaves an uninstaller that refuses to start without the variables of that run: the message names what to
# remove by hand.
$Leftovers = @(@($SmokeRegistryKey, $SmokeSoftwareKey) | Where-Object { Test-Path -LiteralPath $_ })
if (Test-Path -LiteralPath $SmokeRegistryKey) {
    $LeftInstallation = [string](Get-Item -LiteralPath $SmokeRegistryKey).GetValue('InstallLocation', '')
    if ($LeftInstallation -ne '') { $Leftovers += $LeftInstallation }
}
Assert-True ($Leftovers.Count -eq 0) "Another smoke run is open, or was interrupted. If none is open, remove by hand: $($Leftovers -join ' ; ')"

try {
    $RealMachineBefore = Get-RealMachineState
    $RealConfigExistedBefore = Test-Path -LiteralPath $RealClaudeDesktopConfig
    $RealConfigHashBefore = if ($RealConfigExistedBefore) { (Get-FileHash -LiteralPath $RealClaudeDesktopConfig -Algorithm SHA256).Hash } else { $null }

    # A "detectable" Claude Desktop sandbox: a foreign MCP server and an unrelated root property, so this
    # test proves both that a fresh sandbox is classified Available (no 'morpheus' key yet) and that
    # everything unrelated survives the real Setup.exe's write.
    Write-Utf8Json -Path $ClaudeDesktopConfig -Value ([pscustomobject][ordered]@{
        mcpServers = [pscustomobject][ordered]@{
            filesystem = [pscustomobject][ordered]@{ command = 'npx'; args = @('fs-server') }
        }
        keepMe = 'smoke-value'
    })

    foreach ($Name in @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR', 'MORPHEUS_DB', 'MORPHEUS_LOGS_DIR', 'MORPHEUS_BACKUPS_DIR')) {
        [Environment]::SetEnvironmentVariable($Name, $null)
    }
    # Setup and its uninstaller look the clients up on the PATH they inherit: none of the machine is there to be started.
    $env:Path = "$env:SystemRoot\System32;$env:SystemRoot"
    foreach ($Name in @('copilot', 'claude', 'codex')) {
        Assert-True ($null -eq (Get-Command $Name -ErrorAction SilentlyContinue)) "The client '$Name' of the machine is still reachable."
    }
    $env:MORPHEUS_SMOKE_MODE = '1'
    $env:MORPHEUS_SMOKE_HOME = $Root
    $env:MORPHEUS_SMOKE_DEFAULT_DATA_ROOT = $DefaultDataRoot
    $env:MORPHEUS_SMOKE_DEFAULT_CONFIG_ROOT = $DefaultConfigRoot
    $env:MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH = Join-Path $Root 'no-jetbrains\mcp.json'
    $env:MORPHEUS_SMOKE_DATA_ROOT = $DataRoot
    $env:MORPHEUS_SMOKE_CONFIG_ROOT = $ConfigRoot
    $env:MORPHEUS_SMOKE_STATE_PATH = $StatePath
    $env:MORPHEUS_SMOKE_LOG_PATH = $LogPathRoot
    $env:MORPHEUS_SMOKE_BACKUP_ROOT = $BackupRoot
    $env:MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH = $ClaudeDesktopConfig
    $env:MORPHEUS_SMOKE_INSTALL_LOG_PATH = $FailureLog

    # --- A smoke Setup that misses one location refuses to start, or it would use the one of the machine ------------
    $env:MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH = $null
    try { $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath (Join-Path $Root 'unconfined.log') -Clients '' }
    finally { $env:MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH = Join-Path $Root 'no-jetbrains\mcp.json' }
    Assert-True ($ExitCode -ne 0) 'A smoke Setup started although a location was missing.'
    Assert-True (-not (Test-Path -LiteralPath $InstallDir)) 'A refused smoke Setup created the program directory.'

    # --- Real wizard end to end: preflight detects the sandboxed client -> /MORPHEUSMCPCLIENTS selects it
    # (the same ApplyCommandLineClientSelection an interactive checkbox click would use) -> CurStepChanged ->
    # ConfigureNativeMcpClients -> configure-mcp-clients-setup.ps1 -> the manager writes the config. ----------
    $Log1 = Join-Path $Root 'install.log'
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath $Log1 -Clients 'claude-desktop'
    Assert-True ($ExitCode -eq 0) "Smoke install failed with exit code $ExitCode. See $Log1"
    Assert-True (Test-Path -LiteralPath $SmokeRegistryKey) 'Smoke install did not register its own (smoke) per-user uninstall key.'

    $MorpheusExe = Join-Path $InstallDir 'morpheus.exe'
    Assert-True (Test-Path -LiteralPath $MorpheusExe -PathType Leaf) 'Smoke install did not place morpheus.exe.'

    $ConfigAfterInstall = Read-Json -Path $ClaudeDesktopConfig
    Assert-True ($ConfigAfterInstall.mcpServers.morpheus.command -eq $MorpheusExe) 'Wizard-selected client integration did not write the expected morpheus.exe path.'
    Assert-True (@($ConfigAfterInstall.mcpServers.morpheus.args).Count -eq 2 -and
        [string]$ConfigAfterInstall.mcpServers.morpheus.args[0] -eq 'mcp' -and
        [string]$ConfigAfterInstall.mcpServers.morpheus.args[1] -eq '--stdio') 'Wizard-selected client integration did not write "mcp --stdio" args.'
    Assert-True ($ConfigAfterInstall.mcpServers.morpheus.env.MORPHEUS_DATA_DIR -eq $DataRoot) 'Wizard-selected client integration did not write the sandboxed MORPHEUS_DATA_DIR.'
    Assert-True ($ConfigAfterInstall.mcpServers.morpheus.env.MORPHEUS_CONFIG_DIR -eq $ConfigRoot) 'Wizard-selected client integration did not write the sandboxed MORPHEUS_CONFIG_DIR.'
    Assert-True ($null -ne $ConfigAfterInstall.mcpServers.filesystem) 'Pre-existing foreign MCP server was not preserved by the real Setup.exe.'
    Assert-True ($ConfigAfterInstall.keepMe -eq 'smoke-value') 'Pre-existing unrelated root property was not preserved by the real Setup.exe.'

    # Preflight (RunDetect) and the manager (ConfigureNativeMcpClients) share one BuildSmokeOverrideParameters
    # call site each in MORPHEUS.iss; this sandboxed state file only exists at all if both actually received
    # the identical injected -StatePath, which is the concrete proof they cannot diverge.
    Assert-True (Test-Path -LiteralPath $StatePath -PathType Leaf) 'Sandboxed state file was not created; preflight and the manager may have used different paths.'
    $State = Read-Json -Path $StatePath
    Assert-True (@(@($State.clients) | Where-Object { $_.id -eq 'claude-desktop' }).Count -eq 1) 'Managed state does not list exactly one claude-desktop integration.'

    Assert-True ((Test-Path -LiteralPath $RealClaudeDesktopConfig) -eq $RealConfigExistedBefore) "The real Claude Desktop configuration file's existence changed: smoke mode touched the real machine."
    if ($RealConfigExistedBefore) {
        Assert-True ((Get-FileHash -LiteralPath $RealClaudeDesktopConfig -Algorithm SHA256).Hash -eq $RealConfigHashBefore) 'The real Claude Desktop configuration file was modified: smoke mode touched the real machine.'
    }

    # --- Idempotent reinstall ----------------------------------------------------------------------------
    $BytesBefore = [System.IO.File]::ReadAllText($ClaudeDesktopConfig, [System.Text.Encoding]::UTF8)
    $Log2 = Join-Path $Root 'reinstall.log'
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath $Log2 -Clients 'claude-desktop'
    Assert-True ($ExitCode -eq 0) "Idempotent smoke reinstall failed with exit code $ExitCode. See $Log2"
    $BytesAfter = [System.IO.File]::ReadAllText($ClaudeDesktopConfig, [System.Text.Encoding]::UTF8)
    Assert-True ($BytesBefore -eq $BytesAfter) 'Idempotent reinstall rewrote the sandboxed configuration.'

    # --- A silent upgrade over an open MCP server closes nothing and names what is open ------------------
    # stdin stays an open pipe, as with a real client: an empty file would end the server at once.
    $RealFailureLogBefore = if (Test-Path -LiteralPath $RealFailureLog) { (Get-FileHash -LiteralPath $RealFailureLog -Algorithm SHA256).Hash } else { '' }
    $ServerStart = New-Object System.Diagnostics.ProcessStartInfo
    $ServerStart.FileName = $MorpheusExe
    $ServerStart.Arguments = 'mcp --stdio'
    $ServerStart.UseShellExecute = $false
    $ServerStart.CreateNoWindow = $true
    $ServerStart.RedirectStandardInput = $true
    $ServerStart.RedirectStandardOutput = $true
    $ServerStart.RedirectStandardError = $true
    $ServerStart.EnvironmentVariables['MORPHEUS_DATA_DIR'] = $DataRoot
    $ServerStart.EnvironmentVariables['MORPHEUS_CONFIG_DIR'] = $ConfigRoot
    $Server = [System.Diagnostics.Process]::Start($ServerStart)
    try {
        Start-Sleep -Seconds 3
        Assert-True (-not $Server.HasExited) 'morpheus.exe mcp --stdio did not stay up as a server.'
        $MarkerBefore = Get-Content -Raw -LiteralPath (Join-Path $InstallDir '.morpheus-install.json')
        $RefusedLog = Join-Path $Root 'refused.log'
        $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath $RefusedLog -Clients 'claude-desktop'
        Assert-True ($ExitCode -ne 0) 'A silent upgrade reported success although an MCP server was open.'
        Assert-True (-not $Server.HasExited) 'A silent upgrade closed the MCP server.'
        $Refusal = Get-Content -Raw -LiteralPath $FailureLog
        $Launcher = [System.IO.Path]::GetFileName([System.Diagnostics.Process]::GetCurrentProcess().MainModule.FileName)
        Assert-True ($Refusal -match ('morpheus\.exe x\d+ started by ' + [regex]::Escape($Launcher))) "install.log does not name morpheus.exe and its launcher: $Refusal"
        Assert-True ($Refusal.Contains('held: ' + $InstallDir) -and $Refusal.Contains('the previous version is kept')) "install.log does not name the held file and the version kept: $Refusal"
        Assert-True (-not $Refusal.Contains('--stdio')) 'install.log carries a command line.'
        $RefusedMessage = Get-Content -Raw -LiteralPath $RefusedLog
        # Windows spells one program powershell.exe or powershell.EXE, depending on how it was started.
        $Shown = ($RefusedMessage -split '\r?\n' | Select-String -SimpleMatch 'MORPHEUS' | Select-Object -Last 12) -join ' | '
        Assert-True ($RefusedMessage -match ('ouvert par ' + [regex]::Escape($Launcher))) "The message of the installer does not name the launcher ${Launcher}: $Shown"
        Assert-True ($RefusedMessage.Contains('Tenu ouvert par un programme : ' + $InstallDir) -and $RefusedMessage.Contains('est conserv')) 'The message of the installer does not name the held file and the version kept.'
        Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallDir '.morpheus-install.json')) -eq $MarkerBefore) 'A refused upgrade changed the installation.'
        Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallDir '.install-journal.json'))) 'A refused upgrade started a transaction.'
    }
    finally {
        # Its input ends, as when a client closes: the server and the launcher that waits for it end by themselves.
        $Server.StandardInput.Close()
        if (-not $Server.WaitForExit(30000)) { $Server.Kill() }
    }
    $RealFailureLogAfter = if (Test-Path -LiteralPath $RealFailureLog) { (Get-FileHash -LiteralPath $RealFailureLog -Algorithm SHA256).Hash } else { '' }
    Assert-True ($RealFailureLogBefore -eq $RealFailureLogAfter) 'The smoke refusal wrote into the real install.log.'
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath (Join-Path $Root 'after-close.log') -Clients 'claude-desktop'
    Assert-True ($ExitCode -eq 0) "The upgrade failed with exit code $ExitCode once the MCP server was closed."

    # --- A directory MORPHEUS did not create: the message gives the reason, no held file and no previous version ----
    $ForeignDir = Join-Path $Root 'foreign'
    New-Item -ItemType Directory -Force -Path $ForeignDir | Out-Null
    Set-Content -LiteralPath (Join-Path $ForeignDir 'mine.txt') -Value 'mine' -Encoding ascii
    $ForeignLog = Join-Path $Root 'foreign.log'
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $ForeignDir -LogPath $ForeignLog -Clients 'claude-desktop'
    Assert-True ($ExitCode -ne 0) 'Setup installed into a directory MORPHEUS did not create.'
    $ForeignMessage = Get-Content -Raw -LiteralPath $ForeignLog
    Assert-True ($ForeignMessage -match 'Motif : .*was not created by MORPHEUS') 'The message of the installer does not give the reason of the refusal.'
    Assert-True (-not $ForeignMessage.Contains('Tenu ouvert') -and -not $ForeignMessage.Contains('est conserv')) 'The message of the installer speaks of a held file or a previous version although there is none.'
    Assert-True (@(Get-ChildItem -LiteralPath $ForeignDir -Force).Count -eq 1) 'The refused installation changed a directory MORPHEUS did not create.'

    # --- A root under the program directory is refused by a silent install before anything is touched ----------------
    $TreeOf = { param($Directory) @(Get-ChildItem -LiteralPath $Directory -Recurse -Force | Sort-Object -Property FullName |
            ForEach-Object { "$($_.FullName)|$($_.LastWriteTimeUtc.Ticks)|$(if ($_ -is [System.IO.FileInfo]) { $_.Length })" }) -join "`n" }
    $TreeBefore = & $TreeOf $InstallDir
    $RootCases = @(
        @{ Name = 'MORPHEUS_SMOKE_DATA_ROOT'; Under = (Join-Path $InstallDir 'data').ToUpperInvariant(); Usual = $DataRoot }
        @{ Name = 'MORPHEUS_SMOKE_CONFIG_ROOT'; Under = $InstallDir; Usual = $ConfigRoot }
    )
    foreach ($Case in $RootCases) {
        Remove-Item -LiteralPath $FailureLog -Force -ErrorAction SilentlyContinue
        [Environment]::SetEnvironmentVariable($Case.Name, $Case.Under)
        try { $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath (Join-Path $Root 'root-under-program.log') -Clients 'claude-desktop' }
        finally { [Environment]::SetEnvironmentVariable($Case.Name, $Case.Usual) }
        Assert-True ($ExitCode -ne 0) "A silent install accepted $($Case.Name) under the program directory."
        Assert-True (Test-Path -LiteralPath $FailureLog -PathType Leaf) "A refused root was not logged ($($Case.Name)); the code of Setup is $ExitCode."
        $RootRefusal = Get-Content -Raw -LiteralPath $FailureLog
        Assert-True ($RootRefusal.Contains('installation refused') -and $RootRefusal.Contains($Case.Under) -and $RootRefusal.Contains($InstallDir)) "install.log does not name the refused root and the program directory: $RootRefusal"
        Assert-True ($RootRefusal -match '(?m)^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ installation refused: ') "install.log does not date the refused root in UTC, like the engine: $RootRefusal"
        Assert-True ((& $TreeOf $InstallDir) -ceq $TreeBefore) "A refused root changed the installation ($($Case.Name))."
    }
    $FreshDir = Join-Path $Root 'fresh'
    $env:MORPHEUS_SMOKE_DATA_ROOT = Join-Path $FreshDir 'data'
    try { $ExitCode = Invoke-SmokeSetup -InstallDirValue $FreshDir -LogPath (Join-Path $Root 'fresh-refused.log') -Clients '' }
    finally { $env:MORPHEUS_SMOKE_DATA_ROOT = $DataRoot }
    Assert-True ($ExitCode -ne 0) 'Setup accepted a first installation over its own data directory.'
    Assert-True (-not (Test-Path -LiteralPath $FreshDir)) 'A refused first installation created the program directory.'
    $env:MORPHEUS_SMOKE_DATA_ROOT = $InstallDir + '-data'
    try { $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath (Join-Path $Root 'neighbour.log') -Clients '' }
    finally { $env:MORPHEUS_SMOKE_DATA_ROOT = $DataRoot }
    Assert-True ($ExitCode -eq 0) "Setup refused a data directory beside the program directory (exit code $ExitCode): $(Get-Content -Raw -LiteralPath $FailureLog)"

    # --- A manually modified managed entry survives the real Setup.exe's own uninstaller -----------------
    $Modified = Read-Json -Path $ClaudeDesktopConfig
    $Modified.mcpServers.morpheus.command = 'user-custom-morpheus.exe'
    Write-Utf8Json -Path $ClaudeDesktopConfig -Value $Modified

    $Uninstaller = Join-Path $InstallDir 'unins000.exe'
    $UninstallLog1 = Join-Path $Root 'uninstall1.log'
    $UninstallProcess = Start-Process -FilePath $Uninstaller -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', ('/LOG="' + $UninstallLog1 + '"')) -Wait -PassThru -NoNewWindow
    Assert-True ($UninstallProcess.ExitCode -eq 0) "Uninstall after manual modification failed with exit code $($UninstallProcess.ExitCode)."
    $ConfigAfterModifiedUninstall = Read-Json -Path $ClaudeDesktopConfig
    Assert-True ($ConfigAfterModifiedUninstall.mcpServers.morpheus.command -eq 'user-custom-morpheus.exe') 'A manually modified managed entry was not preserved by the real Setup.exe uninstaller.'
    Assert-True ($null -ne $ConfigAfterModifiedUninstall.mcpServers.filesystem) 'Foreign entry was lost while uninstalling a modified managed entry.'
    # The entry stays, so does the registry: it must keep the roots of the installation, not the default ones of the manager.
    $StateAfterModifiedUninstall = Read-Json -Path $StatePath
    Assert-True ($StateAfterModifiedUninstall.dataRoot -ceq $DataRoot -and $StateAfterModifiedUninstall.configRoot -ceq $ConfigRoot) "The uninstaller changed the roots of the client registry: data=$($StateAfterModifiedUninstall.dataRoot) configuration=$($StateAfterModifiedUninstall.configRoot)."
    Assert-True (-not (Test-Path -LiteralPath $InstallDir)) 'Program directory was not removed by uninstall.'
    Assert-True (-not (Test-Path -LiteralPath $SmokeRegistryKey)) 'Smoke per-user uninstall key was not removed after uninstall.'

    # --- A genuinely owned, unmodified entry is removed cleanly on uninstall -------------------------------
    # Reset to a fresh sandbox state so this scenario is not entangled with the manually modified entry above.
    Remove-Item -LiteralPath $StatePath -Force -ErrorAction SilentlyContinue
    Write-Utf8Json -Path $ClaudeDesktopConfig -Value ([pscustomobject][ordered]@{
        mcpServers = [pscustomobject][ordered]@{
            filesystem = [pscustomobject][ordered]@{ command = 'npx'; args = @('fs-server') }
        }
        keepMe = 'smoke-value'
    })

    $Log3 = Join-Path $Root 'install2.log'
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath $Log3 -Clients 'claude-desktop'
    Assert-True ($ExitCode -eq 0) "Second smoke install failed with exit code $ExitCode. See $Log3"
    $ConfigAfterSecondInstall = Read-Json -Path $ClaudeDesktopConfig
    Assert-True ($ConfigAfterSecondInstall.mcpServers.morpheus.command -eq $MorpheusExe) 'Second smoke install did not write the expected morpheus.exe path.'

    $UninstallLog2 = Join-Path $Root 'uninstall2.log'
    $UninstallProcess = Start-Process -FilePath $Uninstaller -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', ('/LOG="' + $UninstallLog2 + '"')) -Wait -PassThru -NoNewWindow
    Assert-True ($UninstallProcess.ExitCode -eq 0) "Clean uninstall failed with exit code $($UninstallProcess.ExitCode)."
    $ConfigAfterCleanUninstall = Read-Json -Path $ClaudeDesktopConfig
    Assert-True ($null -eq $ConfigAfterCleanUninstall.mcpServers.PSObject.Properties['morpheus']) 'A genuinely owned, unmodified managed entry was not removed on uninstall.'
    Assert-True ($null -ne $ConfigAfterCleanUninstall.mcpServers.filesystem) 'Foreign entry was lost while removing a managed entry.'
    Assert-True ($ConfigAfterCleanUninstall.keepMe -eq 'smoke-value') 'Unrelated root property was lost while removing a managed entry.'
    Assert-True (-not (Test-Path -LiteralPath $StatePath)) 'Managed state was not cleared after removing the only managed entry.'
    Assert-True (-not (Test-Path -LiteralPath $InstallDir)) 'Program directory was not removed by the clean uninstall.'
    Assert-True (-not (Test-Path -LiteralPath $SmokeRegistryKey)) 'Smoke per-user uninstall key was not removed after the clean uninstall.'

    # --- A database under the program directory: the upgrade refuses it, the uninstaller leaves it ------------------
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath (Join-Path $Root 'install3.log') -Clients ''
    Assert-True ($ExitCode -eq 0) "Third smoke install failed with exit code $ExitCode."
    $StateDirectory = Join-Path $InstallDir 'data'
    $Database = Join-Path $StateDirectory 'morpheus.db'
    New-Item -ItemType Directory -Force -Path $StateDirectory | Out-Null
    [System.IO.File]::WriteAllText($Database, "SQLite format 3$([char]0)the only copy", [System.Text.Encoding]::ASCII)
    $DatabaseHash = (Get-FileHash -LiteralPath $Database -Algorithm SHA256).Hash
    $StateLog = Join-Path $Root 'state-refused.log'
    $ExitCode = Invoke-SmokeSetup -InstallDirValue $InstallDir -LogPath $StateLog -Clients ''
    Assert-True ($ExitCode -ne 0) 'A silent upgrade went on although a database lies under the program directory.'
    $StateRefusal = Get-Content -Raw -LiteralPath $FailureLog
    Assert-True ($StateRefusal.Contains($Database)) "install.log does not name the database under the program directory: $StateRefusal"
    Assert-True ((Get-Content -Raw -LiteralPath $StateLog) -match ('Motif : .*' + [regex]::Escape($Database))) 'The message of the installer does not name the database under the program directory.'
    $SandboxedDirectories = @{ MORPHEUS_DATA_DIR = $DataRoot; MORPHEUS_CONFIG_DIR = $ConfigRoot; MORPHEUS_LOGS_DIR = (Join-Path $Root 'logs') }
    $SavedDirectories = @{}
    foreach ($Name in $SandboxedDirectories.Keys) { $SavedDirectories[$Name] = [Environment]::GetEnvironmentVariable($Name) }
    try {
        foreach ($Name in $SandboxedDirectories.Keys) { [Environment]::SetEnvironmentVariable($Name, $SandboxedDirectories[$Name]) }
        & $MorpheusExe '--version' | Out-Null
        Assert-True ($LASTEXITCODE -eq 0) 'The installed version does not answer after a refused upgrade.'
    }
    finally { foreach ($Name in $SandboxedDirectories.Keys) { [Environment]::SetEnvironmentVariable($Name, $SavedDirectories[$Name]) } }

    $UninstallProcess = Start-Process -FilePath $Uninstaller -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', ('/LOG="' + (Join-Path $Root 'uninstall3.log') + '"')) -Wait -PassThru -NoNewWindow
    Assert-True ($UninstallProcess.ExitCode -eq 0) "Uninstall over a database failed with exit code $($UninstallProcess.ExitCode)."
    Assert-True ((Test-Path -LiteralPath $Database) -and (Get-FileHash -LiteralPath $Database -Algorithm SHA256).Hash -eq $DatabaseHash) 'The uninstaller deleted or changed a database under the program directory.'
    $Remaining = @(Get-ChildItem -LiteralPath $InstallDir -Force | ForEach-Object { $_.Name })
    Assert-True ($Remaining.Count -eq 1 -and $Remaining[0] -eq 'data') "The uninstaller left program files behind: $($Remaining -join ', ')"
    Assert-True (-not (Test-Path -LiteralPath $SmokeRegistryKey)) 'Smoke per-user uninstall key was not removed after the uninstall over a database.'

    # --- The chosen roots, from one installation to the next ----------------------------------------------------------
    # MORPHEUS_SMOKE_DATA_ROOT and MORPHEUS_SMOKE_CONFIG_ROOT would hide the memory: from here on the real branches answer.
    $env:MORPHEUS_SMOKE_DATA_ROOT = $null
    $env:MORPHEUS_SMOKE_CONFIG_ROOT = $null
    Remove-Item -LiteralPath $StatePath -Force -ErrorAction SilentlyContinue
    $RootsDir = Join-Path $Root 'MORPHEUS roots'
    $RootsExe = Join-Path $RootsDir 'morpheus.exe'
    $RootsUninstaller = Join-Path $RootsDir 'unins000.exe'
    $FirstData = Join-Path $Root 'first data'
    $SecondData = Join-Path $Root 'second data'
    $ThirdData = Join-Path $Root 'third data'
    $ForeignData = Join-Path $Root 'foreign data'
    $DataDirParameter = { param($Directory) '/MORPHEUSDATADIR="' + $Directory + '"' }
    $ConfigDirParameter = { param($Directory) '/MORPHEUSCONFIGDIR="' + $Directory + '"' }

    # Runs one silent installation and returns what it wrote into install.log.
    function Install-Roots([string] $Name, [string] $Clients = '', [string[]] $Roots = @(), [switch] $Refused) {
        Remove-Item -LiteralPath $FailureLog -Force -ErrorAction SilentlyContinue
        $Code = Invoke-SmokeSetup -InstallDirValue $RootsDir -LogPath (Join-Path $Root "roots-$Name.log") -Clients $Clients -Roots $Roots
        Assert-True (Test-Path -LiteralPath $FailureLog -PathType Leaf) "[$Name] install.log was not written; the code of Setup is $Code."
        $Text = Get-Content -Raw -LiteralPath $FailureLog -Encoding UTF8
        if ($Refused) { Assert-True ($Code -ne 0) "[$Name] Setup accepted what it must refuse: $Text" }
        else { Assert-True ($Code -eq 0) "[$Name] Setup failed with exit code ${Code}: $Text" }
        return $Text
    }

    function Uninstall-Roots([string] $Name) {
        Remove-Item -LiteralPath $FailureLog -Force -ErrorAction SilentlyContinue
        $Process = Start-Process -FilePath $RootsUninstaller -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', ('/LOG="' + (Join-Path $Root "roots-$Name.log") + '"')) -Wait -PassThru -NoNewWindow
        Assert-True ($Process.ExitCode -eq 0) "[$Name] the uninstaller failed with exit code $($Process.ExitCode)."
        if (Test-Path -LiteralPath $FailureLog) { return Get-Content -Raw -LiteralPath $FailureLog -Encoding UTF8 }
        return ''
    }

    function Assert-Roots([string] $Name, [string] $Text, [string] $Data, [string] $DataSource, [string] $Config, [string] $ConfigSource) {
        $Expected = "installation roots: data=$Data ($DataSource) configuration=$Config ($ConfigSource)"
        Assert-True ($Text.Contains($Expected)) "[$Name] install.log does not say '$Expected': $Text"
        Assert-True ((Get-RememberedValue 'DataRoot') -ceq $Data -and (Get-RememberedValue 'ConfigRoot') -ceq $Config) "[$Name] the effective roots were not remembered."
    }

    function Assert-Variables([string] $Name, [object] $Data, [object] $Config) {
        Assert-True ((Get-SmokeVariable 'MORPHEUS_DATA_DIR') -ceq $Data) "[$Name] MORPHEUS_DATA_DIR is '$(Get-SmokeVariable 'MORPHEUS_DATA_DIR')', expected '$Data'."
        Assert-True ((Get-SmokeVariable 'MORPHEUS_CONFIG_DIR') -ceq $Config) "[$Name] MORPHEUS_CONFIG_DIR is '$(Get-SmokeVariable 'MORPHEUS_CONFIG_DIR')', expected '$Config'."
    }

    $ClientBytes = { [Convert]::ToBase64String([System.IO.File]::ReadAllBytes($ClaudeDesktopConfig)) }

    # A first Standard installation writes no variable.
    $Text = Install-Roots 'standard'
    Assert-Roots 'standard' $Text $DefaultDataRoot 'default' $DefaultConfigRoot 'default'
    Assert-Variables 'standard' $null $null

    # A named root is effective and remembered, the other keeps its value, and the terminal follows.
    $Text = Install-Roots 'named' -Clients 'claude-desktop' -Roots @(& $DataDirParameter $FirstData)
    Assert-Roots 'named' $Text $FirstData 'command line /MORPHEUSDATADIR' $DefaultConfigRoot 'previous installation'
    Assert-Variables 'named' $FirstData $DefaultConfigRoot
    $Client = (Read-Json -Path $ClaudeDesktopConfig).mcpServers.morpheus
    Assert-True ($Client.env.MORPHEUS_DATA_DIR -ceq $FirstData -and $Client.env.MORPHEUS_CONFIG_DIR -ceq $DefaultConfigRoot) '[named] the client did not receive the effective roots.'
    foreach ($Name in @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR')) { [Environment]::SetEnvironmentVariable($Name, (Get-SmokeVariable $Name)) }
    try { $Paths = (& $RootsExe 'paths' | Out-String) }
    finally { foreach ($Name in @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR')) { [Environment]::SetEnvironmentVariable($Name, $null) } }
    Assert-True ($LASTEXITCODE -eq 0 -and $Paths.Contains((Join-Path $FirstData 'morpheus.db'))) "[named] a terminal does not open the database of the chosen directory: $Paths"

    # A silent update that names nothing keeps both roots, and no client is to repair for them.
    $BytesBefore = & $ClientBytes
    $Text = Install-Roots 'update'
    Assert-Roots 'update' $Text $FirstData 'previous installation' $DefaultConfigRoot 'previous installation'
    Assert-Variables 'update' $FirstData $DefaultConfigRoot
    Assert-True (-not $Text.Contains('client left to repair')) "[update] a client is to repair although nothing changed: $Text"
    Assert-True ((& $ClientBytes) -ceq $BytesBefore) '[update] the client configuration changed.'

    # What is refused changes nothing: neither the program, nor the memory, nor the environment.
    $Junction = Join-Path $Root 'junction'
    New-Item -ItemType Junction -Path $Junction -Target $RootsDir | Out-Null
    $AbsentDrive = @([char[]]'QRSTUVWXYZ' | ForEach-Object { "${_}:\" } | Where-Object { -not (Test-Path -LiteralPath $_) })[0]
    $RefusedRoots = @(
        @{ Name = 'relative'; Roots = @('/MORPHEUSDATADIR=donnees'); Parameter = '/MORPHEUSDATADIR' }
        @{ Name = 'drive-relative'; Roots = @('/MORPHEUSDATADIR=C:donnees'); Parameter = '/MORPHEUSDATADIR' }
        @{ Name = 'empty'; Roots = @('/MORPHEUSDATADIR='); Parameter = '/MORPHEUSDATADIR' }
        @{ Name = 'relative-config'; Roots = @('/MORPHEUSCONFIGDIR=config'); Parameter = '/MORPHEUSCONFIGDIR' }
        @{ Name = 'absent-drive'; Roots = @(& $DataDirParameter "${AbsentDrive}data"); Parameter = '/MORPHEUSDATADIR' }
        @{ Name = 'under-program'; Roots = @(& $DataDirParameter (Join-Path $RootsDir 'data')); Parameter = '/MORPHEUSDATADIR' }
        @{ Name = 'under-program-config'; Roots = @(& $ConfigDirParameter $RootsDir); Parameter = '/MORPHEUSCONFIGDIR' }
        @{ Name = 'under-program-prefix'; Roots = @(& $DataDirParameter ('\\?\' + (Join-Path $RootsDir 'data'))); Parameter = '/MORPHEUSDATADIR' }
        @{ Name = 'under-program-junction'; Roots = @(& $DataDirParameter (Join-Path $Junction 'data')); Parameter = '/MORPHEUSDATADIR' }
    )
    $TreeBefore = & $TreeOf $RootsDir
    foreach ($Case in $RefusedRoots) {
        $Text = Install-Roots $Case.Name -Clients 'claude-desktop' -Roots $Case.Roots -Refused
        Assert-True ($Text.Contains('installation refused') -and $Text.Contains($Case.Parameter)) "[$($Case.Name)] install.log does not name the parameter: $Text"
        Assert-True ((& $TreeOf $RootsDir) -ceq $TreeBefore) "[$($Case.Name)] a refused root changed the installation."
        Assert-True ((Get-RememberedValue 'DataRoot') -ceq $FirstData -and (Get-RememberedValue 'ConfigRoot') -ceq $DefaultConfigRoot) "[$($Case.Name)] a refusal changed the remembered roots."
        Assert-Variables $Case.Name $FirstData $DefaultConfigRoot
        Assert-True ((& $ClientBytes) -ceq $BytesBefore) "[$($Case.Name)] a refusal changed the client configuration."
    }
    [System.IO.Directory]::Delete($Junction)

    # The engine refuses after the checks of the wizard: same result.
    $StateFile = Join-Path $RootsDir 'state.db'
    [System.IO.File]::WriteAllText($StateFile, "SQLite format 3$([char]0)", [System.Text.Encoding]::ASCII)
    $Text = Install-Roots 'engine-refusal' -Clients 'claude-desktop' -Roots @(& $DataDirParameter $SecondData) -Refused
    Assert-True ($Text.Contains($StateFile)) "[engine-refusal] another reason refused the installation: $Text"
    Assert-True ((Get-RememberedValue 'DataRoot') -ceq $FirstData) '[engine-refusal] the remembered root changed.'
    Assert-Variables 'engine-refusal' $FirstData $DefaultConfigRoot
    Assert-True ((& $ClientBytes) -ceq $BytesBefore) '[engine-refusal] the client configuration changed.'
    Remove-Item -LiteralPath $StateFile -Force

    # A remembered root goes through the same checks as a typed one.
    Set-ItemProperty -LiteralPath $SmokeRegistryKey -Name 'Inno Setup CodeFile: DataRoot' -Value "${AbsentDrive}data"
    $Text = Install-Roots 'remembered-absent-drive' -Refused
    Assert-True ($Text.Contains("${AbsentDrive}data") -and $Text.Contains('retenu de l')) "[remembered-absent-drive] install.log does not say where the root comes from: $Text"
    Set-ItemProperty -LiteralPath $SmokeRegistryKey -Name 'Inno Setup CodeFile: DataRoot' -Value (Join-Path $RootsDir 'data')
    $Text = Install-Roots 'remembered-under-program' -Refused
    Assert-True ($Text.Contains((Join-Path $RootsDir 'data')) -and $Text.Contains('retenu de l')) "[remembered-under-program] install.log does not say where the root comes from: $Text"
    Set-ItemProperty -LiteralPath $SmokeRegistryKey -Name 'Inno Setup CodeFile: DataRoot' -Value $FirstData

    # Other roots: a client nobody named keeps its own, byte for byte, and install.log says so.
    $Text = Install-Roots 'other-roots' -Roots @(& $DataDirParameter $SecondData)
    Assert-Roots 'other-roots' $Text $SecondData 'command line /MORPHEUSDATADIR' $DefaultConfigRoot 'previous installation'
    Assert-Variables 'other-roots' $SecondData $DefaultConfigRoot
    Assert-True ((& $ClientBytes) -ceq $BytesBefore) '[other-roots] a silent installation changed a client nobody named.'
    Assert-True ($Text.Contains("client left to repair: claude-desktop (changed: roots) data=$FirstData")) "[other-roots] install.log does not name the client left to repair: $Text"
    $Text = Install-Roots 'named-client' -Clients 'claude-desktop'
    $Client = (Read-Json -Path $ClaudeDesktopConfig).mcpServers.morpheus
    Assert-True ($Client.env.MORPHEUS_DATA_DIR -ceq $SecondData -and $Client.env.MORPHEUS_CONFIG_DIR -ceq $DefaultConfigRoot) '[named-client] the named client was not repaired.'
    Assert-True (-not $Text.Contains('client left to repair')) "[named-client] the repaired client is said to be left: $Text"

    # A command line client that refuses its update keeps its entry: the installation succeeds, install.log names this client
    # and not the other one, which carries the new roots. Once it accepts, the same command updates it.
    $FakeClients = Join-Path $Root 'fake clients'
    New-Item -ItemType Directory -Force -Path $FakeClients | Out-Null
    New-FakeMcpCli -Directory $FakeClients -Name 'claude' | Out-Null
    New-FakeMcpCli -Directory $FakeClients -Name 'codex' | Out-Null
    # The first start of a new program waits for the antivirus, and the detection waits 5 seconds: it must not meet a new one.
    foreach ($Name in @('claude', 'codex')) {
        & (Join-Path $FakeClients "$Name.exe") --version | Out-Null
        Assert-True ($LASTEXITCODE -eq 0) "[cli-client] the fake $Name does not start."
    }
    $env:Path = "$FakeClients;$env:Path"
    $FakeEntry = Join-Path $FakeClients 'claude.state'
    $FakeFaults = Join-Path $FakeClients 'claude.faults'
    $Gap = 'client without the requested values: '
    $Text = Install-Roots 'cli-client' -Clients 'claude-code,codex'
    Assert-True (-not $Text.Contains($Gap)) "[cli-client] a configured client is said to be outdated: $Text"
    Assert-True ($Text.Contains('client entry accepted, its values cannot be read back: codex') -and
        -not $Text.Contains('its values cannot be read back: claude-code')) "[cli-client] install.log does not say that codex hides its values: $Text"
    foreach ($Name in @('claude', 'codex')) {
        Assert-True (Test-Path -LiteralPath (Join-Path $FakeClients "$Name.state") -PathType Leaf) "[cli-client] the fake $Name received no entry: $Text"
    }
    $EntryBefore = Get-Content -Raw -LiteralPath $FakeEntry
    Assert-True ($EntryBefore.Contains("MORPHEUS_DATA_DIR=$SecondData") -and $EntryBefore.Contains("command=$RootsExe")) '[cli-client] the client did not receive the entry.'
    Set-Content -LiteralPath $FakeFaults -Value 'remove refuse 0 99' -Encoding ascii
    $Text = Install-Roots 'cli-outdated' -Clients 'claude-code,claude-desktop,codex' -Roots @(& $DataDirParameter $FirstData)
    Assert-True ($Text.Contains("${Gap}claude-code (roots)")) "[cli-outdated] install.log does not name the outdated client: $Text"
    Assert-True ($Text.Contains("client left to repair: codex (changed: roots) data=$SecondData") -and $Text.Contains('cannot update the entry of this client, even named')) "[cli-outdated] install.log does not say that codex keeps its entry: $Text"
    Assert-True (-not $Text.Contains("${Gap}claude-desktop")) "[cli-outdated] the updated client is said to be outdated: $Text"
    Assert-True ((Get-Content -Raw -LiteralPath $FakeEntry) -ceq $EntryBefore) '[cli-outdated] the entry of the client changed.'
    Assert-True ((Read-Json -Path $ClaudeDesktopConfig).mcpServers.morpheus.env.MORPHEUS_DATA_DIR -ceq $FirstData) '[cli-outdated] the other client was not updated.'
    # The uninstaller leaves an entry it cannot read: its user removes it.
    & (Join-Path $FakeClients 'codex.exe') mcp remove morpheus | Out-Null
    Remove-Item -LiteralPath $FakeFaults -Force
    $Text = Install-Roots 'cli-repaired' -Clients 'claude-code'
    Assert-True (-not $Text.Contains($Gap) -and (Get-Content -Raw -LiteralPath $FakeEntry).Contains("MORPHEUS_DATA_DIR=$FirstData")) "[cli-repaired] the client was not updated: $Text"
    $Text = Install-Roots 'cli-back' -Clients 'claude-code,claude-desktop' -Roots @(& $DataDirParameter $SecondData)
    Assert-True (-not $Text.Contains($Gap) -and (Get-Content -Raw -LiteralPath $FakeEntry) -ceq $EntryBefore) "[cli-back] the client did not come back to its first entry: $Text"

    # A value the user wrote stays, install.log names the database the terminal keeps, and the uninstaller leaves it too.
    Set-ItemProperty -LiteralPath $SmokeEnvironmentKey -Name 'MORPHEUS_DATA_DIR' -Value '%MORPHEUS_SMOKE_HOME%\foreign data' -Type ExpandString
    $Text = Install-Roots 'foreign-variable' -Roots @(& $DataDirParameter $ThirdData)
    Assert-Roots 'foreign-variable' $Text $ThirdData 'command line /MORPHEUSDATADIR' $DefaultConfigRoot 'previous installation'
    Assert-Variables 'foreign-variable' '%MORPHEUS_SMOKE_HOME%\foreign data' $DefaultConfigRoot
    Assert-True ($Text.Contains("user variable kept, the installer did not write it: MORPHEUS_DATA_DIR=$ForeignData")) "[foreign-variable] install.log does not name the kept value: $Text"
    Assert-True ($Text.Contains("terminal roots: data=$ForeignData configuration=$DefaultConfigRoot")) "[foreign-variable] install.log does not say which database the terminal keeps: $Text"
    foreach ($Directory in @($ThirdData, $DefaultConfigRoot)) {
        New-Item -ItemType Directory -Force -Path $Directory | Out-Null
        Set-Content -LiteralPath (Join-Path $Directory 'mine.txt') -Value 'mine' -Encoding ascii
    }
    $Text = Uninstall-Roots 'uninstall-foreign'
    Assert-Variables 'uninstall-foreign' '%MORPHEUS_SMOKE_HOME%\foreign data' $null
    Assert-True ($Text.Contains('user variable removed: MORPHEUS_CONFIG_DIR') -and $Text.Contains('user variable kept')) "[uninstall-foreign] install.log does not say what was removed and kept: $Text"
    foreach ($Directory in @($ThirdData, $DefaultConfigRoot)) {
        Assert-True (Test-Path -LiteralPath (Join-Path $Directory 'mine.txt')) "[uninstall-foreign] the uninstaller touched $Directory."
    }

    # With no memory, the user variable comes before the registry of the clients; alone, it holds the configuration too.
    $Text = Install-Roots 'variable-source'
    Assert-Roots 'variable-source' $Text $ForeignData 'user variable' (Join-Path $ForeignData 'config') 'user variable'
    Assert-Variables 'variable-source' '%MORPHEUS_SMOKE_HOME%\foreign data' (Join-Path $ForeignData 'config')
    [void](Uninstall-Roots 'uninstall-variable-source')
    Assert-Variables 'uninstall-variable-source' '%MORPHEUS_SMOKE_HOME%\foreign data' $null
    Remove-ItemProperty -LiteralPath $SmokeEnvironmentKey -Name 'MORPHEUS_DATA_DIR'

    # Back to the default roots: what the installer wrote goes.
    [void](Install-Roots 'custom-again' -Clients 'claude-desktop' -Roots @((& $DataDirParameter $FirstData), (& $ConfigDirParameter (Join-Path $Root 'first config'))))
    Assert-Variables 'custom-again' $FirstData (Join-Path $Root 'first config')
    $Text = Install-Roots 'back-to-default' -Clients 'claude-desktop' -Roots @((& $DataDirParameter $DefaultDataRoot), (& $ConfigDirParameter $DefaultConfigRoot))
    Assert-Roots 'back-to-default' $Text $DefaultDataRoot 'command line /MORPHEUSDATADIR' $DefaultConfigRoot 'command line /MORPHEUSCONFIGDIR'
    Assert-Variables 'back-to-default' $null $null

    # An installation of a version that remembered nothing: only the registry of the clients carries the roots. They are kept,
    # and the terminal, for which nobody chose them, stays where it is, at this installation and at the next one.
    [void](Install-Roots 'before-memory' -Clients 'claude-desktop' -Roots @(& $DataDirParameter $FirstData))
    $ForgetMemory = {
        foreach ($Name in @('DataRoot', 'ConfigRoot', 'WrittenDataDir', 'WrittenConfigDir', 'DataRootFromClients', 'ConfigRootFromClients')) {
            Remove-ItemProperty -LiteralPath $SmokeRegistryKey -Name "Inno Setup CodeFile: $Name" -ErrorAction SilentlyContinue
        }
    }
    & $ForgetMemory
    foreach ($Name in @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR')) { Remove-ItemProperty -LiteralPath $SmokeEnvironmentKey -Name $Name }
    $BytesBefore = & $ClientBytes
    foreach ($Case in @(@{ Name = 'registry-source'; Source = 'client registry' }, @{ Name = 'registry-source-again'; Source = 'previous installation' })) {
        $Text = Install-Roots $Case.Name
        Assert-Roots $Case.Name $Text $FirstData $Case.Source $DefaultConfigRoot $Case.Source
        Assert-Variables $Case.Name $null $null
        Assert-True ($Text.Contains("terminal roots: data=$DefaultDataRoot configuration=$DefaultConfigRoot (no variable written for data: only the AI clients carried $FirstData)")) "[$($Case.Name)] install.log does not say that the terminal keeps its database: $Text"
        Assert-True ((& $ClientBytes) -ceq $BytesBefore) "[$($Case.Name)] the client configuration changed."
    }

    # The same installation, where the user set one variable: that root is chosen, the other one is still carried by the
    # clients alone, and its variable is not written, at this installation and at the next one.
    & $ForgetMemory
    $OneConfig = Join-Path $Root 'one config'
    Set-ItemProperty -LiteralPath $SmokeEnvironmentKey -Name 'MORPHEUS_CONFIG_DIR' -Value $OneConfig -Type String
    foreach ($Case in @(@{ Name = 'one-variable'; Data = 'client registry'; Config = 'user variable' }, @{ Name = 'one-variable-again'; Data = 'previous installation'; Config = 'previous installation' })) {
        $Text = Install-Roots $Case.Name
        Assert-Roots $Case.Name $Text $FirstData $Case.Data $OneConfig $Case.Config
        Assert-Variables $Case.Name $null $OneConfig
        Assert-True ($Text.Contains("terminal roots: data=$DefaultDataRoot configuration=$OneConfig (no variable written for data")) "[$($Case.Name)] install.log does not say that the terminal keeps its database: $Text"
        Assert-True ((& $ClientBytes) -ceq $BytesBefore) "[$($Case.Name)] the client configuration changed."
    }
    [void](Uninstall-Roots 'uninstall-roots')
    Assert-Variables 'uninstall-roots' $null $OneConfig
    Assert-True (-not (Test-Path -LiteralPath $RootsDir)) 'Program directory was not removed by the last uninstall.'
    Assert-RealMachineUntouched -Before $RealMachineBefore -When 'at the end'

    Assert-True ((Test-Path -LiteralPath $RealClaudeDesktopConfig) -eq $RealConfigExistedBefore) "The real Claude Desktop configuration file's existence changed by the end of the smoke run."
    if ($RealConfigExistedBefore) {
        Assert-True ((Get-FileHash -LiteralPath $RealClaudeDesktopConfig -Algorithm SHA256).Hash -eq $RealConfigHashBefore) 'The real Claude Desktop configuration file was modified by the end of the smoke run.'
    }

    Write-Host 'MORPHEUS Windows setup MCP smoke verification: PASS' -ForegroundColor Green
    Write-Host 'wizard-select=PASS foreign-preservation=PASS state-agreement=PASS idempotent=PASS open-server-refusal=PASS upgrade-once-closed=PASS foreign-directory=PASS root-under-program=PASS modified-preserved=PASS clean-removed=PASS state-refusal=PASS uninstall-keeps-state=PASS confined=PASS remembered-roots=PASS named-roots=PASS refused-roots=PASS named-clients-only=PASS outdated-client-named=PASS user-variables=PASS real-machine-untouched=PASS'
}
finally {
    # Best-effort cleanup even on failure: never leave a real (smoke-identified) HKCU key or sandbox files
    # behind longer than necessary.
    foreach ($Directory in @($InstallDir, (Join-Path $Root 'MORPHEUS roots'))) {
        $LeftoverUninstaller = Join-Path $Directory 'unins000.exe'
        if (-not (Test-Path -LiteralPath $LeftoverUninstaller -PathType Leaf)) { continue }
        try {
            Start-Process -FilePath $LeftoverUninstaller -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART') -Wait -NoNewWindow -ErrorAction SilentlyContinue | Out-Null
        }
        catch { }
    }
    foreach ($Name in $SmokeEnvNames) {
        [Environment]::SetEnvironmentVariable($Name, $SavedEnv[$Name])
    }
    Remove-Item -LiteralPath $SmokeSoftwareKey -Recurse -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $Root -Recurse -Force -ErrorAction SilentlyContinue
}
