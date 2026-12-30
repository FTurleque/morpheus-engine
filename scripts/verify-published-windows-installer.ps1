<#
.SYNOPSIS
Installs, uses and uninstalls the Windows installer GitHub published for a tag, on a machine without MORPHEUS.

.DESCRIPTION
The installer the gates exercise is one they build; this script runs the bytes a user downloads. It refuses the wrong
interpreter and a machine that has MORPHEUS before it downloads anything, and it runs nothing it has not checked against the
published checksum and the provenance attestation. The programs it launches receive neither a credential nor Java.

The setup lifecycle verification and the sample project are read from the tag, not from the working tree: an installer is
judged by the verification of its own revision. published-installer-trial.yml runs this script once for each PowerShell; the
page is docs/developer/specifications/published-installer-trial.md.

It writes into the profile of the machine, at the default locations. The record, written on failure too, and the logs of the
installer go to validation-output/published-installer-trial.

.EXAMPLE
scripts\verify-published-windows-installer.ps1 -Tag v1.2.6 -ExpectedEdition Core
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string] $Tag,
    [Parameter(Mandatory = $true)][ValidateSet('Core', 'Desktop')][string] $ExpectedEdition,
    [string] $Repository = (Split-Path -Parent $PSScriptRoot),

    # For the tests of this script: the first two are given together or not at all, the third only with them. With them the
    # script launches one installer only, the double of its tests: they do not lead to a real one on a machine that has
    # MORPHEUS.
    [string] $UninstallRegistryKey = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{4D0DC052-2FD6-49F5-88F4-E32C9B1EB67A}_is1',
    [string] $ProfileRoot = [Environment]::GetFolderPath('LocalApplicationData'),
    [string] $TestTimeLimits = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$KeyIsGiven = $PSBoundParameters.ContainsKey('UninstallRegistryKey')
$ProfileIsGiven = $PSBoundParameters.ContainsKey('ProfileRoot')
$TestLocations = $KeyIsGiven -or $ProfileIsGiven -or $TestTimeLimits -ne ''
$TestDouble = 'MORPHEUS trial double'
$LifecycleSource = 'scripts/verify-windows-setup-lifecycle.ps1'
$SampleSource = 'experiments/m0/fixtures/openspec-basic'

# In seconds, for each start of a program of that kind, each answer of the MCP server and each removal. Their sum over one
# trial is written in the record, and stays under the time limit of the job: a blocked program is stopped and reported by
# this script, not cut off by GitHub without a record.
$TimeLimits = @{
    'git' = 60; 'gh' = 90; 'attestation' = 90; 'download' = 240; 'lifecycle' = 720; 'setup' = 240; 'morpheus' = 90; 'mcp' = 90
    'mcp-end' = 30; 'uninstall' = 240; 'removal' = 30
}
$GrantedSeconds = 0

$RecordDirectory = Join-Path $Repository 'validation-output\published-installer-trial'
$RecordPath = Join-Path $RecordDirectory 'published-installer-trial.txt'
$Record = New-Object System.Collections.Generic.List[string]
$Work = Join-Path ([System.IO.Path]::GetTempPath()) ('morpheus-trial-' + [Guid]::NewGuid().ToString('n'))
$SavedEnvironment = @{}
$GitHubCredentials = @{}
$InstallerStarted = $false

function Add-Record([string] $Name, [string] $Value) {
    $Line = $Name.PadRight(20) + $Value
    $Record.Add($Line)
    Write-Host $Line
}

function Assert-True([bool] $Condition, [string] $Message) {
    if (-not $Condition) { throw $Message }
}

function Get-TimeLimit([string] $Name) {
    $script:GrantedSeconds += $TimeLimits[$Name]
    return $TimeLimits[$Name]
}

function Stop-ProcessTree([System.Diagnostics.Process] $Process) {
    if ($Process.HasExited) { return }
    & (Join-Path ([Environment]::SystemDirectory) 'taskkill.exe') '/PID' ([string]$Process.Id) '/T' '/F' | Out-Null
    [void]$Process.WaitForExit(10000)
}

