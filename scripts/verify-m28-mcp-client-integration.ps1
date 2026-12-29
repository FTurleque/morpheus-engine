[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

if ($env:OS -ne 'Windows_NT') {
    throw 'M28 MCP client integration verification must run on Windows.'
}

$RepoRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$Manager = Join-Path $RepoRoot 'integration\configure-mcp-clients.ps1'
if (-not (Test-Path -LiteralPath $Manager -PathType Leaf)) {
    throw "MCP client integration manager not found: $Manager"
}

function Assert-True([bool] $Condition, [string] $Message) {
    if (-not $Condition) { throw $Message }
}

function Read-Json([string] $Path) {
    return [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::UTF8) | ConvertFrom-Json
}

function Write-Utf8Json([string] $Path, [object] $Value) {
    $Parent = Split-Path -Parent $Path
    New-Item -ItemType Directory -Force -Path $Parent | Out-Null
    $Json = $Value | ConvertTo-Json -Depth 32
    [System.IO.File]::WriteAllText($Path, $Json + [Environment]::NewLine, [System.Text.UTF8Encoding]::new($false))
}

function Assert-Utf8WithoutBom([string] $Path, [string] $DisplayName) {
    $Bytes = [System.IO.File]::ReadAllBytes($Path)
    $HasBom = $Bytes.Length -ge 3 -and $Bytes[0] -eq 0xEF -and $Bytes[1] -eq 0xBB -and $Bytes[2] -eq 0xBF
    Assert-True (-not $HasBom) "$DisplayName contains a UTF-8 BOM."
}

. (Join-Path $PSScriptRoot 'lib\New-FakeMcpCli.ps1')

# What a fake client holds, one line per field.
function Set-FakeEntry([string] $Directory, [string] $Name, [string[]] $Lines) {
    [System.IO.File]::WriteAllLines((Join-Path $Directory "$Name.state"), $Lines, [System.Text.UTF8Encoding]::new($false))
}

function Get-FakeEntry([string] $Directory, [string] $Name) {
    $Path = Join-Path $Directory "$Name.state"
    if (-not (Test-Path -LiteralPath $Path)) { return '<no entry>' }
    return [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::UTF8)
}

function Read-IniReport([string] $Path) {
    $Sections = [ordered]@{}
    $Current = $null
    foreach ($Line in [System.IO.File]::ReadAllLines($Path, [System.Text.Encoding]::UTF8)) {
        $Trimmed = $Line.Trim()
        if ($Trimmed -eq '') { continue }
        if ($Trimmed.StartsWith('[') -and $Trimmed.EndsWith(']')) {
            $Current = $Trimmed.Substring(1, $Trimmed.Length - 2)
            $Sections[$Current] = @{}
            continue
        }
        if ($null -eq $Current) { continue }
        $SplitIndex = $Trimmed.IndexOf('=')
        if ($SplitIndex -lt 0) { continue }
        $Sections[$Current][$Trimmed.Substring(0, $SplitIndex)] = $Trimmed.Substring($SplitIndex + 1)
    }
    return $Sections
}

function Assert-ClientState([hashtable] $Report, [string] $Section, [string] $Expected, [string] $ScenarioName) {
    Assert-True ($Report.Contains($Section)) "$ScenarioName - section '$Section' missing from Detect report."
    $Row = $Report[$Section]
    foreach ($Flag in @('Available', 'AlreadyManaged', 'NeedsRepair', 'Conflict')) {
        $ExpectedValue = if ($Flag -eq $Expected) { '1' } else { '0' }
        Assert-True ($Row[$Flag] -eq $ExpectedValue) "$ScenarioName - $Section.$Flag expected $ExpectedValue but was '$($Row[$Flag])'."
    }
    Assert-True (-not [string]::IsNullOrWhiteSpace($Row['Reason'])) "$ScenarioName - $Section.Reason is empty."
}

# The wizard and the manager must never see a different state than each other -- this is the same code path
# Install/Uninstall use, so every Detect call below runs with its own sandboxed PATH to keep scenarios isolated.
function Invoke-Detect(
    [string] $DetectInstallRoot, [string] $DetectDataRoot, [string] $DetectConfigRoot,
    [string] $DetectStatePath, [string] $DetectOut,
    [string] $DetectCopilotJetBrainsConfig, [string] $DetectClaudeDesktopConfig,
    [string] $DetectPath, [int] $DetectTimeoutSeconds = 20
) {
    $SavedPath = $env:Path
    try {
        $env:Path = $DetectPath
        & $Manager -InstallRoot $DetectInstallRoot -Action Detect `
            -DataRoot $DetectDataRoot -ConfigRoot $DetectConfigRoot `
            -StatePath $DetectStatePath `
            -LogPath (Join-Path (Split-Path -Parent $DetectOut) 'detect.log') `
            -BackupRoot (Join-Path (Split-Path -Parent $DetectOut) 'detect-backups') `
            -CopilotJetBrainsConfigPath $DetectCopilotJetBrainsConfig `
            -ClaudeDesktopConfigPath $DetectClaudeDesktopConfig `
            -Out $DetectOut -NativeCommandTimeoutSeconds $DetectTimeoutSeconds
        return Read-IniReport -Path $DetectOut
    }
    finally { $env:Path = $SavedPath }
}

# No scenario may reach a client of the machine: only Windows stays on the PATH, and each scenario adds its own fakes.
$MachinePath = $env:Path
$env:Path = "$env:SystemRoot\System32;$env:SystemRoot"
foreach ($Name in @('copilot', 'claude', 'codex')) {
    if ($null -ne (Get-Command $Name -ErrorAction SilentlyContinue)) {
        $env:Path = $MachinePath
        throw "The client '$Name' of the machine is still reachable."
    }
}

$Root = Join-Path ([System.IO.Path]::GetTempPath()) ("morpheus-m28-mcp-clients-" + [Guid]::NewGuid())
$OldPath = $env:Path
try {
    $InstallRoot = Join-Path $Root 'MORPHEUS install with spaces'
    $FakeBin = Join-Path $Root 'fake-bin'
    $DataRoot = Join-Path $Root 'persistent data'
    $ConfigRoot = Join-Path $Root 'persistent config'
    $StatePath = Join-Path $Root 'state\mcp-client-integrations.json'
    $LogPath = Join-Path $Root 'logs\mcp-clients.log'
    $BackupRoot = Join-Path $Root 'backups'
    $CopilotConfig = Join-Path $Root 'copilot\mcp.json'
    $ClaudeDesktopConfig = Join-Path $Root 'claude-desktop\claude_desktop_config.json'

    New-Item -ItemType Directory -Force -Path $InstallRoot, $FakeBin, $DataRoot, $ConfigRoot | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $InstallRoot 'morpheus.exe') | Out-Null
    New-FakeMcpCli -Directory $FakeBin -Name 'copilot' | Out-Null
    New-FakeMcpCli -Directory $FakeBin -Name 'claude' | Out-Null
    New-FakeMcpCli -Directory $FakeBin -Name 'codex' | Out-Null
    # A Codex that shows the values, as 0.40 did: scenarios 17, 20 and 23 hold what becomes of one that hides them.
    Set-Content -LiteralPath (Join-Path $FakeBin 'codex.values') -Value '' -Encoding ascii
    $env:Path = "$FakeBin;$OldPath"

    Write-Utf8Json -Path $CopilotConfig -Value ([pscustomobject][ordered]@{
        servers = [pscustomobject][ordered]@{
            memory = [pscustomobject][ordered]@{ command = 'npx'; args = @('memory-server') }
        }
        keepMe = 'copilot-value'
    })
    Write-Utf8Json -Path $ClaudeDesktopConfig -Value ([pscustomobject][ordered]@{
        mcpServers = [pscustomobject][ordered]@{
            filesystem = [pscustomobject][ordered]@{ command = 'npx'; args = @('filesystem-server') }
        }
        keepMe = 'claude-value'
    })

    & $Manager `
        -InstallRoot $InstallRoot `
        -CopilotJetBrains -CopilotCli -ClaudeCode -ClaudeDesktop -Codex `
        -Strict `
        -DataRoot $DataRoot `
        -ConfigRoot $ConfigRoot `
        -StatePath $StatePath `
        -LogPath $LogPath `
        -BackupRoot $BackupRoot `
        -CopilotJetBrainsConfigPath $CopilotConfig `
        -ClaudeDesktopConfigPath $ClaudeDesktopConfig

    $ExpectedExe = Join-Path $InstallRoot 'morpheus.exe'
    $Copilot = Read-Json -Path $CopilotConfig
    $ClaudeDesktop = Read-Json -Path $ClaudeDesktopConfig
    $State = Read-Json -Path $StatePath

    Assert-True ($Copilot.keepMe -eq 'copilot-value') 'Copilot unrelated root property was not preserved.'
    Assert-True ($null -ne $Copilot.servers.memory) 'Copilot existing MCP server was not preserved.'
    Assert-True ($Copilot.servers.morpheus.command -eq $ExpectedExe) 'Copilot MORPHEUS command is incorrect.'
    Assert-True (@($Copilot.servers.morpheus.args).Count -eq 2) 'Copilot MORPHEUS args count is incorrect.'
    Assert-True ($Copilot.servers.morpheus.args[0] -eq 'mcp') 'Copilot MORPHEUS first arg is incorrect.'
    Assert-True ($Copilot.servers.morpheus.args[1] -eq '--stdio') 'Copilot MORPHEUS second arg is incorrect.'
    Assert-True ($Copilot.servers.morpheus.env.MORPHEUS_DATA_DIR -eq $DataRoot) 'Copilot data root is incorrect.'
    Assert-True ($Copilot.servers.morpheus.env.MORPHEUS_CONFIG_DIR -eq $ConfigRoot) 'Copilot config root is incorrect.'

    Assert-True ($ClaudeDesktop.keepMe -eq 'claude-value') 'Claude Desktop unrelated property was not preserved.'
    Assert-True ($null -ne $ClaudeDesktop.mcpServers.filesystem) 'Claude Desktop existing MCP server was not preserved.'
    Assert-True ($ClaudeDesktop.mcpServers.morpheus.command -eq $ExpectedExe) 'Claude Desktop MORPHEUS command is incorrect.'
    Assert-True (@($State.clients).Count -eq 5) 'Expected five managed MCP client integrations.'

    foreach ($Path in @($CopilotConfig, $ClaudeDesktopConfig, $StatePath)) {
        Assert-Utf8WithoutBom -Path $Path -DisplayName $Path
    }

    foreach ($ClientName in @('copilot', 'claude', 'codex')) {
        $CliState = Get-Content -Raw -LiteralPath (Join-Path $FakeBin "$ClientName.state")
        Assert-True ($CliState.Contains($ExpectedExe)) "$ClientName did not receive MORPHEUS executable."
        Assert-True ($CliState.Contains($DataRoot)) "$ClientName did not receive MORPHEUS_DATA_DIR."
        Assert-True ($CliState.Contains($ConfigRoot)) "$ClientName did not receive MORPHEUS_CONFIG_DIR."
        Assert-True ($CliState.Contains('--stdio')) "$ClientName did not receive --stdio."
    }
    $ClaudeCalls = Get-Content -Raw -LiteralPath (Join-Path $FakeBin 'claude.calls')
    Assert-True ($ClaudeCalls -match '(?m)^mcp add morpheus --scope user .*-- ') 'Claude Code server name must precede the scope and env options.'
    Assert-True ((Get-ChildItem -LiteralPath $BackupRoot -File -Recurse).Count -ge 2) 'Expected JSON configuration backups.'

    # Idempotent reinstall: configuration bytes and backup count stay stable.
    $CopilotBefore = [System.IO.File]::ReadAllText($CopilotConfig, [System.Text.Encoding]::UTF8)
    $ClaudeBefore = [System.IO.File]::ReadAllText($ClaudeDesktopConfig, [System.Text.Encoding]::UTF8)
    $BackupCountBefore = (Get-ChildItem -LiteralPath $BackupRoot -File -Recurse).Count
    & $Manager `
        -InstallRoot $InstallRoot `
        -CopilotJetBrains -CopilotCli -ClaudeCode -ClaudeDesktop -Codex `
        -Strict `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath $StatePath -LogPath $LogPath -BackupRoot $BackupRoot `
        -CopilotJetBrainsConfigPath $CopilotConfig -ClaudeDesktopConfigPath $ClaudeDesktopConfig
    Assert-True ([System.IO.File]::ReadAllText($CopilotConfig, [System.Text.Encoding]::UTF8) -eq $CopilotBefore) 'Idempotent Copilot reinstall rewrote JSON.'
    Assert-True ([System.IO.File]::ReadAllText($ClaudeDesktopConfig, [System.Text.Encoding]::UTF8) -eq $ClaudeBefore) 'Idempotent Claude reinstall rewrote JSON.'
    Assert-True ((Get-ChildItem -LiteralPath $BackupRoot -File -Recurse).Count -eq $BackupCountBefore) 'Idempotent reinstall created unnecessary backups.'

    # Preflight (-Action Detect) against a fully-managed installation must report AlreadyManaged for every
    # client -- and must work correctly even though every path here contains spaces (mission scenario: a
    # properly-managed client, exercised inside an install path containing spaces).
    $DetectOut = Join-Path $Root 'detect out\report.ini'
    & $Manager -InstallRoot $InstallRoot -Action Detect `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath $StatePath -LogPath $LogPath -BackupRoot $BackupRoot `
        -CopilotJetBrainsConfigPath $CopilotConfig -ClaudeDesktopConfigPath $ClaudeDesktopConfig `
        -Out $DetectOut
    $ManagedReport = Read-IniReport -Path $DetectOut
    foreach ($Section in @('copilot-jetbrains', 'claude-desktop', 'copilot-cli', 'claude-code', 'codex')) {
        Assert-ClientState $ManagedReport $Section 'AlreadyManaged' 'FullyManaged'
    }

    # A foreign entry named morpheus must never be overwritten.
    $ForeignConfig = Join-Path $Root 'foreign\mcp.json'
    Write-Utf8Json -Path $ForeignConfig -Value ([pscustomobject][ordered]@{
        servers = [pscustomobject][ordered]@{
            morpheus = [pscustomobject][ordered]@{ command = 'foreign.exe'; args = @('serve') }
        }
    })
    $ForeignBefore = [System.IO.File]::ReadAllText($ForeignConfig, [System.Text.Encoding]::UTF8)
    $ForeignState = Join-Path $Root 'foreign-state.json'
    & $Manager -InstallRoot $InstallRoot -CopilotJetBrains `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath $ForeignState -LogPath (Join-Path $Root 'foreign.log') -BackupRoot (Join-Path $Root 'foreign-backups') `
        -CopilotJetBrainsConfigPath $ForeignConfig
    Assert-True ([System.IO.File]::ReadAllText($ForeignConfig, [System.Text.Encoding]::UTF8) -eq $ForeignBefore) 'Foreign MORPHEUS entry was overwritten.'
    Assert-True (-not (Test-Path -LiteralPath $ForeignState)) 'Foreign entry was incorrectly claimed as managed.'

    # A managed entry edited by the user must be preserved during uninstall.
    $ClaudeDesktop = Read-Json -Path $ClaudeDesktopConfig
    $ClaudeDesktop.mcpServers.morpheus.command = 'user-custom-morpheus.exe'
    Write-Utf8Json -Path $ClaudeDesktopConfig -Value $ClaudeDesktop

    & $Manager -InstallRoot $InstallRoot -Action Uninstall `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath $StatePath -LogPath $LogPath -BackupRoot $BackupRoot `
        -CopilotJetBrainsConfigPath $CopilotConfig -ClaudeDesktopConfigPath $ClaudeDesktopConfig

    $CopilotAfterUninstall = Read-Json -Path $CopilotConfig
    $ClaudeAfterUninstall = Read-Json -Path $ClaudeDesktopConfig
    $StateAfterUninstall = Read-Json -Path $StatePath
    Assert-True ($null -eq $CopilotAfterUninstall.servers.PSObject.Properties['morpheus']) 'Managed Copilot entry was not removed.'
    Assert-True ($ClaudeAfterUninstall.mcpServers.morpheus.command -eq 'user-custom-morpheus.exe') 'User-modified Claude entry was not preserved.'
    Assert-True (@($StateAfterUninstall.clients).Count -eq 1) 'Only the preserved modified entry should remain in state.'
    Assert-True (@($StateAfterUninstall.clients)[0].id -eq 'claude-desktop') 'Unexpected remaining managed entry.'
    foreach ($ClientName in @('copilot', 'claude', 'codex')) {
        Assert-True (-not (Test-Path -LiteralPath (Join-Path $FakeBin "$ClientName.state"))) "$ClientName CLI entry was not removed."
    }

    # Restore the exact managed shape and complete the state-driven uninstall.
    $ClaudeAfterUninstall.mcpServers.morpheus.command = $ExpectedExe
    Write-Utf8Json -Path $ClaudeDesktopConfig -Value $ClaudeAfterUninstall
    & $Manager -InstallRoot $InstallRoot -Action Uninstall `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath $StatePath -LogPath $LogPath -BackupRoot $BackupRoot `
        -CopilotJetBrainsConfigPath $CopilotConfig -ClaudeDesktopConfigPath $ClaudeDesktopConfig
    $ClaudeFinal = Read-Json -Path $ClaudeDesktopConfig
    Assert-True ($null -eq $ClaudeFinal.mcpServers.PSObject.Properties['morpheus']) 'Restored managed Claude entry was not removed.'
    Assert-True ($null -ne $ClaudeFinal.mcpServers.filesystem) 'Claude unrelated server was removed.'
    Assert-True (-not (Test-Path -LiteralPath $StatePath)) 'Managed state was not removed after clean uninstall.'

    # Invalid JSON is a hard failure in strict mode and remains byte-identical.
    $InvalidConfig = Join-Path $Root 'invalid\mcp.json'
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $InvalidConfig) | Out-Null
    [System.IO.File]::WriteAllText($InvalidConfig, '{ invalid json', [System.Text.UTF8Encoding]::new($false))
    $InvalidBefore = [System.IO.File]::ReadAllText($InvalidConfig, [System.Text.Encoding]::UTF8)
    $Failed = $false
    try {
        & $Manager -InstallRoot $InstallRoot -CopilotJetBrains -Strict `
            -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
            -StatePath (Join-Path $Root 'invalid-state.json') -LogPath (Join-Path $Root 'invalid.log') `
            -BackupRoot (Join-Path $Root 'invalid-backups') -CopilotJetBrainsConfigPath $InvalidConfig
    }
    catch { $Failed = $true }
    Assert-True $Failed 'Invalid JSON did not fail in strict mode.'
    Assert-True ([System.IO.File]::ReadAllText($InvalidConfig, [System.Text.Encoding]::UTF8) -eq $InvalidBefore) 'Invalid JSON file was modified.'

    # A managed CLI entry edited by hand outside MORPHEUS must survive uninstall too, mirroring the JSON case
    # above but through the CLI (kind='cli') code path.
    & $Manager -InstallRoot $InstallRoot -ClaudeCode `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath (Join-Path $Root 'cli-modify-state.json') -LogPath (Join-Path $Root 'cli-modify.log') `
        -BackupRoot (Join-Path $Root 'cli-modify-backups')
    $ClaudeStatePath2 = Join-Path $FakeBin 'claude.state'
    Set-FakeEntry $FakeBin 'claude' @('scope=user', 'command=user-custom-morpheus.exe', 'arg=mcp', 'arg=--stdio')
    & $Manager -InstallRoot $InstallRoot -Action Uninstall `
        -DataRoot $DataRoot -ConfigRoot $ConfigRoot `
        -StatePath (Join-Path $Root 'cli-modify-state.json') -LogPath (Join-Path $Root 'cli-modify.log') `
        -BackupRoot (Join-Path $Root 'cli-modify-backups')
    $CliModifyState = Read-Json -Path (Join-Path $Root 'cli-modify-state.json')
    Assert-True (@($CliModifyState.clients).Count -eq 1) 'Manually modified Claude Code CLI entry was not preserved.'
    Assert-True (Test-Path -LiteralPath $ClaudeStatePath2) 'Manually modified Claude Code CLI state file was removed.'
    Remove-Item -LiteralPath $ClaudeStatePath2 -Force -ErrorAction SilentlyContinue

    $Log = Get-Content -Raw -LiteralPath $LogPath
    Assert-True ($Log.Contains('INSTALL client=copilot-jetbrains')) 'Install audit line is missing.'
    Assert-True ($Log.Contains('PRESERVE client=claude-desktop')) 'Preservation audit line is missing.'
    Assert-True ($Log.Contains('END action=Uninstall remaining=0')) 'Final uninstall audit line is missing.'

    Write-Host 'M28 MCP client integration verification: PASS' -ForegroundColor Green
    Write-Host 'clients=5 JSON-merge=PASS CLI-registration=PASS idempotency=PASS foreign-preservation=PASS uninstall=PASS invalid-json=PASS'
}
finally {
    $env:Path = $OldPath
    Remove-Item -LiteralPath $Root -Recurse -Force -ErrorAction SilentlyContinue
}

# ---------------------------------------------------------------------------------------------------------
# Preflight (-Action Detect) scenarios. Detect shares its detection functions with Install/Uninstall by
# construction (same script, same functions), so these scenarios pin the five-state classification
# (NotDetected / Available / AlreadyManaged / NeedsRepair / Conflict) the installer wizard reads via the
# INI report, each in its own sandboxed environment.
# ---------------------------------------------------------------------------------------------------------
$Root2 = Join-Path ([System.IO.Path]::GetTempPath()) ("morpheus-m28-mcp-preflight-" + [Guid]::NewGuid())
$BasePath = $env:Path
try {
    # Scenario: no client installed at all.
    $S1Root = Join-Path $Root2 'scenario-01'
    New-Item -ItemType Directory -Force -Path $S1Root | Out-Null
    $S1Install = Join-Path $S1Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S1Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S1Install 'morpheus.exe') | Out-Null
    $S1EmptyBin = Join-Path $S1Root 'empty-bin'
    New-Item -ItemType Directory -Force -Path $S1EmptyBin | Out-Null
    $S1Report = Invoke-Detect -DetectInstallRoot $S1Install `
        -DetectDataRoot (Join-Path $S1Root 'data') -DetectConfigRoot (Join-Path $S1Root 'config') `
        -DetectStatePath (Join-Path $S1Root 'state.json') -DetectOut (Join-Path $S1Root 'report.ini') `
        -DetectCopilotJetBrainsConfig (Join-Path $S1Root 'no-jetbrains\mcp.json') `
        -DetectClaudeDesktopConfig (Join-Path $S1Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath $S1EmptyBin
    foreach ($Section in @('copilot-jetbrains', 'claude-desktop', 'copilot-cli', 'claude-code', 'codex')) {
        Assert-ClientState $S1Report $Section 'NotDetected' 'Scenario1-NoClients'
    }

    # Scenarios: Claude Desktop / Claude Code / Copilot CLI / Codex all detected but unconfigured, and a JSON
    # client (JetBrains) whose file already lists several foreign (non-MORPHEUS) MCP servers -- Detect must
    # report "Available" for it without ever touching the file.
    $S2Root = Join-Path $Root2 'scenario-02-03-04-06-11'
    New-Item -ItemType Directory -Force -Path $S2Root | Out-Null
    $S2Install = Join-Path $S2Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S2Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S2Install 'morpheus.exe') | Out-Null
    $S2Bin = Join-Path $S2Root 'bin'
    New-Item -ItemType Directory -Force -Path $S2Bin | Out-Null
    New-FakeMcpCli -Directory $S2Bin -Name 'copilot' | Out-Null
    New-FakeMcpCli -Directory $S2Bin -Name 'claude' | Out-Null
    New-FakeMcpCli -Directory $S2Bin -Name 'codex' | Out-Null
    $S2JetBrainsConfig = Join-Path $S2Root 'jetbrains\mcp.json'
    Write-Utf8Json -Path $S2JetBrainsConfig -Value ([pscustomobject][ordered]@{
        servers = [pscustomobject][ordered]@{
            memory = [pscustomobject][ordered]@{ command = 'npx'; args = @('memory-server') }
            other1 = [pscustomobject][ordered]@{ command = 'npx'; args = @('other1-server') }
            other2 = [pscustomobject][ordered]@{ command = 'npx'; args = @('other2-server') }
        }
    })
    $S2ClaudeDesktopConfig = Join-Path $S2Root 'claude-desktop\claude_desktop_config.json'
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $S2ClaudeDesktopConfig) | Out-Null
    $S2Before = [System.IO.File]::ReadAllText($S2JetBrainsConfig, [System.Text.Encoding]::UTF8)
    $S2Report = Invoke-Detect -DetectInstallRoot $S2Install `
        -DetectDataRoot (Join-Path $S2Root 'data') -DetectConfigRoot (Join-Path $S2Root 'config') `
        -DetectStatePath (Join-Path $S2Root 'state.json') -DetectOut (Join-Path $S2Root 'report.ini') `
        -DetectCopilotJetBrainsConfig $S2JetBrainsConfig -DetectClaudeDesktopConfig $S2ClaudeDesktopConfig `
        -DetectPath "$S2Bin;$BasePath"
    foreach ($Section in @('copilot-jetbrains', 'claude-desktop', 'copilot-cli', 'claude-code', 'codex')) {
        Assert-ClientState $S2Report $Section 'Available' 'Scenario2-3-4-6-11-Unconfigured'
    }
    Assert-True ([System.IO.File]::ReadAllText($S2JetBrainsConfig, [System.Text.Encoding]::UTF8) -eq $S2Before) 'Detect must never modify a client configuration file.'

    # Scenario: a fake VS Code Copilot Chat shim sits earlier on PATH than the real Copilot CLI. MORPHEUS must
    # reject it by its path shape (Test-VsCodeShimPath) and keep looking rather than stopping at the first
    # PATH match.
    $S5Root = Join-Path $Root2 'scenario-05'
    New-Item -ItemType Directory -Force -Path $S5Root | Out-Null
    $S5Install = Join-Path $S5Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S5Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S5Install 'morpheus.exe') | Out-Null
    $S5DataRoot = Join-Path $S5Root 'data'
    $S5ConfigRoot = Join-Path $S5Root 'config'
    $S5RealBin = Join-Path $S5Root 'real-bin'
    New-Item -ItemType Directory -Force -Path $S5RealBin | Out-Null
    New-FakeMcpCli -Directory $S5RealBin -Name 'copilot' | Out-Null
    $S5ShimBin = Join-Path $S5Root 'Microsoft VS Code\bin'
    New-Item -ItemType Directory -Force -Path $S5ShimBin | Out-Null
    New-FakeMcpCli -Directory $S5ShimBin -Name 'copilot' | Out-Null
    $S5Exe = Join-Path $S5Install 'morpheus.exe'
    $S5StatePath = Join-Path $S5Root 'state.json'
    Write-Utf8Json -Path $S5StatePath -Value ([pscustomobject][ordered]@{
        formatVersion = 1
        updatedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
        installRoot = $S5Install
        dataRoot = $S5DataRoot
        configRoot = $S5ConfigRoot
        clients = @([pscustomobject][ordered]@{
            id = 'copilot-cli'; displayName = 'GitHub Copilot CLI'; kind = 'cli'; ownership = 'managed'
            toolName = 'copilot'; toolPath = (Join-Path $S5RealBin 'copilot.exe')
            command = $S5Exe; dataRoot = $S5DataRoot; configRoot = $S5ConfigRoot
            getArguments = @('mcp', 'get', 'morpheus', '--json'); removeArguments = @('mcp', 'remove', 'morpheus')
            configuredAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
        })
    })
    Set-FakeEntry $S5RealBin 'copilot' @("env=MORPHEUS_DATA_DIR=$S5DataRoot", "env=MORPHEUS_CONFIG_DIR=$S5ConfigRoot", "command=$S5Exe", 'arg=mcp', 'arg=--stdio')
    # If the shim were wrongly selected instead of the real CLI, 'mcp get' against it would find no state file
    # and report "Available" rather than "AlreadyManaged" -- so this assertion only passes when the shim was
    # correctly skipped.
    $S5Report = Invoke-Detect -DetectInstallRoot $S5Install `
        -DetectDataRoot $S5DataRoot -DetectConfigRoot $S5ConfigRoot `
        -DetectStatePath $S5StatePath -DetectOut (Join-Path $S5Root 'report.ini') `
        -DetectCopilotJetBrainsConfig (Join-Path $S5Root 'no-jetbrains\mcp.json') `
        -DetectClaudeDesktopConfig (Join-Path $S5Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath "$S5ShimBin;$S5RealBin;$BasePath"
    Assert-ClientState $S5Report 'copilot-cli' 'AlreadyManaged' 'Scenario5-ShimRejection'

    # Scenario: a managed client whose install/data/config roots have moved since it was configured -- the
    # tracked entry is exactly what MORPHEUS wrote, it is simply stale ("needs repair", not a conflict) --
    # and re-selecting it must actually repair it, not just report the stale state.
    $S8Root = Join-Path $Root2 'scenario-08-14'
    New-Item -ItemType Directory -Force -Path $S8Root | Out-Null
    $S8OldInstall = Join-Path $S8Root 'MORPHEUS-old'
    $S8NewInstall = Join-Path $S8Root 'MORPHEUS-new'
    New-Item -ItemType Directory -Force -Path $S8OldInstall, $S8NewInstall | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S8OldInstall 'morpheus.exe') | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S8NewInstall 'morpheus.exe') | Out-Null
    $S8OldData = Join-Path $S8Root 'data-old'
    $S8OldConfig = Join-Path $S8Root 'config-old'
    $S8NewData = Join-Path $S8Root 'data-new'
    $S8NewConfig = Join-Path $S8Root 'config-new'
    $S8StatePath = Join-Path $S8Root 'state.json'
    $S8JetBrainsConfig = Join-Path $S8Root 'jetbrains\mcp.json'
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $S8JetBrainsConfig) | Out-Null

    & $Manager -InstallRoot $S8OldInstall -CopilotJetBrains -Strict `
        -DataRoot $S8OldData -ConfigRoot $S8OldConfig `
        -StatePath $S8StatePath -LogPath (Join-Path $S8Root 'install.log') -BackupRoot (Join-Path $S8Root 'backups') `
        -CopilotJetBrainsConfigPath $S8JetBrainsConfig

    $S8Report = Invoke-Detect -DetectInstallRoot $S8NewInstall `
        -DetectDataRoot $S8NewData -DetectConfigRoot $S8NewConfig `
        -DetectStatePath $S8StatePath -DetectOut (Join-Path $S8Root 'report.ini') `
        -DetectCopilotJetBrainsConfig $S8JetBrainsConfig `
        -DetectClaudeDesktopConfig (Join-Path $S8Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath $BasePath
    Assert-ClientState $S8Report 'copilot-jetbrains' 'NeedsRepair' 'Scenario8-StaleRepair'

    & $Manager -InstallRoot $S8NewInstall -CopilotJetBrains -Strict `
        -DataRoot $S8NewData -ConfigRoot $S8NewConfig `
        -StatePath $S8StatePath -LogPath (Join-Path $S8Root 'install.log') -BackupRoot (Join-Path $S8Root 'backups') `
        -CopilotJetBrainsConfigPath $S8JetBrainsConfig
    $S8Repaired = Read-Json -Path $S8JetBrainsConfig
    Assert-True ($S8Repaired.servers.morpheus.command -eq (Join-Path $S8NewInstall 'morpheus.exe')) 'Repair reinstall did not update the MORPHEUS command path.'
    Assert-True ($S8Repaired.servers.morpheus.env.MORPHEUS_DATA_DIR -eq $S8NewData) 'Repair reinstall did not update MORPHEUS_DATA_DIR.'

    $S8ReportAfterRepair = Invoke-Detect -DetectInstallRoot $S8NewInstall `
        -DetectDataRoot $S8NewData -DetectConfigRoot $S8NewConfig `
        -DetectStatePath $S8StatePath -DetectOut (Join-Path $S8Root 'report-after.ini') `
        -DetectCopilotJetBrainsConfig $S8JetBrainsConfig `
        -DetectClaudeDesktopConfig (Join-Path $S8Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath $BasePath
    Assert-ClientState $S8ReportAfterRepair 'copilot-jetbrains' 'AlreadyManaged' 'Scenario14-RepairApplied'

    # Scenario: a foreign entry literally named 'morpheus' that MORPHEUS never created, for both a JSON client
    # and a CLI client, with no managed state at all -- must classify as Conflict, never overwritten.
    $S9Root = Join-Path $Root2 'scenario-09'
    New-Item -ItemType Directory -Force -Path $S9Root | Out-Null
    $S9Install = Join-Path $S9Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S9Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S9Install 'morpheus.exe') | Out-Null
    $S9Bin = Join-Path $S9Root 'bin'
    New-Item -ItemType Directory -Force -Path $S9Bin | Out-Null
    New-FakeMcpCli -Directory $S9Bin -Name 'copilot' | Out-Null
    Set-FakeEntry $S9Bin 'copilot' @('command=foreign-tool.exe', 'arg=serve')
    $S9JetBrainsConfig = Join-Path $S9Root 'jetbrains\mcp.json'
    Write-Utf8Json -Path $S9JetBrainsConfig -Value ([pscustomobject][ordered]@{
        servers = [pscustomobject][ordered]@{
            morpheus = [pscustomobject][ordered]@{ command = 'foreign.exe'; args = @('serve') }
        }
    })
    $S9Report = Invoke-Detect -DetectInstallRoot $S9Install `
        -DetectDataRoot (Join-Path $S9Root 'data') -DetectConfigRoot (Join-Path $S9Root 'config') `
        -DetectStatePath (Join-Path $S9Root 'state.json') -DetectOut (Join-Path $S9Root 'report.ini') `
        -DetectCopilotJetBrainsConfig $S9JetBrainsConfig `
        -DetectClaudeDesktopConfig (Join-Path $S9Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath "$S9Bin;$BasePath"
    Assert-ClientState $S9Report 'copilot-jetbrains' 'Conflict' 'Scenario9-ForeignJson'
    Assert-ClientState $S9Report 'copilot-cli' 'Conflict' 'Scenario9-ForeignCli'

    # Scenario: an invalid (unparseable) JSON configuration file must classify as Conflict with an explanatory
    # reason, never crash Detect, and never be modified.
    $S10Root = Join-Path $Root2 'scenario-10'
    New-Item -ItemType Directory -Force -Path $S10Root | Out-Null
    $S10Install = Join-Path $S10Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S10Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S10Install 'morpheus.exe') | Out-Null
    $S10JetBrainsConfig = Join-Path $S10Root 'jetbrains\mcp.json'
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $S10JetBrainsConfig) | Out-Null
    [System.IO.File]::WriteAllText($S10JetBrainsConfig, '{ invalid json', [System.Text.UTF8Encoding]::new($false))
    $S10Before = [System.IO.File]::ReadAllText($S10JetBrainsConfig, [System.Text.Encoding]::UTF8)
    $S10Report = Invoke-Detect -DetectInstallRoot $S10Install `
        -DetectDataRoot (Join-Path $S10Root 'data') -DetectConfigRoot (Join-Path $S10Root 'config') `
        -DetectStatePath (Join-Path $S10Root 'state.json') -DetectOut (Join-Path $S10Root 'report.ini') `
        -DetectCopilotJetBrainsConfig $S10JetBrainsConfig `
        -DetectClaudeDesktopConfig (Join-Path $S10Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath $BasePath
    Assert-ClientState $S10Report 'copilot-jetbrains' 'Conflict' 'Scenario10-InvalidJson'
    Assert-True ($S10Report['copilot-jetbrains']['Reason'] -match 'invalid JSON') 'Invalid JSON reason text is missing.'
    Assert-True ([System.IO.File]::ReadAllText($S10JetBrainsConfig, [System.Text.Encoding]::UTF8) -eq $S10Before) 'Detect must never modify an invalid configuration file.'

    # Scenario: a CLI whose capability probe answers quickly but whose 'mcp get' call hangs -- Detect must
    # bound the wait (never hang indefinitely) and must not crash; a timed-out probe is treated the same as
    # "no entry yet" (Available), not a false AlreadyManaged/Conflict.
    $S12Root = Join-Path $Root2 'scenario-12'
    New-Item -ItemType Directory -Force -Path $S12Root | Out-Null
    $S12Install = Join-Path $S12Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S12Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S12Install 'morpheus.exe') | Out-Null
    $S12Bin = Join-Path $S12Root 'bin'
    New-Item -ItemType Directory -Force -Path $S12Bin | Out-Null
    $S12ClaudePath = Join-Path $S12Bin 'claude.cmd'
    @'
