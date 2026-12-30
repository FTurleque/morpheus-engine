[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $InstallRoot,

    [switch] $CopilotJetBrains,
    [switch] $CopilotCli,
    [switch] $ClaudeCode,
    [switch] $ClaudeDesktop,
    [switch] $Codex,

    [string] $DataRoot = '',
    [string] $ConfigRoot = '',
    [string] $StatePath = '',
    [string] $LogPath = '',
    [string] $BackupRoot = '',
    [string] $ClaudeDesktopConfigPath = '',
    [string] $CopilotJetBrainsConfigPath = '',

    # Where to write, for each selected client, whether it carries the requested values: the INI report of the finish page.
    [string] $ResultPath = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

# Started from a PowerShell 7 terminal, Windows PowerShell inherits that edition's module path and would load modules
# it cannot run (Expand-Archive, Get-FileHash): the modules of the running edition come first.
$env:PSModulePath = (Join-Path $PSHOME 'Modules') + ';' + $env:PSModulePath

$Manager = Join-Path $PSScriptRoot 'configure-mcp-clients.ps1'
if (-not (Test-Path -LiteralPath $Manager -PathType Leaf)) {
    throw "MORPHEUS MCP client integration manager not found: $Manager"
}

$Parameters = @{ InstallRoot = $InstallRoot }
if (-not [string]::IsNullOrWhiteSpace($DataRoot)) { $Parameters['DataRoot'] = $DataRoot }
if (-not [string]::IsNullOrWhiteSpace($ConfigRoot)) { $Parameters['ConfigRoot'] = $ConfigRoot }
if (-not [string]::IsNullOrWhiteSpace($StatePath)) { $Parameters['StatePath'] = $StatePath }
if (-not [string]::IsNullOrWhiteSpace($LogPath)) { $Parameters['LogPath'] = $LogPath }
if (-not [string]::IsNullOrWhiteSpace($BackupRoot)) { $Parameters['BackupRoot'] = $BackupRoot }
if (-not [string]::IsNullOrWhiteSpace($ClaudeDesktopConfigPath)) { $Parameters['ClaudeDesktopConfigPath'] = $ClaudeDesktopConfigPath }
if (-not [string]::IsNullOrWhiteSpace($CopilotJetBrainsConfigPath)) { $Parameters['CopilotJetBrainsConfigPath'] = $CopilotJetBrainsConfigPath }
if ($CopilotJetBrains) { $Parameters['CopilotJetBrains'] = $true }
if ($CopilotCli) { $Parameters['CopilotCli'] = $true }
if ($ClaudeCode) { $Parameters['ClaudeCode'] = $true }
if ($ClaudeDesktop) { $Parameters['ClaudeDesktop'] = $true }
if ($Codex) { $Parameters['Codex'] = $true }

$ManagerFailure = ''
$Outcomes = @{}
try { & $Manager @Parameters -PassThru | ForEach-Object { $Outcomes[[string]$_.Id] = [string]$_.Outcome } }
catch { $ManagerFailure = $_.Exception.Message }

$Selected = @()
if ($CopilotJetBrains) { $Selected += 'copilot-jetbrains' }
if ($CopilotCli) { $Selected += 'copilot-cli' }
if ($ClaudeCode) { $Selected += 'claude-code' }
if ($ClaudeDesktop) { $Selected += 'claude-desktop' }
if ($Codex) { $Selected += 'codex' }
if ($Selected.Count -eq 0) {
    if ($ManagerFailure -ne '') { throw $ManagerFailure }
    return
}

# A client is configured when this run found the requested values in it, and when the registry says the same. The registry alone
# proves nothing: it can describe an entry the user has removed since. The defaults are those of the manager.
$MorpheusData = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'MORPHEUS'
$VerificationStatePath = if ([string]::IsNullOrWhiteSpace($StatePath)) { Join-Path $MorpheusData 'mcp-client-integrations.json' } else { $StatePath }
$VerificationLogPath = if ([string]::IsNullOrWhiteSpace($LogPath)) { Join-Path $MorpheusData 'mcp-clients.log' } else { $LogPath }
$RequestedCommand = Join-Path ([System.IO.Path]::GetFullPath($InstallRoot)) 'morpheus.exe'
$RequestedData = [System.IO.Path]::GetFullPath($(if ([string]::IsNullOrWhiteSpace($DataRoot)) { Join-Path $MorpheusData 'data' } else { $DataRoot }))
$RequestedConfig = [System.IO.Path]::GetFullPath($(if ([string]::IsNullOrWhiteSpace($ConfigRoot)) { Join-Path $MorpheusData 'config' } else { $ConfigRoot }))

$Recorded = @()
$RegistryUnread = $false
if (Test-Path -LiteralPath $VerificationStatePath -PathType Leaf) {
    try {
        $State = [System.IO.File]::ReadAllText($VerificationStatePath, [System.Text.Encoding]::UTF8) | ConvertFrom-Json
        $Recorded = @($State.clients)
    }
    catch { $RegistryUnread = $true }
}

function Get-RecordedField([object] $Entry, [string] $Name) {
    $Property = $Entry.PSObject.Properties[$Name]
    if ($null -eq $Property) { return '' }
    return [string]$Property.Value
}

# '' when the client carries the requested values, otherwise what is known of it: 'registry' (the registry cannot be read),
# 'unverified' (this run could not examine the client), 'absent' (no entry of MORPHEUS), 'command' and 'roots' (what is outdated
# in the entry it keeps), 'modified' (it keeps an entry its user changed), 'hidden' (it accepted the entry of MORPHEUS and does not
# show its values).
function Get-ClientGap([string] $Id) {
    if ($RegistryUnread) { return 'registry' }
    $Outcome = if ($Outcomes.ContainsKey($Id)) { $Outcomes[$Id] } else { 'unverified' }
    if ($Outcome -notin @('current', 'kept')) { return $Outcome }
    $Entry = $Recorded | Where-Object { $null -ne $_ -and (Get-RecordedField $_ 'id') -eq $Id } | Select-Object -First 1
    if ($null -eq $Entry) { return 'absent' }
    $Gaps = @()
    if (-not (Get-RecordedField $Entry 'command').Equals($RequestedCommand, [StringComparison]::OrdinalIgnoreCase)) { $Gaps += 'command' }
    if (-not (Get-RecordedField $Entry 'dataRoot').Equals($RequestedData, [StringComparison]::OrdinalIgnoreCase) -or
            -not (Get-RecordedField $Entry 'configRoot').Equals($RequestedConfig, [StringComparison]::OrdinalIgnoreCase)) { $Gaps += 'roots' }
    if ($Gaps.Count -eq 0 -and $Outcome -ne 'current') { return 'modified' }
    return $Gaps -join ','
}

$Report = New-Object System.Text.StringBuilder
$NotCurrent = @()
$Hidden = @()
foreach ($Id in $Selected) {
    $Gap = Get-ClientGap $Id
    # Nothing failed, and nothing proves the values: it is said, and is no reason to fail.
    if ($Gap -eq 'hidden') { $Hidden += $Id }
    elseif ($Gap -ne '') {
        $NotCurrent += "$Id ($Gap)"
        $Line = '{0} NOT-CURRENT client={1} changed={2}' -f ([DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')), $Id, $Gap
        Add-Content -LiteralPath $VerificationLogPath -Value $Line -Encoding UTF8 -ErrorAction SilentlyContinue
    }
    [void]$Report.AppendLine("[$Id]").AppendLine("Configured=$(if ($Gap -eq '') { '1' } else { '0' })").AppendLine("Reason=$Gap")
}
# UTF-16, as the reports of the manager: the one form the INI functions of Windows read whole.
if (-not [string]::IsNullOrWhiteSpace($ResultPath)) {
    [System.IO.File]::WriteAllText($ResultPath, $Report.ToString(), [System.Text.Encoding]::Unicode)
}

if ($NotCurrent.Count -gt 0) {
    throw "One or more selected MORPHEUS MCP client integrations were not configured: $($NotCurrent -join ', '). $ManagerFailure See $VerificationLogPath"
}
if ($ManagerFailure -ne '') { throw $ManagerFailure }

if ($Hidden.Count -gt 0) { Write-Host "Entry in place, which the client does not show whole: $($Hidden -join ', ')" }
Write-Host "MORPHEUS setup MCP client selection SUCCESS: $($Selected -join ', ')" -ForegroundColor Green