function New-StartInfo([string] $File, [string] $Arguments, [string] $Directory) {
    $StartInfo = New-Object System.Diagnostics.ProcessStartInfo
    $StartInfo.FileName = $File
    $StartInfo.Arguments = $Arguments
    $StartInfo.WorkingDirectory = $Directory
    $StartInfo.UseShellExecute = $false
    return $StartInfo
}

# Without -Capture the program writes where this script does: a Setup leaves programs behind it that would hold a pipe open.
function Invoke-Program([string] $File, [string] $Arguments, [string] $Limit, [switch] $Capture, [string] $Directory = $Work, [hashtable] $Environment = @{}) {
    $Seconds = Get-TimeLimit $Limit
    $StartInfo = New-StartInfo $File $Arguments $Directory
    foreach ($Name in $Environment.Keys) { $StartInfo.EnvironmentVariables[$Name] = $Environment[$Name] }
    $StartInfo.RedirectStandardOutput = $Capture
    $StartInfo.RedirectStandardError = $Capture
    $Process = [System.Diagnostics.Process]::Start($StartInfo)
    try {
        if ($Capture) {
            $Output = $Process.StandardOutput.ReadToEndAsync()
            $ErrorOutput = $Process.StandardError.ReadToEndAsync()
        }
        if (-not $Process.WaitForExit($Seconds * 1000)) {
            throw "$(Split-Path -Leaf $File) did not end within $Seconds seconds"
        }
        $Text = ''
        $Diagnostics = ''
        if ($Capture) {
            if (-not ($Output.Wait(10000) -and $ErrorOutput.Wait(10000))) { throw "$(Split-Path -Leaf $File) ended and left its output open" }
            $Text = $Output.Result.Trim()
            $Diagnostics = $ErrorOutput.Result.Trim()
        }
        return [pscustomobject]@{ ExitCode = $Process.ExitCode; Text = $Text; Diagnostics = $Diagnostics }
    }
    finally {
        Stop-ProcessTree $Process
        $Process.Dispose()
    }
}

function Invoke-Git([string] $Arguments, [string] $Failure) {
    $Run = Invoke-Program $Git $Arguments 'git' -Capture -Directory $Repository
    Assert-True ($Run.ExitCode -eq 0) $Failure
    return $Run.Text
}

# The only program that receives the token of the run.
function Invoke-GitHub([string] $Arguments, [string] $Failure, [string] $Limit = 'gh') {
    $Run = Invoke-Program $GitHubCli $Arguments $Limit -Capture -Directory $Repository -Environment $GitHubCredentials
    Assert-True ($Run.ExitCode -eq 0) "$Failure (gh exit code $($Run.ExitCode)): $($Run.Diagnostics)"
    return $Run.Text
}

function Get-SetupSum {
    return (Get-FileHash -LiteralPath $SetupPath -Algorithm SHA256).Hash.ToLowerInvariant()
}

# What runs is what was verified: the file is read again just before each launch.
function Assert-VerifiedSetup {
    $Now = Get-SetupSum
    Assert-True ($Now -ceq $Actual) "$SetupName changed since it was verified: verified=$Actual now=$Now"
}

function Invoke-Morpheus([string] $Arguments) {
    $Run = Invoke-Program $MorpheusExe $Arguments 'morpheus' -Capture
    Assert-True ($Run.ExitCode -eq 0) "morpheus $Arguments failed with exit code $($Run.ExitCode): $($Run.Text) $($Run.Diagnostics)"
    return $Run.Text
}

function Read-Value([string] $Text, [string] $Name) {
    $Match = [regex]::Match($Text, '(?m)^' + $Name + '=(.+?)\r?$')
    Assert-True $Match.Success "no '$Name=' line in: $Text"
    return $Match.Groups[1].Value
}