@echo off
if /I "%~1"=="--version" (
  echo claude version 0.0.0-test
  exit /b 0
)
if /I "%~1"=="mcp" if /I "%~2"=="get" (
  ping -n 6 127.0.0.1 >nul
  exit /b 0
)
exit /b 2
'@ | Set-Content -LiteralPath $S12ClaudePath -Encoding ascii
    $S12Stopwatch = [System.Diagnostics.Stopwatch]::StartNew()
    $S12Report = Invoke-Detect -DetectInstallRoot $S12Install `
        -DetectDataRoot (Join-Path $S12Root 'data') -DetectConfigRoot (Join-Path $S12Root 'config') `
        -DetectStatePath (Join-Path $S12Root 'state.json') -DetectOut (Join-Path $S12Root 'report.ini') `
        -DetectCopilotJetBrainsConfig (Join-Path $S12Root 'no-jetbrains\mcp.json') `
        -DetectClaudeDesktopConfig (Join-Path $S12Root 'no-claude-desktop\claude_desktop_config.json') `
        -DetectPath "$S12Bin;$BasePath" -DetectTimeoutSeconds 2
    $S12Stopwatch.Stop()
    Assert-ClientState $S12Report 'claude-code' 'Available' 'Scenario12-CliProbeTimeout'
    Assert-True ($S12Stopwatch.Elapsed.TotalSeconds -lt 30) 'CLI probe timeout did not bound total Detect duration; the child process tree may not have been killed.'

    # Scenario 13: a Packages\Claude_* directory left behind by an uninstalled MSIX package must not divert the Claude
    # Desktop configuration away from the classic profile; only a registered package family selects the MSIX profile.
    $ManagerAst = [System.Management.Automation.Language.Parser]::ParseFile($Manager, [ref] $null, [ref] $null)
    $ResolverAst = $ManagerAst.Find({
        param($Node)
        $Node -is [System.Management.Automation.Language.FunctionDefinitionAst] -and
            $Node.Name -eq 'Resolve-ClaudeDesktopConfigPath'
    }, $true)
    Assert-True ($null -ne $ResolverAst) 'Resolve-ClaudeDesktopConfigPath not found in the integration manager.'
    . ([scriptblock]::Create($ResolverAst.Extent.Text))
    $S13Root = Join-Path $Root2 'scenario13-claude-desktop-profile'
    $S13Local = Join-Path $S13Root 'Local'
    $S13Roaming = Join-Path $S13Root 'Roaming'
    $S13Families = Join-Path $S13Root 'Families'
    $S13Classic = Join-Path $S13Roaming 'Claude\claude_desktop_config.json'
    $S13Family = 'Claude_pzs8sxrjxfjjc'
    $S13MsixProfile = Join-Path $S13Local "Packages\$S13Family\LocalCache\Roaming\Claude"
    New-Item -ItemType Directory -Force -Path $S13Families | Out-Null

    function Assert-S13Profile([string] $Expected, [string] $Case) {
        $Actual = Resolve-ClaudeDesktopConfigPath -LocalAppDataRoot $S13Local -RoamingAppDataRoot $S13Roaming `
            -PackageFamiliesRoot $S13Families
        Assert-True ($Actual -eq $Expected) "Scenario13 - $Case, got '$Actual'."
    }

    Assert-S13Profile $S13Classic 'without any package directory the classic profile must be chosen'

    New-Item -ItemType Directory -Force -Path $S13MsixProfile | Out-Null
    Assert-S13Profile $S13Classic 'a leftover MSIX directory of an unregistered package must not be chosen'

    New-Item -ItemType Directory -Force -Path (Join-Path $S13Families $S13Family) | Out-Null
    Assert-S13Profile $S13Classic 'a package family without an installed package must not be chosen'

    $S13Package = Join-Path $S13Families "$S13Family\Claude_1.0.0.0_x64__pzs8sxrjxfjjc"
    New-Item -ItemType Directory -Force -Path $S13Package | Out-Null
    Assert-S13Profile (Join-Path $S13MsixProfile 'claude_desktop_config.json') 'a registered MSIX package must select its profile'

    # Scenario 15: a repair says what changed. The wizard ticks a repair of the command alone; a repair that changes a
    # root moves the client to another database, so the report names it and the roots the client has today.
    $S15Root = Join-Path $Root2 'scenario-15'
    $S15OldInstall = Join-Path $S15Root 'MORPHEUS-old'
    $S15NewInstall = Join-Path $S15Root 'MORPHEUS-new'
    $S15Bin = Join-Path $S15Root 'bin'
    New-Item -ItemType Directory -Force -Path $S15OldInstall, $S15NewInstall, $S15Bin | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S15OldInstall 'morpheus.exe'), (Join-Path $S15NewInstall 'morpheus.exe') | Out-Null
    foreach ($Name in @('claude', 'copilot', 'codex')) { New-FakeMcpCli -Directory $S15Bin -Name $Name | Out-Null }
    # An accent: the wizard shows these paths, and reads them through the INI functions of Windows.
    $S15Data = Join-Path $S15Root ('donn' + [char]0xE9 + 'es')
    $S15Config = Join-Path $S15Root 'config'
    $S15OtherData = Join-Path $S15Root 'other data'
    $S15OtherConfig = Join-Path $S15Root 'other config'
    $S15StatePath = Join-Path $S15Root 'state.json'
    $S15JetBrainsConfig = Join-Path $S15Root 'jetbrains\mcp.json'
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $S15JetBrainsConfig) | Out-Null
    $env:Path = $S15Bin
    & $Manager -InstallRoot $S15OldInstall -CopilotJetBrains -ClaudeCode -CopilotCli -Codex -Strict `
        -DataRoot $S15Data -ConfigRoot $S15Config `
        -StatePath $S15StatePath -LogPath (Join-Path $S15Root 'install.log') -BackupRoot (Join-Path $S15Root 'backups') `
        -CopilotJetBrainsConfigPath $S15JetBrainsConfig
    $env:Path = $BasePath

    $S15Cases = @(
        @{ Name = 'command-only'; Install = $S15NewInstall; Data = $S15Data; Config = $S15Config; Cause = 'command' }
        @{ Name = 'data-only'; Install = $S15OldInstall; Data = $S15OtherData; Config = $S15Config; Cause = 'roots' }
        @{ Name = 'config-only'; Install = $S15OldInstall; Data = $S15Data; Config = $S15OtherConfig; Cause = 'roots' }
        @{ Name = 'command-and-roots'; Install = $S15NewInstall; Data = $S15OtherData; Config = $S15OtherConfig; Cause = 'command,roots' }
        @{ Name = 'nothing'; Install = $S15OldInstall; Data = $S15Data; Config = $S15Config; Cause = '' }
    )
    foreach ($Case in $S15Cases) {
        $S15ReportPath = Join-Path $S15Root "report-$($Case.Name).ini"
        $S15Report = Invoke-Detect -DetectInstallRoot $Case.Install `
            -DetectDataRoot $Case.Data -DetectConfigRoot $Case.Config `
            -DetectStatePath $S15StatePath -DetectOut $S15ReportPath `
            -DetectCopilotJetBrainsConfig $S15JetBrainsConfig `
            -DetectClaudeDesktopConfig (Join-Path $S15Root 'no-claude-desktop\claude_desktop_config.json') `
            -DetectPath $S15Bin
        foreach ($Section in @('copilot-jetbrains', 'claude-code', 'copilot-cli', 'codex')) {
            # Codex does not show the values: an entry that matches the registry is left, and not said to be configured.
            $Expected = if ($Case.Cause -ne '') { 'NeedsRepair' } elseif ($Section -eq 'codex') { 'Conflict' } else { 'AlreadyManaged' }
            Assert-ClientState $S15Report $Section $Expected "Scenario15-$($Case.Name)"
            $Row = $S15Report[$Section]
            Assert-True ($Row['RepairCause'] -ceq $Case.Cause) "Scenario15-$($Case.Name) - $Section.RepairCause expected '$($Case.Cause)' but was '$($Row['RepairCause'])'."
            $Supported = if ($Case.Cause -ne '' -and $Section -ne 'codex') { '1' } else { '0' }
            Assert-True ($Row['RepairSupported'] -ceq $Supported) "Scenario15-$($Case.Name) - $Section.RepairSupported expected '$Supported' but was '$($Row['RepairSupported'])'."
            Assert-True ($Row['CurrentDataRoot'] -ceq $S15Data) "Scenario15-$($Case.Name) - $Section.CurrentDataRoot was '$($Row['CurrentDataRoot'])'."
            Assert-True ($Row['CurrentConfigRoot'] -ceq $S15Config) "Scenario15-$($Case.Name) - $Section.CurrentConfigRoot was '$($Row['CurrentConfigRoot'])'."
        }
        Assert-True ($S15Report['claude-desktop']['RepairCause'] -eq '' -and $S15Report['claude-desktop']['CurrentDataRoot'] -eq '') `
            "Scenario15-$($Case.Name) - a client MORPHEUS does not manage has no root to name."
    }

    # The wizard reads the report with GetPrivateProfileString: the first section and an accent must survive it.
    Add-Type -Namespace MorpheusM28 -Name IniFile -MemberDefinition @'
[System.Runtime.InteropServices.DllImport("kernel32.dll", CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
public static extern int GetPrivateProfileString(string section, string key, string fallback, System.Text.StringBuilder value, int size, string path);
'@
    function Read-IniValueAsSetup([string] $Path, [string] $Section, [string] $Key) {
        $Buffer = New-Object System.Text.StringBuilder 1024
        [void][MorpheusM28.IniFile]::GetPrivateProfileString($Section, $Key, '<absent>', $Buffer, $Buffer.Capacity, $Path)
        return $Buffer.ToString()
    }
    $S15RootsReport = Join-Path $S15Root 'report-data-only.ini'
    foreach ($Section in @('copilot-jetbrains', 'claude-code')) {
        Assert-True ((Read-IniValueAsSetup $S15RootsReport $Section 'NeedsRepair') -eq '1') "Scenario15 - Windows does not read section '$Section' of the Detect report."
        Assert-True ((Read-IniValueAsSetup $S15RootsReport $Section 'CurrentDataRoot') -ceq $S15Data) "Scenario15 - Windows does not read the accent of $Section.CurrentDataRoot."
    }

    # Scenario 16: -Action Roots gives the roots of the registry and starts no client. A client that would answer leaves a
    # trace, and the roots do not come from the arguments.
    $S16Root = Join-Path $Root2 'scenario-16'
    $S16Bin = Join-Path $S16Root 'bin'
    New-Item -ItemType Directory -Force -Path $S16Bin | Out-Null
    foreach ($Name in @('copilot', 'claude', 'codex')) {
        Set-Content -LiteralPath (Join-Path $S16Bin "$Name.cmd") -Value "@echo started>`"%~dp0started.txt`"" -Encoding ascii
    }
    function Get-RegistryRoots([string] $State, [string] $Name) {
        $Report = Join-Path $S16Root "$Name.ini"
        $SavedPath = $env:Path
        try {
            $env:Path = $S16Bin
            & $Manager -InstallRoot (Join-Path $S16Root 'not installed yet') -Action Roots -StatePath $State `
                -LogPath (Join-Path $S16Root 'roots.log') -Out $Report 3> $null
        }
        finally { $env:Path = $SavedPath }
        return @((Read-IniValueAsSetup $Report 'Roots' 'DataRoot'), (Read-IniValueAsSetup $Report 'Roots' 'ConfigRoot'))
    }
    $S16StateBefore = (Get-FileHash -LiteralPath $S15StatePath -Algorithm SHA256).Hash
    $S16Roots = Get-RegistryRoots $S15StatePath 'registry'
    Assert-True ($S16Roots[0] -ceq $S15Data -and $S16Roots[1] -ceq $S15Config) "Scenario16 - the registry roots were '$($S16Roots -join "', '")'."
    Assert-True ((Get-FileHash -LiteralPath $S15StatePath -Algorithm SHA256).Hash -eq $S16StateBefore) 'Scenario16 - -Action Roots changed the registry.'
    $S16Roots = Get-RegistryRoots (Join-Path $S16Root 'absent.json') 'absent'
    Assert-True ($S16Roots[0] -eq '' -and $S16Roots[1] -eq '') "Scenario16 - an absent registry gave '$($S16Roots -join "', '")'."
    $S16Invalid = Join-Path $S16Root 'invalid.json'
    [System.IO.File]::WriteAllText($S16Invalid, '{ invalid json', [System.Text.UTF8Encoding]::new($false))
    $S16Roots = Get-RegistryRoots $S16Invalid 'invalid'
    Assert-True ($S16Roots[0] -eq '' -and $S16Roots[1] -eq '') "Scenario16 - an unreadable registry gave '$($S16Roots -join "', '")'."
    Assert-True ((Get-Content -Raw -LiteralPath $S16Invalid) -eq '{ invalid json') 'Scenario16 - an unreadable registry was changed.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $S16Bin 'started.txt'))) 'Scenario16 - -Action Roots started a client.'

    # Scenario 17: the real behaviour of Codex was not observed, so its outdated entry is not updated. It stays as it is, in the
    # client and in the registry, and the manager says which roots the client keeps: on the console, in its log, and as a
    # failure when -Strict asks for one.
    $S17Root = Join-Path $Root2 'scenario-17'
    $S17Bin = Join-Path $S17Root 'bin'
    $S17Install = Join-Path $S17Root 'MORPHEUS'
    New-Item -ItemType Directory -Force -Path $S17Bin, $S17Install | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $S17Install 'morpheus.exe') | Out-Null
    $S17Clients = @(
        @{ Id = 'codex'; Tool = 'codex'; Selection = @{ Codex = $true } }
    )
    $SavedPath = $env:Path
    try {
        $env:Path = $S17Bin
        foreach ($Client in $S17Clients) {
            New-FakeMcpCli -Directory $S17Bin -Name $Client.Tool | Out-Null
            $S17State = Join-Path $S17Root "$($Client.Id).json"
            $S17Log = Join-Path $S17Root "$($Client.Id).log"
            $S17Selection = $Client.Selection
            $S17Common = @{ InstallRoot = $S17Install; StatePath = $S17State; LogPath = $S17Log; BackupRoot = (Join-Path $S17Root 'backups') }
            & $Manager @S17Common @S17Selection -Strict -DataRoot (Join-Path $S17Root 'data') -ConfigRoot (Join-Path $S17Root 'config')
            $S17CliState = Join-Path $S17Bin "$($Client.Tool).state"
            $S17EntryBefore = Get-Content -Raw -LiteralPath $S17CliState
            $S17Moved = @{ DataRoot = (Join-Path $S17Root 'other data'); ConfigRoot = (Join-Path $S17Root 'config') }

            $S17Warnings = @()
            & $Manager @S17Common @S17Selection @S17Moved -WarningVariable S17Warnings -WarningAction SilentlyContinue
            $S17Said = $S17Warnings -join ' '
            Assert-True (-not (Get-Content -Raw -LiteralPath (Join-Path $S17Bin "$($Client.Tool).calls")).Contains('mcp remove')) "Scenario17 - $($Client.Id): a removal was started."
            Assert-True ($S17Said.Contains('keeps its outdated MORPHEUS entry') -and $S17Said.Contains("data '$(Join-Path $S17Root 'data')'")) "Scenario17 - $($Client.Id): the manager does not say which roots the client keeps: '$S17Said'."
            Assert-True ($S17Said.Contains('run the MORPHEUS setup again') -and $S17Said.EndsWith("$($Client.Tool) mcp remove morpheus") -and -not $S17Said.Contains('mcp add')) "Scenario17 - $($Client.Id): the manager does not say how to update the entry: '$S17Said'."
            $S17LogText = Get-Content -Raw -LiteralPath $S17Log
            Assert-True ($S17LogText.Contains("PRESERVE client=$($Client.Id) reason=outdated-entry-not-updated changed=roots")) "Scenario17 - $($Client.Id): the log does not name the client left outdated."
            Assert-True ((Get-Content -Raw -LiteralPath $S17CliState) -ceq $S17EntryBefore) "Scenario17 - $($Client.Id): the entry changed."
            Assert-True ((Read-Json -Path $S17State).clients[0].dataRoot -ceq (Join-Path $S17Root 'data')) "Scenario17 - $($Client.Id): the registry claims roots the client does not have."

            # A program that moved leaves the entry as it is too.
            $S17Elsewhere = Join-Path $S17Root 'MORPHEUS elsewhere'
            New-Item -ItemType Directory -Force -Path $S17Elsewhere | Out-Null
            New-Item -ItemType File -Force -Path (Join-Path $S17Elsewhere 'morpheus.exe') | Out-Null
            $S17Program = $S17Common.Clone()
            $S17Program['InstallRoot'] = $S17Elsewhere
            $S17Warnings = @()
            & $Manager @S17Program @S17Selection -DataRoot (Join-Path $S17Root 'data') -ConfigRoot (Join-Path $S17Root 'config') `
                -WarningVariable S17Warnings -WarningAction SilentlyContinue
            Assert-True ((Get-Content -Raw -LiteralPath $S17Log).Contains("reason=outdated-entry-not-updated changed=command ") -and
                ($S17Warnings -join ' ').Contains('keeps its outdated MORPHEUS entry')) "Scenario17 - $($Client.Id): the moved program is not said: '$($S17Warnings -join ' ')'."
            Assert-True ((Get-Content -Raw -LiteralPath $S17CliState) -ceq $S17EntryBefore) "Scenario17 - $($Client.Id): the entry changed when the program moved."

            $S17Failed = $false
            try { & $Manager @S17Common @S17Selection @S17Moved -Strict } catch { $S17Failed = $true }
            Assert-True $S17Failed "Scenario17 - $($Client.Id): -Strict accepted an entry left outdated."

            # The way the message gives: once the entry is removed, the client is configured with the new roots.
            & (Join-Path $S17Bin "$($Client.Tool).exe") mcp remove morpheus | Out-Null
            & $Manager @S17Common @S17Selection @S17Moved -Strict
            Assert-True ((Get-Content -Raw -LiteralPath $S17CliState).Contains((Join-Path $S17Root 'other data'))) "Scenario17 - $($Client.Id): the client was not configured again."
        }
    }
    finally { $env:Path = $SavedPath }

    # The two command line clients whose real behaviour was observed. Each case starts from an entry MORPHEUS wrote.
    $ObservedClients = @(
        @{ Id = 'claude-code'; Tool = 'claude'; Selection = @{ ClaudeCode = $true } }
        @{ Id = 'copilot-cli'; Tool = 'copilot'; Selection = @{ CopilotCli = $true } }
    )
    $CliRoot = Join-Path $Root2 'cli'
    $CliOldInstall = Join-Path $CliRoot 'MORPHEUS old'
    # Every character Windows accepts in a path and a command line reads differently. PowerShell ends a string on the
    # typographic apostrophes as on the straight one.
    $CliNewInstall = Join-Path $CliRoot ("MORPHEUS l'" + [char]0xE9 + 'dition 100% & co')
    $CliTypographic = [string][char]0x2018 + [char]0x2019 + [char]0x201A + [char]0x201B
    $CliOldData = Join-Path $CliRoot ('donn' + [char]0xE9 + 'es')
    $CliConfig = Join-Path $CliRoot 'config'
    New-Item -ItemType Directory -Force -Path $CliOldInstall, $CliNewInstall | Out-Null
    New-Item -ItemType File -Force -Path (Join-Path $CliOldInstall 'morpheus.exe'), (Join-Path $CliNewInstall 'morpheus.exe') | Out-Null

    # The manager configures a client once; each case then starts from a copy of what it left.
    $CliConfigured = @{}
    function New-CliCase([string] $Name, [hashtable] $Client) {
        $Bin = Join-Path $CliRoot "$Name\$($Client.Id)"
        New-Item -ItemType Directory -Force -Path $Bin | Out-Null
        $Case = @{
            Name = "$Name - $($Client.Id)"; Id = $Client.Id; Tool = $Client.Tool; Selection = $Client.Selection; Bin = $Bin
            State = (Join-Path $Bin 'registry.json'); Log = (Join-Path $Bin 'mcp-clients.log'); Said = ''; Journal = ''; Outcome = ''
        }
        if ($CliConfigured.ContainsKey($Client.Id)) {
            foreach ($File in @("$($Client.Tool).exe", "$($Client.Tool).state", 'registry.json')) {
                Copy-Item -LiteralPath (Join-Path $CliConfigured[$Client.Id] $File) -Destination $Bin
            }
            return $Case
        }
        New-FakeMcpCli -Directory $Bin -Name $Client.Tool | Out-Null
        [void](Invoke-CliCase $Case $CliOldInstall $CliOldData)
        Assert-True ($Case.Said -eq '') "$($Case.Name): the first configuration failed: $($Case.Said)"
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        $CliConfigured[$Client.Id] = $Bin
        return $Case
    }

    # Runs the manager as the setup does, without -Strict, and returns the commands the client received.
    function Invoke-CliCase([hashtable] $Case, [string] $Install, [string] $Data, [string] $Action = 'Install', [int] $Timeout = 20) {
        $Calls = Join-Path $Case.Bin "$($Case.Tool).calls"
        Remove-Item -LiteralPath $Calls, $Case.Log -Force -ErrorAction SilentlyContinue
        $Selection = if ($Action -eq 'Install') { $Case.Selection } else { @{} }
        $Warnings = @()
        $SavedPath = $env:Path
        try {
            $env:Path = "$($Case.Bin);$SavedPath"
            $Results = & $Manager -InstallRoot $Install -Action $Action @Selection -DataRoot $Data -ConfigRoot $CliConfig `
                -StatePath $Case.State -LogPath $Case.Log -BackupRoot (Join-Path $Case.Bin 'backups') -PassThru `
                -NativeCommandTimeoutSeconds $Timeout -WarningVariable Warnings -WarningAction SilentlyContinue 6> $null
            $Case.Outcome = @($Results | ForEach-Object { $_.Outcome }) -join ','
        }
        finally { $env:Path = $SavedPath }
        $Case.Said = $Warnings -join ' '
        $Case.Journal = [System.IO.File]::ReadAllText($Case.Log, [System.Text.Encoding]::UTF8)
        if (-not (Test-Path -LiteralPath $Calls)) { return @() }
        return @([System.IO.File]::ReadAllLines($Calls, [System.Text.Encoding]::UTF8) | ForEach-Object { ($_ -split ' ')[1] })
    }

    function Get-CliRow([hashtable] $Case, [string] $Install, [string] $Data) {
        $Report = Invoke-Detect -DetectInstallRoot $Install -DetectDataRoot $Data -DetectConfigRoot $CliConfig `
            -DetectStatePath $Case.State -DetectOut (Join-Path $Case.Bin 'report.ini') `
            -DetectCopilotJetBrainsConfig (Join-Path $CliRoot 'no-jetbrains\mcp.json') `
            -DetectClaudeDesktopConfig (Join-Path $CliRoot 'no-claude-desktop\claude_desktop_config.json') `
            -DetectPath "$($Case.Bin);$env:Path"
        return $Report
    }

    function Set-CliFault([hashtable] $Case, [string[]] $Faults) {
        [System.IO.File]::WriteAllLines((Join-Path $Case.Bin "$($Case.Tool).faults"), $Faults)
    }

    # The entry of the client and its line in the registry, against the same values.
    function Assert-CliEntry([hashtable] $Case, [string] $Install, [string] $Data) {
        Assert-CliHolds $Case $Install $Data
        Assert-CliRegistry $Case $Install $Data
    }

    function Assert-CliHolds([hashtable] $Case, [string] $Install, [string] $Data) {
        $Entry = Get-FakeEntry $Case.Bin $Case.Tool
        $Lines = @($Entry -split '\r?\n' | Where-Object { $_ -ne '' } | Sort-Object)
        $Expected = @("env=MORPHEUS_DATA_DIR=$Data", "env=MORPHEUS_CONFIG_DIR=$CliConfig", 'scope=user',
            "command=$(Join-Path $Install 'morpheus.exe')", 'arg=mcp', 'arg=--stdio' | Sort-Object)
        Assert-True (($Lines -join "`n") -ceq ($Expected -join "`n")) "$($Case.Name): the client holds: $($Lines -join ' | ')"
    }

    function Assert-CliRegistry([hashtable] $Case, [string] $Install, [string] $Data) {
        $State = [System.IO.File]::ReadAllText($Case.State, [System.Text.Encoding]::UTF8) | ConvertFrom-Json
        $Recorded = @($State.clients)[0]
        Assert-True ($Recorded.id -eq $Case.Id -and $Recorded.command -ceq (Join-Path $Install 'morpheus.exe') -and
            $Recorded.dataRoot -ceq $Data -and $Recorded.configRoot -ceq $CliConfig) "$($Case.Name): the registry says: $($Recorded | ConvertTo-Json -Compress)"
    }

    function Assert-Calls([hashtable] $Case, [string[]] $Actual, [string] $Expected) {
        Assert-True (($Actual -join ' ') -ceq $Expected) "$($Case.Name): the client received '$($Actual -join ' ')', expected '$Expected'. $($Case.Said)"
    }

    $CliNewData = "$CliOldData-2 100% & co$CliTypographic; Get-Date; ${CliTypographic}end"
    foreach ($Client in $ObservedClients) {
        [void](New-CliCase 'configured' $Client)

        # Scenario 18: an outdated entry MORPHEUS wrote is replaced through the commands of the client, then read again.
        $Case = New-CliCase '18-moved-program' $Client
        Assert-ClientState (Get-CliRow $Case $CliNewInstall $CliOldData) $Client.Id 'NeedsRepair' $Case.Name
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliOldData
        Assert-CliEntry $Case $CliNewInstall $CliOldData
        Assert-Calls $Case $Calls 'get remove add get'
        $StartedIn = [System.IO.File]::ReadAllText((Join-Path $Case.Bin "$($Client.Tool).directory"))
        Assert-True ($StartedIn -eq [Environment]::SystemDirectory) "$($Case.Name): the client was started in '$StartedIn', where a project can declare servers."
        Assert-True ($Case.Journal.Contains("REPAIR client=$($Client.Id) changed=command") -and $Case.Said -eq '') "$($Case.Name): the repair was not logged, or warned: $($Case.Said)"
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliNewData
        Assert-CliEntry $Case $CliNewInstall $CliNewData
        Assert-Calls $Case $Calls 'get remove add get'
        Assert-True ($Case.Journal.Contains("REPAIR client=$($Client.Id) changed=roots")) "$($Case.Name): the repair of the roots was not logged."
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliNewData
        Assert-Calls $Case $Calls 'get'
        Assert-ClientState (Get-CliRow $Case $CliNewInstall $CliNewData) $Client.Id 'AlreadyManaged' $Case.Name

        # Scenario 19: an entry its user completed, or that cannot be read, is kept by the detection, the installation and the
        # uninstallation. The same entry, left intact, is up to date for the first and removed by the last.
        $Completions = @(
            @{ Name = 'option'; Edit = { param($Text) $Text + "arg=--tools`r`narg=core`r`n" } }
            @{ Name = 'near-root'; Edit = { param($Text) $Text.Replace("MORPHEUS_DATA_DIR=$CliOldData", "MORPHEUS_DATA_DIR=$CliOldData-2") } }
            @{ Name = 'near-program'; Edit = { param($Text) $Text.Replace('morpheus.exe', 'morpheus.exe.old') } }
            @{ Name = 'variable'; Edit = { param($Text) $Text + "env=MORPHEUS_OPERATIONAL_LOGS=private-value`r`n" } }
            @{ Name = 'timeout'; Unread = $true; Edit = { param($Text) $Text + "timeout=90000`r`n" } }
            @{ Name = 'unknown-output'; Unread = $true; Edit = $null }
        )
        if ($Client.Id -eq 'claude-code') {
            $Completions += @{ Name = 'other-scope'; Unread = $true; Edit = { param($Text) $Text.Replace('scope=user', 'scope=local') } }
            $Completions += @{ Name = 'two-scopes'; Unread = $true; Local = $true; Edit = $null }
        }
        foreach ($Completion in $Completions) {
            $Case = New-CliCase "19-$($Completion.Name)" $Client
            if ($Completion.ContainsKey('Local')) {
                Set-Content -LiteralPath (Join-Path $Case.Bin 'claude.local') -Encoding ascii -Value 'scope=local', 'command=mine.exe', 'arg=serve'
                & (Join-Path $Case.Bin 'claude.exe') mcp remove morpheus | Out-Null
                Assert-True ($LASTEXITCODE -ne 0) "$($Case.Name): the client removes one of two entries without being told which."
            }
            elseif ($null -eq $Completion.Edit) { Set-CliFault $Case @('get strange 0 99') }
            else {
                $Text = Get-FakeEntry $Case.Bin $Case.Tool
                $Edited = & $Completion.Edit $Text
                Assert-True ($Edited -cne $Text) "$($Case.Name): the scenario changed nothing."
                [System.IO.File]::WriteAllText((Join-Path $Case.Bin "$($Case.Tool).state"), $Edited, [System.Text.UTF8Encoding]::new($false))
            }
            $Before = Get-FakeEntry $Case.Bin $Case.Tool
            $Row = (Get-CliRow $Case $CliNewInstall $CliOldData)
            Assert-ClientState $Row $Client.Id 'Conflict' $Case.Name
            $Reason = if ($Completion.ContainsKey('Unread')) { 'could not be read' } else { 'was modified manually' }
            Assert-True ($Row[$Client.Id]['Reason'].Contains($Reason)) "$($Case.Name): the page says '$($Row[$Client.Id]['Reason'])'."
            foreach ($Action in @('Uninstall', 'Install')) {
                $Calls = Invoke-CliCase $Case $CliNewInstall $CliOldData $Action
                Assert-Calls $Case $Calls 'get'
                Assert-True ((Get-FakeEntry $Case.Bin $Case.Tool) -ceq $Before) "$($Case.Name): $Action changed the entry."
                Assert-CliRegistry $Case $CliOldInstall $CliOldData
                Assert-True (-not ($Case.Said + $Case.Journal).Contains('private-value')) "$($Case.Name): a variable of the user was copied."
            }
            $Command = "$($Client.Tool) mcp remove morpheus; $($Client.Tool) mcp add morpheus"
            Assert-True ($Case.Said.Contains($Command) -and $Case.Journal.Contains($Command)) "$($Case.Name): the command that updates the entry is not given: $($Case.Said)"
            $Said = if ($Completion.ContainsKey('Unread')) { 'could not be read' } else { 'was modified after MORPHEUS configured it' }
            Assert-True ($Case.Said.Contains($Said)) "$($Case.Name): the manager says '$($Case.Said)'."
        }
        $Case = New-CliCase '19-intact' $Client
        Assert-ClientState (Get-CliRow $Case $CliOldInstall $CliOldData) $Client.Id 'AlreadyManaged' $Case.Name
        if ($Client.Id -eq 'claude-code') {
            # The health of the server is no part of the entry.
            foreach ($Health in @('- Not checked (folder not trusted; run `claude` here)', ([char]0x2714 + ' Connected'))) {
                [System.IO.File]::WriteAllText((Join-Path $Case.Bin 'claude.status'), $Health, [System.Text.UTF8Encoding]::new($false))
                Assert-ClientState (Get-CliRow $Case $CliOldInstall $CliOldData) $Client.Id 'AlreadyManaged' "$($Case.Name), $Health"
            }
        }
        Assert-Calls $Case (Invoke-CliCase $Case $CliOldInstall $CliOldData 'Uninstall') 'get remove'
        Assert-True ((Get-FakeEntry $Case.Bin $Case.Tool) -eq '<no entry>') "$($Case.Name): the intact entry was not removed."

        # Scenario 20: every point where a repair can fail. The registry describes what the client holds.
        $Case = New-CliCase '20-add-refused-once' $Client
        Set-CliFault $Case @('add refuse 0 1')
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliNewData
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        Assert-Calls $Case $Calls 'get remove add get add get'
        Assert-True ($Case.Said.Contains('previous entry was put back') -and $Case.Journal.Contains("RESTORE client=$($Client.Id)")) "$($Case.Name): the restoration is not said: $($Case.Said)"

        $Case = New-CliCase '20-add-always-refused' $Client
        Set-CliFault $Case @('add refuse 0 99')
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
        Assert-True ((Get-FakeEntry $Case.Bin $Case.Tool) -eq '<no entry>') "$($Case.Name): the scenario left an entry."
        Assert-True (-not (Test-Path -LiteralPath $Case.State)) "$($Case.Name): the registry still says that the client is configured."
        $AddCommand = "$($Client.Tool) mcp add morpheus"
        $Advice = $Case.Said.IndexOf('Run the MORPHEUS setup again and select this client. An entry added by hand is neither updated nor removed by MORPHEUS')
        Assert-True ($Advice -ge 0 -and $Advice -lt $Case.Said.IndexOf($AddCommand)) "$($Case.Name): the setup is not advised first: $($Case.Said)"
        Assert-True ($Case.Said.Contains("no longer has a 'morpheus' entry") -and $Case.Said.Contains($AddCommand) -and
            $Case.Said.Contains("'$((Join-Path $CliNewInstall 'morpheus.exe').Replace("'", "''"))' mcp --stdio")) "$($Case.Name): the lost entry or the command is not said: $($Case.Said)"
        # The command is pasted in PowerShell, which finds the .ps1 file that npm writes for a client before anything else, and
        # which keeps an unquoted '--' for itself when it starts a script.
        Set-CliFault $Case @()
        $GivenCommand = $Case.Said.Substring($Case.Said.IndexOf($AddCommand))
        Set-Content -LiteralPath (Join-Path $Case.Bin "$($Client.Tool).ps1") -Encoding ascii -Value "& `"`$PSScriptRoot\$($Client.Tool).exe`" `$args"
        $SavedPath = $env:Path
        try {
            $env:Path = "$($Case.Bin);$SavedPath"
            Assert-True ((Get-Command $Client.Tool).CommandType -eq 'ExternalScript') "$($Case.Name): the command does not go through the script."
            Invoke-Expression $GivenCommand | Out-Null
        }
        finally { $env:Path = $SavedPath }
        Assert-CliHolds $Case $CliNewInstall $CliNewData

        $Case = New-CliCase '20-remove-refused' $Client
        Set-CliFault $Case @('remove refuse 0 99')
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliNewData
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        Assert-Calls $Case $Calls 'get remove get'
        Assert-True ($Case.Said.Contains('its entry is unchanged')) "$($Case.Name): the refusal is not said: $($Case.Said)"

        $Case = New-CliCase '20-add-altered' $Client
        Set-CliFault $Case @('add alter 0 1')
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliNewData
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        Assert-Calls $Case $Calls 'get remove add get remove add get'

        # A command that is stopped may have acted: the entry read afterwards decides.
        $Case = New-CliCase '20-add-timeout-done' $Client
        Set-CliFault $Case @('add act-then-hang 0 1')
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData 'Install' 8)
        Assert-CliEntry $Case $CliNewInstall $CliNewData
        Assert-True ($Case.Said -eq '') "$($Case.Name): a repair that succeeded warned: $($Case.Said)"

        $Case = New-CliCase '20-add-timeout-not-done' $Client
        Set-CliFault $Case @('add hang 0 1')
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData 'Install' 8)
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        Assert-True ($Case.Said.Contains('previous entry was put back')) "$($Case.Name): the restoration is not said: $($Case.Said)"

        $Case = New-CliCase '20-remove-timeout-done' $Client
        Set-CliFault $Case @('remove act-then-hang 0 1')
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData 'Install' 8)
        Assert-CliEntry $Case $CliNewInstall $CliNewData

        $Case = New-CliCase '20-read-timeout' $Client
        Set-CliFault $Case @('get hang 0 1')
        $Calls = Invoke-CliCase $Case $CliNewInstall $CliNewData 'Install' 8
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        Assert-Calls $Case $Calls 'get'
        Assert-True ($Case.Said.Contains('could not be read')) "$($Case.Name): the unread entry is not said: $($Case.Said)"
        Set-CliFault $Case @('get hang 0 1')
        $Calls = Invoke-CliCase $Case $CliOldInstall $CliOldData 'Uninstall' 8
        Assert-CliEntry $Case $CliOldInstall $CliOldData
        Assert-Calls $Case $Calls 'get'

        # An uninstallation whose removal was stopped after it acted: the entry is gone, and the registry says so.
        $Case = New-CliCase '20-uninstall-timeout-done' $Client
        Set-CliFault $Case @('remove act-then-hang 0 1')
        $Calls = Invoke-CliCase $Case $CliOldInstall $CliOldData 'Uninstall' 8
        Assert-Calls $Case $Calls 'get remove get'
        Assert-True ($Case.Said -eq '' -and -not (Test-Path -LiteralPath $Case.State)) "$($Case.Name): the removed entry is still in the registry: $($Case.Said)"

        # A refusal that does not say the entry is absent adds nothing, even when no entry is there.
        $Case = New-CliCase '20-read-refused' $Client
        Remove-Item -LiteralPath (Join-Path $Case.Bin "$($Client.Tool).state")
        Set-CliFault $Case @('get refuse 0 99')
        Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get'
        Assert-CliRegistry $Case $CliOldInstall $CliOldData
        Assert-True ($Case.Said.Contains('refused to give its MCP configuration (exit=1)') -and -not $Case.Said.Contains('did not answer') -and
            -not ($Case.Said + $Case.Journal).Contains('Failed to read configuration')) "$($Case.Name): the refusal is not said, or the words of the client are copied: $($Case.Said)"

        # A first addition is read again as a repair is. What it left is recorded, and is not said to be configured unread.
        foreach ($First in @(
                @{ Name = 'success-altered'; Faults = @('add alter 0 1'); Timeout = 20; Outcome = 'unverified' }
                @{ Name = 'timeout-strange'; Faults = @('add act-then-hang 0 1', 'get strange 1 1'); Timeout = 8; Outcome = 'unverified' }
                @{ Name = 'timeout-done'; Faults = @('add act-then-hang 0 1'); Timeout = 8; Outcome = 'current' })) {
            $Case = New-CliCase "20-first-$($First.Name)" $Client
            Remove-Item -LiteralPath (Join-Path $Case.Bin "$($Client.Tool).state"), $Case.State
            Set-CliFault $Case $First.Faults
            Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData 'Install' $First.Timeout) 'get add get'
            Assert-True ($Case.Outcome -eq $First.Outcome) "$($Case.Name): the client is said to be '$($Case.Outcome)', expected '$($First.Outcome)'."
            Assert-True (($Case.Said -eq '') -eq ($First.Outcome -eq 'current')) "$($Case.Name): the manager says '$($Case.Said)'."
            Assert-CliRegistry $Case $CliNewInstall $CliNewData
        }

        # What is read after the addition cannot be understood: it may be the requested entry, and it is not removed.
        $Case = New-CliCase '20-strange-after' $Client
        Set-CliFault $Case @('get strange 1 99')
        Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get remove add get'
        Assert-CliHolds $Case $CliNewInstall $CliNewData
        Assert-True ($Case.Said.Contains('could not be verified')) "$($Case.Name): the doubt is not said: $($Case.Said)"

        $Case = New-CliCase '20-unreadable-after' $Client
        Set-CliFault $Case @('get refuse 1 99')
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
        Assert-True ($Case.Said.Contains('could not be verified')) "$($Case.Name): the doubt is not said: $($Case.Said)"
        # The next run reads the entry that is really there and corrects the registry, without touching the client.
        Set-CliFault $Case @()
        Assert-ClientState (Get-CliRow $Case $CliNewInstall $CliNewData) $Client.Id 'AlreadyManaged' $Case.Name
        Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get'
        Assert-CliEntry $Case $CliNewInstall $CliNewData

        # Scenario 21: the manager stopped between the removal and the addition. The next run writes the entry again.
        $Case = New-CliCase '21-stopped-after-removal' $Client
        Remove-Item -LiteralPath (Join-Path $Case.Bin "$($Case.Tool).state")
        Assert-ClientState (Get-CliRow $Case $CliNewInstall $CliNewData) $Client.Id 'Available' $Case.Name
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
        Assert-CliEntry $Case $CliNewInstall $CliNewData
    }

    # Codex was not observed: a refusal to answer does not prove that its entry is gone. MORPHEUS keeps what it wrote there.
    $CodexClient = @{ Id = 'codex'; Tool = 'codex'; Selection = @{ Codex = $true } }
    [void](New-CliCase 'configured' $CodexClient)
    $Case = New-CliCase '20-unobserved-refuses' $CodexClient
    Set-CliFault $Case @('get refuse 0 99', 'add refuse 0 99')
    [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
    Assert-CliEntry $Case $CliOldInstall $CliOldData
    Assert-True ($Case.Outcome -eq 'unverified') "$($Case.Name): the client is said to be '$($Case.Outcome)'."
    # Its addition succeeds and its answer proves nothing: the entry is recorded, and is not said to be configured.
    $Case = New-CliCase '20-unobserved-first' $CodexClient
    Remove-Item -LiteralPath (Join-Path $Case.Bin 'codex.state'), $Case.State
    Set-CliFault $Case @('get refuse 0 99')
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get add get'
    Assert-CliEntry $Case $CliNewInstall $CliNewData
    Assert-True ($Case.Outcome -eq 'unverified') "$($Case.Name): the client is said to be '$($Case.Outcome)'."

    # Its addition times out, and the entry is there: nothing says that the client accepted it.
    $Case = New-CliCase '20-unobserved-timeout' $CodexClient
    Remove-Item -LiteralPath (Join-Path $Case.Bin 'codex.state'), $Case.State
    Set-CliFault $Case @('add act-then-hang 0 1')
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData 'Install' 8) 'get add get'
    Assert-CliRegistry $Case $CliNewInstall $CliNewData
    Assert-True ($Case.Outcome -eq 'unverified' -and $Case.Said -ne '') "$($Case.Name): the client is said to be '$($Case.Outcome)'."

    # Codex accepts the entry and hides its values, as its public source does. Nothing failed, -Strict included, and nothing is
    # said to be configured. The next run leaves the entry, and does not say that the user changed it.
    $Case = New-CliCase '20-hidden-accepted' $CodexClient
    Remove-Item -LiteralPath (Join-Path $Case.Bin 'codex.state'), $Case.State
    $Case.Selection = @{ Codex = $true; Strict = $true }
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get add get'
    Assert-CliEntry $Case $CliNewInstall $CliNewData
    Assert-True ($Case.Outcome -eq 'hidden' -and $Case.Said -eq '' -and $Case.Journal.Contains('ACCEPTED client=codex entry=values-hidden')) "$($Case.Name): $($Case.Outcome) $($Case.Said) $($Case.Journal)"
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get'
    Assert-CliEntry $Case $CliNewInstall $CliNewData
    Assert-True ($Case.Outcome -eq 'hidden' -and $Case.Said -eq '' -and $Case.Journal.Contains('reason=entry-values-hidden')) "$($Case.Name) again: $($Case.Outcome) $($Case.Said) $($Case.Journal)"
    $Row = Get-CliRow $Case $CliNewInstall $CliNewData
    Assert-ClientState $Row 'codex' 'Conflict' $Case.Name
    Assert-True ($Row['codex'].Reason.Contains('cannot be read back; left as-is') -and -not $Row['codex'].Reason.Contains('modified')) "$($Case.Name): the detection says: $($Row['codex'].Reason)"
    # The uninstallation leaves what it cannot tell to be its own, and gives the command.
    $Case.Selection = $CodexClient.Selection
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData 'Uninstall') 'get'
    Assert-CliEntry $Case $CliNewInstall $CliNewData
    Assert-True ($Case.Said.Contains('did not remove it') -and $Case.Said.Contains('codex mcp remove morpheus')) "$($Case.Name): the uninstallation says: $($Case.Said)"

    # What Codex shows settles it: a variable or another program of the user is a change, a field nobody here knows is not.
    foreach ($Shown in @(
            @{ Name = 'variable'; Line = 'env=USER_VALUE=private-value'; Reason = 'modified manually' }
            @{ Name = 'program'; Line = 'command=D:\other.exe'; Reason = 'modified manually' }
            @{ Name = 'field'; Line = 'timeout=90'; Reason = 'cannot be read back' })) {
        $Case = New-CliCase "20-hidden-$($Shown.Name)" $CodexClient
        $Field = $Shown.Line.Substring(0, $Shown.Line.IndexOf('=') + 1)
        $Kept = @((Get-FakeEntry $Case.Bin 'codex') -split '\r?\n' | Where-Object { $_ -ne '' -and ($Field -ne 'command=' -or -not $_.StartsWith($Field)) })
        Set-FakeEntry $Case.Bin 'codex' ($Kept + $Shown.Line)
        $Before = Get-FakeEntry $Case.Bin 'codex'
        $Row = Get-CliRow $Case $CliOldInstall $CliOldData
        Assert-ClientState $Row 'codex' 'Conflict' $Case.Name
        Assert-True $Row['codex'].Reason.Contains($Shown.Reason) "$($Case.Name): the detection says: $($Row['codex'].Reason)"
        Assert-Calls $Case (Invoke-CliCase $Case $CliOldInstall $CliOldData 'Uninstall') 'get'
        Assert-True ((Get-FakeEntry $Case.Bin 'codex') -ceq $Before) "$($Case.Name): the entry changed."
    }

    # A Codex that shows the values, as 0.40 did: the entry is compared whole, and a variable the user added keeps it in place.
    $Case = New-CliCase '20-values-shown' $CodexClient
    Remove-Item -LiteralPath (Join-Path $Case.Bin 'codex.state'), $Case.State
    Set-Content -LiteralPath (Join-Path $Case.Bin 'codex.values') -Value '' -Encoding ascii
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData) 'get add get'
    Assert-True ($Case.Outcome -eq 'current' -and $Case.Said -eq '') "$($Case.Name): $($Case.Outcome) $($Case.Said)"
    Assert-ClientState (Get-CliRow $Case $CliNewInstall $CliNewData) 'codex' 'AlreadyManaged' $Case.Name
    $Whole = @((Get-FakeEntry $Case.Bin 'codex') -split '\r?\n' | Where-Object { $_ -ne '' })
    Set-FakeEntry $Case.Bin 'codex' ($Whole + 'env=USER_VALUE=private-value')
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData 'Uninstall') 'get'
    Set-FakeEntry $Case.Bin 'codex' $Whole
    Assert-Calls $Case (Invoke-CliCase $Case $CliNewInstall $CliNewData 'Uninstall') 'get remove'

    # Another command of the same name comes first and does not answer: the given command names the client that did.
    $Case = New-CliCase '20-other-command-first' $ObservedClients[1]
    Set-Content -LiteralPath (Join-Path $Case.Bin 'copilot.ps1') -Encoding ascii -Value 'exit 9'
    Set-CliFault $Case @('remove refuse 0 99')
    [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
    Set-CliFault $Case @()
    $Call = "& '$(Join-Path $Case.Bin 'copilot.exe')' mcp"
    Assert-True ($Case.Said.Contains("$Call remove morpheus; $Call add morpheus")) "$($Case.Name): the command would start another program: $($Case.Said)"
    Invoke-Expression $Case.Said.Substring($Case.Said.IndexOf("$Call remove")) | Out-Null
    Assert-CliHolds $Case $CliNewInstall $CliNewData

    # Scenario 22: a client started through a .cmd file would have '%' and '&' read by the command interpreter. Nothing is
    # removed when the entry to write, or the one to put back, could not be written whole.
    $Case = New-CliCase '22-batch-client' $ObservedClients[1]
    $S22Program = Join-Path $Case.Bin 'program'
    New-Item -ItemType Directory -Force -Path $S22Program | Out-Null
    Move-Item -LiteralPath (Join-Path $Case.Bin 'copilot.exe'), (Join-Path $Case.Bin 'copilot.state') -Destination $S22Program
    Set-Content -LiteralPath (Join-Path $Case.Bin 'copilot.cmd') -Encoding ascii -Value '@"%~dp0program\copilot.exe" %*'
    [void](Invoke-CliCase $Case $CliOldInstall "$CliOldData 2")
    Assert-True ($Case.Said -eq '' -and (Get-FakeEntry $S22Program 'copilot').Contains("MORPHEUS_DATA_DIR=$CliOldData 2")) "$($Case.Name): a plain path was not written: $($Case.Said)"
    $Before = Get-FakeEntry $S22Program 'copilot'
    [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
    Assert-True ((Get-FakeEntry $S22Program 'copilot') -ceq $Before) "$($Case.Name): the entry changed."
    Assert-True ($Case.Said.Contains('cannot be given to')) "$($Case.Name): the reason is not said: $($Case.Said)"
    # The same command pasted by the user would go through the same .cmd file. Without another way, none is given.
    Assert-True ($Case.Said.Contains('choose others') -and -not ($Case.Said + $Case.Journal).Contains('mcp add')) "$($Case.Name): a command that would write another entry is given: $($Case.Said)"
    # A script that receives the arguments whole is named by its path. The manager cannot start it here, without pwsh on PATH.
    $S22Other = Join-Path $Case.Bin 'script'
    New-Item -ItemType Directory -Force -Path $S22Other | Out-Null
    Set-Content -LiteralPath (Join-Path $S22Other 'copilot.ps1') -Encoding ascii -Value '& "$PSScriptRoot\..\program\copilot.exe" $args'
    $SavedPath = $env:Path
    try {
        $env:Path = "$($Case.Bin);$S22Other;$SavedPath"
        [void](Invoke-CliCase $Case $CliNewInstall $CliNewData)
        Assert-True ((Get-FakeEntry $S22Program 'copilot') -ceq $Before) "$($Case.Name): the entry changed."
        $GivenCommand = $Case.Said.Substring($Case.Said.IndexOf("& '$S22Other\copilot.ps1' mcp remove"))
        Invoke-Expression $GivenCommand | Out-Null
    }
    finally { $env:Path = $SavedPath }
    $Written = Get-FakeEntry $S22Program 'copilot'
    Assert-True ($Written.Contains("MORPHEUS_DATA_DIR=$CliNewData") -and $Written.Contains("command=$(Join-Path $CliNewInstall 'morpheus.exe')")) "$($Case.Name): the given command wrote: $Written"

    # Scenario 23: the setup compares what each selected client carries with what was asked, and names the ones left behind.
    $S23Root = Join-Path $CliRoot '23-setup'
    New-Item -ItemType Directory -Force -Path $S23Root | Out-Null
    foreach ($Name in @('claude', 'copilot')) { New-FakeMcpCli -Directory $S23Root -Name $Name | Out-Null }
    $S23Report = Join-Path $S23Root 'result.ini'
    $S23Common = @{
        ClaudeCode = $true; CopilotCli = $true; ConfigRoot = $CliConfig; ResultPath = $S23Report
        StatePath = (Join-Path $S23Root 'registry.json'); LogPath = (Join-Path $S23Root 'mcp-clients.log'); BackupRoot = (Join-Path $S23Root 'backups')
    }
    function Invoke-Setup23([string] $Install, [string] $Data) {
        $SavedPath = $env:Path
        $Message = ''
        try {
            $env:Path = "$S23Root;$SavedPath"
            & (Join-Path $RepoRoot 'integration\configure-mcp-clients-setup.ps1') @S23Common -InstallRoot $Install -DataRoot $Data -WarningAction SilentlyContinue 6> $null
        }
        catch { $Message = $_.Exception.Message }
        finally { $env:Path = $SavedPath }
        return $Message
    }
    $S23Message = Invoke-Setup23 $CliOldInstall $CliOldData
    Assert-True ($S23Message -eq '') "Scenario23 - both clients were configured, and the setup says: $S23Message"
    foreach ($Id in @('claude-code', 'copilot-cli')) {
        Assert-True ((Read-IniValueAsSetup $S23Report $Id 'Configured') -eq '1') "Scenario23 - $Id is not said to be configured."
    }
    [System.IO.File]::WriteAllLines((Join-Path $S23Root 'claude.faults'), [string[]]@('remove refuse 0 99'))
    $S23Message = Invoke-Setup23 $CliNewInstall $CliNewData
    Assert-True ($S23Message.Contains('claude-code') -and -not $S23Message.Contains('copilot-cli')) "Scenario23 - the setup does not name the outdated client alone: $S23Message"
    Assert-True ((Read-IniValueAsSetup $S23Report 'claude-code' 'Configured') -eq '0' -and
        (Read-IniValueAsSetup $S23Report 'claude-code' 'Reason') -eq 'command,roots' -and
        (Read-IniValueAsSetup $S23Report 'copilot-cli' 'Configured') -eq '1') 'Scenario23 - the report of the setup is wrong.'
    Assert-True ((Get-FakeEntry $S23Root 'copilot').Contains("MORPHEUS_DATA_DIR=$CliNewData")) 'Scenario23 - the failure of a client kept the other one from its update.'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $S23Root 'mcp-clients.log')).Contains('NOT-CURRENT client=claude-code changed=command,roots')) 'Scenario23 - the log does not name the outdated client.'

    # The user removed both entries, and the clients refuse the new ones. The registry says what is asked for of the one, and
    # something older of the other: neither is configured, and neither keeps an outdated entry.
    foreach ($Name in @('claude', 'copilot')) {
        Remove-Item -LiteralPath (Join-Path $S23Root "$Name.state")
        [System.IO.File]::WriteAllLines((Join-Path $S23Root "$Name.faults"), [string[]]@('add refuse 0 99'))
    }
    $S23Message = Invoke-Setup23 $CliNewInstall $CliNewData
    foreach ($Id in @('claude-code', 'copilot-cli')) {
        Assert-True ((Read-IniValueAsSetup $S23Report $Id 'Configured') -eq '0' -and (Read-IniValueAsSetup $S23Report $Id 'Reason') -eq 'absent') "Scenario23 - $Id has no entry, and the report says '$(Read-IniValueAsSetup $S23Report $Id 'Reason')'."
        Assert-True ($S23Message.Contains("$Id (absent)")) "Scenario23 - the setup does not name $Id, which has no entry: $S23Message"
    }
    Assert-True (-not (Test-Path -LiteralPath $S23Common.StatePath)) 'Scenario23 - registry.json still names a client that has no entry.'
    # A client the registry says current, that does not answer this time, is not said to be configured.
    foreach ($Name in @('claude', 'copilot')) { Remove-Item -LiteralPath (Join-Path $S23Root "$Name.faults") }
    $S23Message = Invoke-Setup23 $CliNewInstall $CliNewData
    Assert-True ($S23Message -eq '') "Scenario23 - both clients accept their entry again, and the setup says: $S23Message"
    [System.IO.File]::WriteAllLines((Join-Path $S23Root 'copilot.faults'), [string[]]@('get refuse 0 99'))
    $S23Message = Invoke-Setup23 $CliNewInstall $CliNewData
    Assert-True ($S23Message.Contains('copilot-cli (unverified)') -and -not $S23Message.Contains('claude-code')) "Scenario23 - the client that does not answer is not named alone: $S23Message"

    # A client that hides the values of the entry it accepted: the setup succeeds, and does not say that it is configured.
    New-FakeMcpCli -Directory $S23Root -Name 'codex' | Out-Null
    Remove-Item -LiteralPath (Join-Path $S23Root 'copilot.faults')
    $S23Common['Codex'] = $true
    $S23Message = Invoke-Setup23 $CliNewInstall $CliNewData
    Assert-True ($S23Message -eq '') "Scenario23 - codex accepted its entry, and the setup says: $S23Message"
    Assert-True ((Read-IniValueAsSetup $S23Report 'codex' 'Configured') -eq '0' -and (Read-IniValueAsSetup $S23Report 'codex' 'Reason') -eq 'hidden') 'Scenario23 - the report does not say that the values of codex are hidden.'

    # Scenario 24: an entry of a JSON file its user completed is kept, as the one of a command line client: neither the repair
    # nor the uninstallation touches the file. The same entry, left intact, is repaired then removed.
    $S24Root = Join-Path $Root2 'scenario-24'
    New-Item -ItemType Directory -Force -Path $S24Root | Out-Null
    $S24Config = Join-Path $S24Root 'mcp.json'
    $S24Common = @{
        ConfigRoot = $CliConfig; StatePath = (Join-Path $S24Root 'registry.json'); LogPath = (Join-Path $S24Root 'mcp-clients.log')
        BackupRoot = (Join-Path $S24Root 'backups'); CopilotJetBrainsConfigPath = $S24Config; WarningAction = 'SilentlyContinue'
    }
    & $Manager @S24Common -InstallRoot $CliOldInstall -CopilotJetBrains -DataRoot $CliOldData 6> $null
    $S24Written = [System.IO.File]::ReadAllText($S24Config, [System.Text.Encoding]::UTF8)
    $S24Registry = [System.IO.File]::ReadAllText($S24Common.StatePath, [System.Text.Encoding]::UTF8)
    $S24Completions = [ordered]@{
        'a variable' = { param($Entry) $Entry.env | Add-Member -MemberType NoteProperty -Name 'MORPHEUS_OPERATIONAL_LOGS' -Value 'private-value' }
        'an option' = { param($Entry) $Entry.args = @('mcp', '--stdio', '--tools', 'core') }
        'an argument in another case' = { param($Entry) $Entry.args = @('mcp', '--STDIO') }
        'a setting' = { param($Entry) $Entry | Add-Member -MemberType NoteProperty -Name 'timeout' -Value 90000 }
    }
    foreach ($Name in $S24Completions.Keys) {
        $Completed = $S24Written | ConvertFrom-Json
        & $S24Completions[$Name] $Completed.servers.morpheus
        Write-Utf8Json -Path $S24Config -Value $Completed
        [System.IO.File]::WriteAllText($S24Common.StatePath, $S24Registry, [System.Text.UTF8Encoding]::new($false))
        $Before = [System.IO.File]::ReadAllText($S24Config, [System.Text.Encoding]::UTF8)
        $Row = Invoke-Detect -DetectInstallRoot $CliNewInstall -DetectDataRoot $CliNewData -DetectConfigRoot $CliConfig -DetectStatePath $S24Common.StatePath `
            -DetectOut (Join-Path $S24Root 'report.ini') -DetectCopilotJetBrainsConfig $S24Config `
            -DetectClaudeDesktopConfig (Join-Path $CliRoot 'no-claude-desktop\claude_desktop_config.json') -DetectPath $env:Path
        Assert-ClientState $Row 'copilot-jetbrains' 'Conflict' "Scenario24 - $Name"
        foreach ($Action in @('Install', 'Uninstall')) {
            $Selection = if ($Action -eq 'Install') { @{ CopilotJetBrains = $true } } else { @{} }
            $Warnings = @()
            & $Manager @S24Common @Selection -Action $Action -InstallRoot $CliNewInstall -DataRoot $CliNewData -WarningVariable Warnings 6> $null
            Assert-True ([System.IO.File]::ReadAllText($S24Config, [System.Text.Encoding]::UTF8) -ceq $Before) "Scenario24 - $Action changed an entry its user completed with $Name."
            Assert-True (($Warnings -join ' ') -match 'preserv') "Scenario24 - $Action does not say that the entry completed with $Name is kept: $($Warnings -join ' ')"
            Assert-True ((Read-Json -Path $S24Common.StatePath).clients[0].dataRoot -ceq $CliOldData) "Scenario24 - $Action changed what the registry says of the entry completed with $Name."
        }
    }
    # An entry MORPHEUS did not write, completed too, starts the requested program on the requested roots: it is the user's, and
    # it is configured. So it stays, in place and said so, at the next installation and after the uninstallation.
    $Completed = $S24Written | ConvertFrom-Json
    & $S24Completions['a variable'] $Completed.servers.morpheus
    & $S24Completions['a setting'] $Completed.servers.morpheus
    Write-Utf8Json -Path $S24Config -Value $Completed
    $Before = [System.IO.File]::ReadAllText($S24Config, [System.Text.Encoding]::UTF8)
    Remove-Item -LiteralPath $S24Common.StatePath
    foreach ($Pass in @('first', 'second')) {
        $Warnings = @()
        $Result = & $Manager @S24Common -InstallRoot $CliOldInstall -CopilotJetBrains -DataRoot $CliOldData -PassThru -WarningVariable Warnings 6> $null
        Assert-True ($Result.Outcome -eq 'current' -and $Warnings.Count -eq 0) "Scenario24 - a completed entry that is not managed is refused at the $Pass installation: $($Result.Outcome) $($Warnings -join ' ')"
        Assert-True ((Read-Json -Path $S24Common.StatePath).clients[0].ownership -ceq 'preexisting') "Scenario24 - MORPHEUS takes an entry it did not write at the $Pass installation."
    }
    & $Manager @S24Common -InstallRoot $CliOldInstall -Action Uninstall -DataRoot $CliOldData 6> $null
    Assert-True ([System.IO.File]::ReadAllText($S24Config, [System.Text.Encoding]::UTF8) -ceq $Before) 'Scenario24 - a completed entry that is not managed was changed.'
    [System.IO.File]::WriteAllText($S24Common.StatePath, $S24Registry, [System.Text.UTF8Encoding]::new($false))

    [System.IO.File]::WriteAllText($S24Config, $S24Written, [System.Text.UTF8Encoding]::new($false))
    & $Manager @S24Common -InstallRoot $CliNewInstall -CopilotJetBrains -DataRoot $CliNewData 6> $null
    Assert-True ((Read-Json -Path $S24Config).servers.morpheus.env.MORPHEUS_DATA_DIR -ceq $CliNewData) 'Scenario24 - an intact entry was not repaired.'
    & $Manager @S24Common -InstallRoot $CliNewInstall -Action Uninstall -DataRoot $CliNewData 6> $null
    Assert-True ($null -eq (Read-Json -Path $S24Config).servers.PSObject.Properties['morpheus']) 'Scenario24 - an intact entry was not removed.'

    # Scenario 25: the roots at the head of the registry are those of a client. A run that updated none leaves them as they were.
    $S25Root = Join-Path $Root2 'scenario-25'
    New-Item -ItemType Directory -Force -Path $S25Root | Out-Null
    New-FakeMcpCli -Directory $S25Root -Name 'codex' | Out-Null
    $S25State = Join-Path $S25Root 'registry.json'
    $S25Common = @{
        InstallRoot = $CliOldInstall; ConfigRoot = $CliConfig; StatePath = $S25State; LogPath = (Join-Path $S25Root 'mcp-clients.log')
        BackupRoot = (Join-Path $S25Root 'backups'); CopilotJetBrainsConfigPath = (Join-Path $S25Root 'mcp.json'); WarningAction = 'SilentlyContinue'
    }
    $SavedPath = $env:Path
    try {
        $env:Path = "$S25Root;$SavedPath"
        & $Manager @S25Common -Codex -DataRoot $CliOldData 6> $null
        & $Manager @S25Common -Codex -DataRoot $CliNewData 6> $null
        Assert-True ((Read-Json -Path $S25State).dataRoot -ceq $CliOldData) "Scenario25 - no client carries the requested roots, and the registry starts with them: $((Read-Json -Path $S25State).dataRoot)"
        $S25Seen = Get-RegistryRoots $S25State 'scenario25'
        Assert-True ($S25Seen[0] -ceq $CliOldData) "Scenario25 - the wizard would start from '$($S25Seen[0])'."
        & $Manager @S25Common -Codex -CopilotJetBrains -DataRoot $CliNewData 6> $null
        Assert-True ((Read-Json -Path $S25State).dataRoot -ceq $CliNewData) 'Scenario25 - a client carries the requested roots, and the registry starts with others.'
    }
    finally { $env:Path = $SavedPath }

    # Scenario 26: a registry that cannot be read is kept, and nothing is written. The product is uninstalled all the same.
    $S26Root = Join-Path $Root2 'scenario-26'
    New-Item -ItemType Directory -Force -Path $S26Root | Out-Null
    New-FakeMcpCli -Directory $S26Root -Name 'codex' | Out-Null
    $S26Config = Join-Path $S26Root 'mcp.json'
    $S26State = Join-Path $S26Root 'registry.json'
    $S26Common = @{
        InstallRoot = $CliOldInstall; ConfigRoot = $CliConfig; StatePath = $S26State; LogPath = (Join-Path $S26Root 'mcp-clients.log')
        BackupRoot = (Join-Path $S26Root 'backups'); CopilotJetBrainsConfigPath = $S26Config; WarningAction = 'SilentlyContinue'
    }
    & $Manager @S26Common -CopilotJetBrains -DataRoot $CliOldData 6> $null
    $S26Entry = [System.IO.File]::ReadAllText($S26Config, [System.Text.Encoding]::UTF8)
    $S26Whole = [System.IO.File]::ReadAllText($S26State, [System.Text.Encoding]::UTF8)
    foreach ($Damaged in @($S26Whole.Substring(0, [int]($S26Whole.Length / 2)), '', '{ "clients": [ { "displayName": "no id" } ] }')) {
        [System.IO.File]::WriteAllText($S26State, $Damaged, [System.Text.UTF8Encoding]::new($false))
        # The wizard says why it offers nothing, whether the client holds an entry (JetBrains) or none (Codex).
        $Row = Invoke-Detect -DetectInstallRoot $CliOldInstall -DetectDataRoot $CliOldData -DetectConfigRoot $CliConfig -DetectStatePath $S26State `
            -DetectOut (Join-Path $S26Root 'report.ini') -DetectCopilotJetBrainsConfig $S26Config `
            -DetectClaudeDesktopConfig (Join-Path $CliRoot 'no-claude-desktop\claude_desktop_config.json') -DetectPath "$S26Root;$env:Path"
        foreach ($Id in @('copilot-jetbrains', 'codex')) {
            Assert-ClientState $Row $Id 'Conflict' 'Scenario26'
            Assert-True $Row[$Id].Reason.Contains('the registry of the MCP clients cannot be read; left as-is') "Scenario26 - the detection of $Id says: $($Row[$Id].Reason)"
        }
        foreach ($Action in @('Install', 'Uninstall')) {
            $Selection = if ($Action -eq 'Install') { @{ CopilotJetBrains = $true } } else { @{} }
            $Warnings = @()
            $Said = & $Manager @S26Common @Selection -Action $Action -DataRoot $CliNewData -WarningVariable Warnings 6>&1 | Out-String
            Assert-True ((Test-Path -LiteralPath $S26State) -and [System.IO.File]::ReadAllText($S26State, [System.Text.Encoding]::UTF8) -ceq $Damaged) "Scenario26 - $Action changed a registry it cannot read: '$Damaged'."
            Assert-True ([System.IO.File]::ReadAllText($S26Config, [System.Text.Encoding]::UTF8) -ceq $S26Entry) "Scenario26 - $Action changed a client without knowing which entries are its own."
            Assert-True (($Warnings -join ' ').Contains($S26State) -and -not $Said.Contains('removed') -and -not $Said.Contains('complete')) "Scenario26 - $Action announces: $Said $($Warnings -join ' ')"
        }
    }
    $S26Refused = $false
    try { & $Manager @S26Common -Action Uninstall -DataRoot $CliOldData -Strict } catch { $S26Refused = $true }
    Assert-True $S26Refused 'Scenario26 - -Strict accepted a registry that cannot be read.'
    # The setup starts the uninstallation as a program: its exit code says that nothing stops the removal of the product.
    & (Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe') -NoProfile -ExecutionPolicy Bypass -File $Manager -InstallRoot $CliOldInstall `
        -Action Uninstall -DataRoot $CliOldData -ConfigRoot $CliConfig -StatePath $S26State -LogPath $S26Common.LogPath -BackupRoot $S26Common.BackupRoot | Out-Null
    Assert-True ($LASTEXITCODE -eq 0) "Scenario26 - the uninstallation fails with exit code $LASTEXITCODE."

    # The registry is replaced in one step: whoever has the previous one open still reads it whole.
    [System.IO.File]::WriteAllText($S26State, $S26Whole, [System.Text.UTF8Encoding]::new($false))
    $S26Share = [System.IO.FileShare]::ReadWrite -bor [System.IO.FileShare]::Delete
    $S26Reader = [System.IO.StreamReader]::new([System.IO.File]::Open($S26State, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Read, $S26Share))
    try {
        & $Manager @S26Common -CopilotJetBrains -DataRoot $CliNewData 6> $null
        Assert-True ($S26Reader.ReadToEnd() -ceq $S26Whole) 'Scenario26 - the registry was rewritten in place: a run stopped meanwhile would leave a part of it.'
    }
    finally { $S26Reader.Dispose() }
    Assert-True ((Read-Json -Path $S26State).clients[0].dataRoot -ceq $CliNewData -and -not (Test-Path -LiteralPath "$S26State.new")) 'Scenario26 - the registry was not replaced.'

    # A registry that cannot be replaced stays whole, and the copy written beside it goes away. So does the one a stopped run left.
    $S26Current = [System.IO.File]::ReadAllText($S26State, [System.Text.Encoding]::UTF8)
    $S26Reader = [System.IO.File]::Open($S26State, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Read, [System.IO.FileShare]::Read)
    $S26Refused = $false
    try { & $Manager @S26Common -CopilotJetBrains -DataRoot $CliOldData 6> $null }
    catch { $S26Refused = $true }
    finally { $S26Reader.Dispose() }
    Assert-True $S26Refused 'Scenario26 - a registry that could not be written is not said.'
    Assert-True ([System.IO.File]::ReadAllText($S26State, [System.Text.Encoding]::UTF8) -ceq $S26Current) 'Scenario26 - a registry in use was changed.'
    Assert-True (-not (Test-Path -LiteralPath "$S26State.new")) 'Scenario26 - the copy of a registry that could not be replaced was left.'
    [System.IO.File]::WriteAllText($S26State, $S26Whole, [System.Text.UTF8Encoding]::new($false))
    [System.IO.File]::WriteAllText($S26Config, $S26Entry, [System.Text.UTF8Encoding]::new($false))
    [System.IO.File]::WriteAllText("$S26State.new", '{', [System.Text.UTF8Encoding]::new($false))
    & $Manager @S26Common -Action Uninstall -DataRoot $CliOldData 6> $null
    Assert-True (-not (Test-Path -LiteralPath $S26State) -and -not (Test-Path -LiteralPath "$S26State.new")) 'Scenario26 - the uninstallation left a registry or its copy.'

    Write-Host 'M28 MCP client preflight verification: PASS' -ForegroundColor Green
    Write-Host 'scenarios=26 completed-json-kept=PASS registry-head=PASS unreadable-registry-kept=PASS states=NotDetected,Available,AlreadyManaged,NeedsRepair,Conflict shim-rejection=PASS stale-repair=PASS timeout-bound=PASS repair-cause=PASS registry-roots=PASS unobserved-client-kept=PASS cli-repair=PASS completed-entry-kept=PASS failed-repair-restored=PASS interrupted-repair=PASS setup-compares-values=PASS'
}
finally {
    $env:Path = $BasePath
    Remove-Item -LiteralPath $Root2 -Recurse -Force -ErrorAction SilentlyContinue
    $env:Path = $MachinePath
}
