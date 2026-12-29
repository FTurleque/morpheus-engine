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

# This is the exact code path a real user drives interactively (wizard -> detect -> select ->
# CurStepChanged -> ConfigureNativeMcpClients -> configure-mcp-clients-setup.ps1 -> the manager); the only
# thing this script does differently is provide the selection via /MORPHEUSMCPCLIENTS instead of a mouse
# click, because a silent install never shows wizard pages. MORPHEUS_SMOKE_* env vars are what let a smoke
# build point that same code path at sandboxed files instead of the real Claude Desktop configuration.
function Invoke-SmokeSetup([string] $InstallDirValue, [string] $LogPath, [string] $Clients) {
    $InstallArgs = @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/CURRENTUSER', '/NOICONS',
        '/TASKS=', ('/MORPHEUSMCPCLIENTS=' + $Clients),
        ('/DIR="' + $InstallDirValue + '"'), ('/LOG="' + $LogPath + '"'))
    $Process = Start-Process -FilePath $SmokeSetupExePath -ArgumentList $InstallArgs -Wait -PassThru -NoNewWindow
    return $Process.ExitCode
}

# The smoke build's AppId (MORPHEUS.iss, #ifdef SmokeMode) is deliberately distinct and stable so this test's
# HKCU uninstall key can never be confused with -- or collide with -- the real production installation's.
$SmokeRegistryKey = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{6BF23F0E-6C9B-4B5A-9E51-8B6D1F0C7E42}_is1'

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
    'MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH', 'MORPHEUS_SMOKE_INSTALL_LOG_PATH'
)
$SavedEnv = @{}
foreach ($Name in $SmokeEnvNames) { $SavedEnv[$Name] = [Environment]::GetEnvironmentVariable($Name) }

try {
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

    $env:MORPHEUS_SMOKE_MODE = '1'
    $env:MORPHEUS_SMOKE_DATA_ROOT = $DataRoot
    $env:MORPHEUS_SMOKE_CONFIG_ROOT = $ConfigRoot
    $env:MORPHEUS_SMOKE_STATE_PATH = $StatePath
    $env:MORPHEUS_SMOKE_LOG_PATH = $LogPathRoot
    $env:MORPHEUS_SMOKE_BACKUP_ROOT = $BackupRoot
    $env:MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH = $ClaudeDesktopConfig
    $env:MORPHEUS_SMOKE_INSTALL_LOG_PATH = $FailureLog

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

    Assert-True ((Test-Path -LiteralPath $RealClaudeDesktopConfig) -eq $RealConfigExistedBefore) "The real Claude Desktop configuration file's existence changed by the end of the smoke run."
    if ($RealConfigExistedBefore) {
        Assert-True ((Get-FileHash -LiteralPath $RealClaudeDesktopConfig -Algorithm SHA256).Hash -eq $RealConfigHashBefore) 'The real Claude Desktop configuration file was modified by the end of the smoke run.'
    }

    Write-Host 'MORPHEUS Windows setup MCP smoke verification: PASS' -ForegroundColor Green
    Write-Host 'wizard-select=PASS foreign-preservation=PASS state-agreement=PASS idempotent=PASS open-server-refusal=PASS upgrade-once-closed=PASS foreign-directory=PASS root-under-program=PASS modified-preserved=PASS clean-removed=PASS state-refusal=PASS uninstall-keeps-state=PASS real-machine-untouched=PASS'
}
finally {
    # Best-effort cleanup even on failure: never leave a real (smoke-identified) HKCU key or sandbox files
    # behind longer than necessary.
    $LeftoverUninstaller = Join-Path $InstallDir 'unins000.exe'
    if (Test-Path -LiteralPath $LeftoverUninstaller -PathType Leaf) {
        try {
            Start-Process -FilePath $LeftoverUninstaller -ArgumentList @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART') -Wait -NoNewWindow -ErrorAction SilentlyContinue | Out-Null
        }
        catch { }
    }
    foreach ($Name in $SmokeEnvNames) {
        [Environment]::SetEnvironmentVariable($Name, $SavedEnv[$Name])
    }
    Remove-Item -LiteralPath $Root -Recurse -Force -ErrorAction SilentlyContinue
}