function Send-Message([System.Diagnostics.Process] $Server, [string] $Message) {
    $Bytes = (New-Object System.Text.UTF8Encoding($false)).GetBytes($Message + "`n")
    $Server.StandardInput.BaseStream.Write($Bytes, 0, $Bytes.Length)
    $Server.StandardInput.BaseStream.Flush()
}

function Read-Answer([System.Diagnostics.Process] $Server, [int] $Id) {
    $Seconds = Get-TimeLimit 'mcp'
    $Deadline = [DateTime]::UtcNow.AddSeconds($Seconds)
    while ($true) {
        $Read = $Server.StandardOutput.ReadLineAsync()
        $Left = [Math]::Max(0, [int]($Deadline - [DateTime]::UtcNow).TotalMilliseconds)
        Assert-True $Read.Wait($Left) "the MCP server did not answer request $Id within $Seconds seconds"
        Assert-True ($null -ne $Read.Result) "the MCP server ended before it answered request $Id"
        $Answer = $Read.Result | ConvertFrom-Json
        if ($Answer.PSObject.Properties['id'] -and $Answer.id -eq $Id) { return $Read.Result }
    }
}

function Find-RequirementByMcp([string] $ProjectId) {
    $StartInfo = New-StartInfo $MorpheusExe 'mcp --stdio' $Work
    $StartInfo.CreateNoWindow = $true
    $StartInfo.RedirectStandardInput = $true
    $StartInfo.RedirectStandardOutput = $true
    $StartInfo.RedirectStandardError = $true
    $StartInfo.StandardOutputEncoding = New-Object System.Text.UTF8Encoding($false)
    # .NET Framework opens the input of a program with the encoding of the console, and writes its byte order mark at once: with
    # code page 65001, the server would receive three bytes before the first message.
    $ConsoleEncoding = [Console]::InputEncoding
    $HasMark = $ConsoleEncoding.GetPreamble().Length -gt 0
    try {
        if ($HasMark) { [Console]::InputEncoding = New-Object System.Text.UTF8Encoding($false) }
        $Server = [System.Diagnostics.Process]::Start($StartInfo)
    }
    finally {
        if ($HasMark) { [Console]::InputEncoding = $ConsoleEncoding }
    }
    try {
        $Diagnostics = $Server.StandardError.ReadToEndAsync()
        Send-Message $Server ('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",' +
            '"capabilities":{},"clientInfo":{"name":"published-installer-trial","version":"1"}}}')
        [void](Read-Answer $Server 1)
        Send-Message $Server '{"jsonrpc":"2.0","method":"notifications/initialized"}'
        Send-Message $Server ('{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"find_requirements",' +
            '"arguments":{"projectId":"' + $ProjectId + '"}}}')
        $Answer = Read-Answer $Server 2
        $Server.StandardInput.Close()
        $Seconds = Get-TimeLimit 'mcp-end'
        Assert-True $Server.WaitForExit($Seconds * 1000) "the MCP server had not ended $Seconds seconds after the end of its input"
        Assert-True ($Server.ExitCode -eq 0) "the MCP server ended with exit code $($Server.ExitCode) after its answers"
        return $Answer
    }
    catch {
        Stop-ProcessTree $Server
        if ($Diagnostics.Wait(5000)) { Write-Host "--- what the MCP server wrote on its error output"; Write-Host $Diagnostics.Result }
        throw
    }
    finally {
        Stop-ProcessTree $Server
        $Server.Dispose()
    }
}

# The database and the files SQLite keeps beside it.
function Get-DatabaseState([string] $Database) {
    Assert-True (Test-Path -LiteralPath $Database -PathType Leaf) "the database does not exist: $Database"
    $Name = Split-Path -Leaf $Database
    return @(Get-ChildItem -LiteralPath (Split-Path -Parent $Database) -File -Force |
            Where-Object { $_.Name.StartsWith($Name, [StringComparison]::OrdinalIgnoreCase) } | Sort-Object -Property Name |
            ForEach-Object { "$($_.Name)=$((Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())" }) -join ' '
}

# The uninstaller removes its own files last, from a copy of itself that ends after it.
function Assert-Removed([string] $Path, [string] $What) {
    $Deadline = [DateTime]::UtcNow.AddSeconds((Get-TimeLimit 'removal'))
    while ((Test-Path -LiteralPath $Path) -and [DateTime]::UtcNow -lt $Deadline) { Start-Sleep -Milliseconds 500 }
    Assert-True (-not (Test-Path -LiteralPath $Path)) "the $What still exists after the uninstallation: $Path"
}

function Assert-UnderProfile([string] $Path, [string] $What) {
    $Root = [System.IO.Path]::GetFullPath($ProfileRoot).TrimEnd('\') + '\'
    Assert-True ([System.IO.Path]::GetFullPath($Path).StartsWith($Root, [StringComparison]::OrdinalIgnoreCase)) (
        "the $What is $Path, not under $Root, where the default locations of the installer are")
}

# What an ordinary user has not: the credentials of the run, and a Java that would hide a missing embedded runtime.
function Remove-CredentialsAndJava {
    foreach ($Name in @('GH_TOKEN', 'GITHUB_TOKEN')) {
        if (Test-Path -LiteralPath "Env:$Name") { $GitHubCredentials[$Name] = [Environment]::GetEnvironmentVariable($Name) }
    }
    foreach ($Name in @([Environment]::GetEnvironmentVariables().Keys)) {
        if ($Name -match 'TOKEN|SECRET|PASSWORD|CREDENTIAL|API_KEY' -or $Name -match '^_?(JAVA|JDK|JRE)_' -or $Name -eq 'CLASSPATH') {
            $SavedEnvironment[$Name] = [Environment]::GetEnvironmentVariable($Name)
            Remove-Item -LiteralPath "Env:$Name"
        }
    }
    $Entries = @($env:PATH -split ';' | Where-Object { $_.Trim(' "') -ne '' } | Where-Object {
            $Directory = $_.Trim(' "')
            @('java.exe', 'javaw.exe', 'javac.exe' | Where-Object { Test-Path -LiteralPath (Join-Path $Directory $_) -ErrorAction SilentlyContinue }).Count -eq 0
        })
    $SavedEnvironment['PATH'] = $env:PATH
    $env:PATH = $Entries -join ';'
    Assert-True ($null -eq (Get-Command 'java' -CommandType Application -ErrorAction SilentlyContinue)) 'a java command is still on the PATH'
}

function Show-InstallerLogs {
    foreach ($Log in @(Get-ChildItem -LiteralPath $RecordDirectory -Filter '*.log' -File | Sort-Object -Property Name)) {
        Write-Host "--- last lines of $($Log.Name)"
        Get-Content -LiteralPath $Log.FullName -Tail 40 | ForEach-Object { Write-Host $_ }
    }
}

New-Item -ItemType Directory -Force -Path $RecordDirectory | Out-Null
Get-ChildItem -LiteralPath $RecordDirectory -File | Where-Object { $_.Extension -eq '.log' -or $_.FullName -eq $RecordPath } | Remove-Item -Force

$ExitCode = 1
try {
    # --- Refusals: nothing has been downloaded or started ------------------------------------------------------------------
    Assert-True ($env:OS -eq 'Windows_NT') 'the published Windows installer is tried on Windows'
    Assert-True ($Tag -cmatch '\Av([0-9]+\.[0-9]+\.[0-9]+)\z') "the tag must have the form vX.Y.Z: $Tag"
    $Version = $Matches[1]
    Add-Record 'tag' $Tag
    $Edition = [string]$PSVersionTable.PSEdition
    Add-Record 'powershell' "$Edition $($PSVersionTable.PSVersion)"
    Add-Record 'windows' ([Environment]::OSVersion.VersionString)
    $Principal = New-Object System.Security.Principal.WindowsPrincipal([System.Security.Principal.WindowsIdentity]::GetCurrent())
    $Runner = if ($env:RUNNER_ENVIRONMENT) { "$env:RUNNER_ENVIRONMENT runner, run $env:GITHUB_RUN_ID" } else { 'not a runner' }
    Add-Record 'machine' "$Runner, administrator=$($Principal.IsInRole([System.Security.Principal.WindowsBuiltInRole]::Administrator))"
    Assert-True ($Edition -ceq $ExpectedEdition) "expected PowerShell edition $ExpectedEdition, this session is $Edition $($PSVersionTable.PSVersion)"

    if ($TestLocations) {
        Add-Record 'locations' 'test locations: this record qualifies no release'
        Assert-True ($KeyIsGiven -and $ProfileIsGiven) '-UninstallRegistryKey and -ProfileRoot are given together, and -TestTimeLimits with them only'
        Assert-True ($UninstallRegistryKey -match '\AHKCU:\\Software\\[A-Za-z0-9 -]+\z') "not a test location: $UninstallRegistryKey"
        foreach ($Limit in @($TestTimeLimits -split ',' | Where-Object { $_ -ne '' })) {
            Assert-True ($Limit -match '\A([a-z-]+)=([0-9]{1,4})\z' -and $TimeLimits.ContainsKey($Matches[1])) "not a time limit: $Limit"
            $TimeLimits[$Matches[1]] = [int]$Matches[2]
        }
    }
    Assert-True (-not (Test-Path -LiteralPath $UninstallRegistryKey)) "MORPHEUS is already registered on this machine: $UninstallRegistryKey"
    foreach ($Name in @('MORPHEUS', 'Programs\MORPHEUS')) {
        $Directory = Join-Path $ProfileRoot $Name
        Assert-True (-not (Test-Path -LiteralPath $Directory)) "this profile already holds a directory of MORPHEUS: $Directory"
    }
    $Settings = @([Environment]::GetEnvironmentVariables().Keys | Where-Object { $_ -like 'MORPHEUS_*' } | Sort-Object)
    Assert-True ($Settings.Count -eq 0) "these variables change where MORPHEUS keeps its data: $($Settings -join ', ')"

    $Tools = @{}
    foreach ($Tool in @('gh', 'git')) {
        $Found = @(Get-Command $Tool -CommandType Application -ErrorAction SilentlyContinue)
        Assert-True ($Found.Count -gt 0) "required tool not found: $Tool"
        $Tools[$Tool] = $Found[0].Source
    }
    $GitHubCli = $Tools['gh']
    $Git = $Tools['git']
    Remove-CredentialsAndJava
    $TagCommit = Invoke-Git "rev-parse --verify --quiet `"refs/tags/$Tag^{commit}`"" "this repository does not have the tag $Tag; run git fetch --tags"
    Add-Record 'tag commit' $TagCommit
    Add-Record 'script commit' (Invoke-Git 'rev-parse HEAD' 'the commit of this repository was not read')

    # --- What the tag provides to judge its installer ----------------------------------------------------------------------
    New-Item -ItemType Directory -Path $Work | Out-Null
    $Archive = Join-Path $Work 'tagged.zip'
    [void](Invoke-Git "archive --format=zip `"--output=$Archive`" refs/tags/$Tag $LifecycleSource $SampleSource" "the tag $Tag does not hold $LifecycleSource and $SampleSource")
    $Tagged = Join-Path $Work 'tagged'
    Expand-Archive -LiteralPath $Archive -DestinationPath $Tagged
    $Lifecycle = Join-Path $Tagged $LifecycleSource
    $Workspace = Join-Path $Tagged $SampleSource
    $ExpectedRequirement = $null
    foreach ($Specification in @(Get-ChildItem -LiteralPath (Join-Path $Workspace 'openspec\specs') -Recurse -File -Filter 'spec.md' | Sort-Object -Property FullName)) {
        $Title = [regex]::Match([System.IO.File]::ReadAllText($Specification.FullName), '(?m)^### Requirement: (.+?)\s*$')
        if ($Title.Success -and $null -eq $ExpectedRequirement) { $ExpectedRequirement = $Title.Groups[1].Value }
    }
    Assert-True ($null -ne $ExpectedRequirement) "the sample project of $Tag states no requirement"

    # --- Download and verification: nothing downloaded has been started ----------------------------------------------------
    $SetupName = "MORPHEUS-$Version-windows-x64-setup.exe"
    $Slug = Invoke-GitHub 'repo view --json nameWithOwner --jq .nameWithOwner' 'the GitHub repository was not resolved'
    $Release = Invoke-GitHub "release view $Tag --repo $Slug --json tagName,isDraft" "the release $Tag was not read" | ConvertFrom-Json
    Assert-True ($Release.tagName -ceq $Tag) "GitHub answered the release $($Release.tagName), not $Tag"
    Assert-True (-not $Release.isDraft) "the release $Tag is not published: it is a draft"
    $Assets = Join-Path $Work 'assets'
    New-Item -ItemType Directory -Path $Assets | Out-Null
    [void](Invoke-GitHub "release download $Tag --repo $Slug --dir `"$Assets`" --pattern $SetupName --pattern $SetupName.sha256" "the installer of $Tag was not downloaded" 'download')
    $SetupPath = Join-Path $Assets $SetupName
    foreach ($Name in @($SetupName, "$SetupName.sha256")) {
        Assert-True (Test-Path -LiteralPath (Join-Path $Assets $Name) -PathType Leaf) "the release $Tag does not publish $Name"
    }
    Add-Record 'installer' $SetupName
    $Actual = Get-SetupSum
    Add-Record 'sha256' $Actual
    $Checksum = [regex]::Match([System.IO.File]::ReadAllText("$SetupPath.sha256"), '\A\s*([0-9A-Fa-f]{64})(\s|\z)')
    Assert-True $Checksum.Success "$SetupName.sha256 holds no SHA-256"
    $Published = $Checksum.Groups[1].Value.ToLowerInvariant()
    Assert-True ($Published -ceq $Actual) "checksum mismatch for ${SetupName}: published=$Published actual=$Actual"
    Add-Record 'step' 'checksum=PASS'
    # Any workflow of the repository can attest a file: this one comes from the release workflow, run on this tag and commit.
    [void](Invoke-GitHub ("attestation verify `"$SetupPath`" --repo $Slug --signer-workflow $Slug/.github/workflows/release.yml " +
            "--source-ref refs/tags/$Tag --source-digest $TagCommit") "the provenance attestation did not verify for $SetupName at $Tag, $TagCommit" 'attestation')
    Add-Record 'step' 'attestation=PASS'

    if ($TestLocations) {
        $Product = [System.Diagnostics.FileVersionInfo]::GetVersionInfo($SetupPath).ProductName
        Assert-True ($Product -ceq $TestDouble) "with test locations the only program launched is '$TestDouble', and this one is '$Product'"
    }

    # --- The setup lifecycle, as the tag verifies it, under this interpreter -----------------------------------------------
    $InstallerStarted = $true
    $Interpreter = [System.Diagnostics.Process]::GetCurrentProcess().MainModule.FileName
    Assert-VerifiedSetup
    $Run = Invoke-Program $Interpreter ('-NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "' + $Lifecycle +
        '" -SetupExePath "' + $SetupPath + '"') 'lifecycle'
    Assert-True ($Run.ExitCode -eq 0) "the setup lifecycle verification of the tag failed with exit code $($Run.ExitCode)"
    Assert-True (-not (Test-Path -LiteralPath $UninstallRegistryKey)) "the setup lifecycle verification left MORPHEUS registered: $UninstallRegistryKey"
    Add-Record 'step' 'lifecycle=PASS'

    # --- A real use, at the default locations ------------------------------------------------------------------------------
    Assert-VerifiedSetup
    $Silent = '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART'
    $Run = Invoke-Program $SetupPath "$Silent /CURRENTUSER /TASKS= /MORPHEUSMCPCLIENTS= /LOG=`"$(Join-Path $RecordDirectory 'setup.log')`"" 'setup'
    Assert-True ($Run.ExitCode -eq 0) "the installer failed with exit code $($Run.ExitCode)"
    Assert-True (Test-Path -LiteralPath $UninstallRegistryKey) "the installer did not register MORPHEUS: $UninstallRegistryKey"
    $Program = [string](Get-Item -LiteralPath $UninstallRegistryKey).GetValue('InstallLocation', '')
    Assert-True ($Program -ne '') 'the registration of MORPHEUS does not say where it is installed'
    Assert-UnderProfile $Program 'program directory'
    $MorpheusExe = Join-Path $Program 'morpheus.exe'
    $Uninstaller = Join-Path $Program 'unins000.exe'
    foreach ($File in @($MorpheusExe, $Uninstaller)) { Assert-True (Test-Path -LiteralPath $File -PathType Leaf) "the installer did not place $File" }
    Add-Record 'step' 'installation=PASS'

    $Installed = Invoke-Morpheus '--version'
    Assert-True ($Installed -ceq "MORPHEUS $Version") "the installed version is '$Installed', the tag $Tag is 'MORPHEUS $Version'"
    Add-Record 'step' 'version=PASS'

    $Database = Read-Value (Invoke-Morpheus 'paths') 'database'
    Assert-UnderProfile $Database 'database'
    $ProjectId = [Guid]::Parse((Read-Value (Invoke-Morpheus "projects add --workspace `"$Workspace`"") 'projectId')).ToString()
    [void](Invoke-Morpheus "sync --project $ProjectId")
    Add-Record 'step' 'synchronization=PASS'

    $Answer = Find-RequirementByMcp $ProjectId
    $Parsed = $Answer | ConvertFrom-Json
    $Succeeded = $Parsed.PSObject.Properties['result'] -and -not ($Parsed.result.PSObject.Properties['isError'] -and $Parsed.result.isError)
    Assert-True ($Succeeded -and $Answer.Contains($ExpectedRequirement)) "the MCP server did not answer the requirement '$ExpectedRequirement' of the sample project: $Answer"
    Add-Record 'step' 'mcp=PASS'

    $Before = Get-DatabaseState $Database
    $Run = Invoke-Program $Uninstaller "$Silent /LOG=`"$(Join-Path $RecordDirectory 'uninstall.log')`"" 'uninstall'
    Assert-True ($Run.ExitCode -eq 0) "the uninstaller failed with exit code $($Run.ExitCode)"
    Assert-Removed $Program 'program directory'
    Assert-Removed $UninstallRegistryKey 'uninstall registration'
    Add-Record 'step' 'uninstallation=PASS'
    $After = Get-DatabaseState $Database
    Assert-True ($After -ceq $Before) "the uninstaller changed the database: before $Before, after $After"
    Add-Record 'database' $After
    Add-Record 'step' 'database=PASS'

    Add-Record 'time limits' "$GrantedSeconds seconds given"
    Add-Record 'result' 'PASS'
    Write-Host "PUBLISHED INSTALLER TRIAL PASS: $Tag"
    $ExitCode = 0
}
catch {
    Add-Record 'time limits' "$GrantedSeconds seconds given"
    Add-Record 'failure' $_.Exception.Message
    Add-Record 'result' 'FAIL'
}
finally {
    foreach ($Name in $SavedEnvironment.Keys) { [Environment]::SetEnvironmentVariable($Name, $SavedEnvironment[$Name]) }
    [System.IO.File]::WriteAllLines($RecordPath, $Record, (New-Object System.Text.UTF8Encoding($false)))
    if ($InstallerStarted) {
        $InstallLog = Join-Path $ProfileRoot 'MORPHEUS\install.log'
        if (Test-Path -LiteralPath $InstallLog -PathType Leaf) { Copy-Item -LiteralPath $InstallLog -Destination $RecordDirectory }
        if ($ExitCode -ne 0) { Show-InstallerLogs }
    }
    Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue
}
exit $ExitCode
