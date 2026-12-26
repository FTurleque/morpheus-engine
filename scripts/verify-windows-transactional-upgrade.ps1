[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

if ($env:OS -ne 'Windows_NT') {
    throw 'MORPHEUS transactional upgrade verification must run on Windows.'
}

$RepoRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$Engine = Join-Path $RepoRoot 'distribution\windows\update-installation.ps1'
if (-not (Test-Path -LiteralPath $Engine -PathType Leaf)) {
    throw "Transactional installation engine not found: $Engine"
}

function Assert-True([bool] $Condition, [string] $Message) {
    if (-not $Condition) { throw $Message }
}

function New-Payload([string] $Directory, [hashtable] $Files) {
    if (Test-Path -LiteralPath $Directory) { Remove-Item -LiteralPath $Directory -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $Directory | Out-Null
    foreach ($RelativePath in $Files.Keys) {
        $Target = Join-Path $Directory $RelativePath
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Target) | Out-Null
        Set-Content -LiteralPath $Target -Value ([string]$Files[$RelativePath]) -Encoding ascii -NoNewline
    }
}

function New-PayloadZip([string] $StagingSource, [string] $ZipPath) {
    if (Test-Path -LiteralPath $ZipPath) { Remove-Item -LiteralPath $ZipPath -Force }
    Compress-Archive -Path (Join-Path $StagingSource '*') -DestinationPath $ZipPath -CompressionLevel Fastest
}

function Assert-Content([string] $Path, [string] $Expected, [string] $Message) {
    Assert-True (Test-Path -LiteralPath $Path -PathType Leaf) "$Message Missing: $Path"
    Assert-True ((Get-Content -Raw -LiteralPath $Path) -eq $Expected) "$Message Changed: $Path"
}

function Assert-Refused([string] $InstallRoot, [string] $PayloadZip, [string] $Message, [switch] $CloseHeldPrograms) {
    $Refused = $false
    try { & $Engine -InstallRoot $InstallRoot -PayloadZip $PayloadZip -Version '9.9.9' -ReleaseWaitSeconds 1 -CloseHeldPrograms:$CloseHeldPrograms }
    catch { $Refused = $true }
    Assert-True $Refused $Message
}

function Wait-ForFile([string] $Path) {
    $Deadline = [DateTime]::UtcNow.AddSeconds(60)
    while (-not (Test-Path -LiteralPath $Path)) {
        Assert-True ([DateTime]::UtcNow -lt $Deadline) "Test setup never produced $Path"
        Start-Sleep -Milliseconds 100
    }
}

function Set-Journal([string] $InstallRoot, [string] $Json) {
    Set-Content -LiteralPath (Join-Path $InstallRoot '.install-journal.json') -Value $Json -Encoding ascii
}

# Stands in for the packaged launcher ('server': holds a file of its installation, as a running JVM does) and for an AI
# client ('client': starts servers, and starts them again when asked to). Both end when the stop file appears. Each version
# of the launcher is a real program that says which build it is: a client starts whatever is in place, and Windows opens a
# window for a file that is not one.
$StandInSource = @'
using System;
using System.Diagnostics;
using System.IO;
using System.Threading;

static class StandIn {
    const string Build = "@BUILD@";

    static void Main(string[] args) {
        string stop = args[1];
        DateTime end = DateTime.UtcNow.AddMinutes(10);
        if (args[0] == "server") {
            string held = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "app", "held.txt");
            using (File.Open(held, FileMode.Open, FileAccess.Read, FileShare.Read)) {
                File.AppendAllText(args[2] + "." + Process.GetCurrentProcess().Id, Build);
                while (!File.Exists(stop) && DateTime.UtcNow < end) Thread.Sleep(50);
            }
            return;
        }
        string executable = args[3];
        bool restarts = args[4] == "restarts";
        Process[] servers = new Process[int.Parse(args[5])];
        while (!File.Exists(stop) && DateTime.UtcNow < end) {
            for (int i = 0; i < servers.Length; i++) {
                if (servers[i] != null && (!restarts || !servers[i].HasExited)) continue;
                ProcessStartInfo start = new ProcessStartInfo(executable,
                    "server \"" + stop + "\" \"" + args[2] + "\" --token=not-for-a-log");
                start.UseShellExecute = false;
                start.CreateNoWindow = true;
                try { servers[i] = Process.Start(start); } catch (Exception) { }
            }
            Thread.Sleep(10);
        }
    }
}
'@

function New-StandIn([string] $Build, [string] $Path) {
    $SourceFile = Join-Path $ClientDirectory "stand-in-$Build.cs"
    Set-Content -LiteralPath $SourceFile -Value $StandInSource.Replace('@BUILD@', $Build) -Encoding ascii
    $Compiler = Join-Path $env:SystemRoot 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
    & $Compiler -nologo "-out:$Path" $SourceFile | Out-Null
    Assert-True (Test-Path -LiteralPath $Path -PathType Leaf) "Test setup could not compile the stand-in program ($Build)."
}

function Start-Client([string] $Name, [string] $Executable, [string] $Restarts, [int] $Servers) {
    $Ready = Join-Path $Root "$Name.ready"
    $Arguments = "client `"$StopSignal`" `"$Ready`" `"$Executable`" $Restarts $Servers"
    $Client = Start-Process -FilePath $ClientExe -ArgumentList $Arguments -PassThru -WindowStyle Hidden
    $Deadline = [DateTime]::UtcNow.AddSeconds(60)
    while (@(Get-ChildItem -Path "$Ready.*").Count -lt $Servers) {
        Assert-True ([DateTime]::UtcNow -lt $Deadline) "Test setup never started the servers of $Name."
        Start-Sleep -Milliseconds 100
    }
    return $Client
}

# The ids of the servers a client started, in the ready files they wrote.
function Get-ServerIds([string] $Name) {
    return @(Get-ChildItem -Path (Join-Path $Root "$Name.ready.*") | ForEach-Object { [int]$_.Name.Split('.')[-1] })
}

function Get-RunningCount([int[]] $Ids) {
    return @(Get-Process -Id $Ids -ErrorAction SilentlyContinue).Count
}

# Waits for a server of the named build among those a client started.
function Wait-ForServerOfBuild([string] $Name, [string] $Build) {
    $Deadline = [DateTime]::UtcNow.AddSeconds(60)
    while (@(Get-Content -Path (Join-Path $Root "$Name.ready.*") -ErrorAction SilentlyContinue) -notcontains $Build) {
        Assert-True ([DateTime]::UtcNow -lt $Deadline) "The client $Name never started a server of the version '$Build'."
        Start-Sleep -Milliseconds 100
    }
}

function Read-Report([string] $Path) {
    return [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::Unicode)
}

# Every file of the version whose content is expected, launcher included; what the other version alone brought is absent.
function Test-WholeVersion([string] $InstallRoot, [string] $Version, [string[]] $Files, [string] $OnlyInTheOther) {
    foreach ($Name in $Files) {
        $Path = Join-Path $InstallRoot $Name
        if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { return $false }
        if ([System.IO.File]::ReadAllText($Path) -ne $Version) { return $false }
    }
    return $OnlyInTheOther -eq '' -or -not (Test-Path -LiteralPath (Join-Path $InstallRoot $OnlyInTheOther))
}


$Root = Join-Path ([System.IO.Path]::GetTempPath()) ("morpheus-transactional-upgrade-" + [Guid]::NewGuid())
try {
    New-Item -ItemType Directory -Force -Path $Root | Out-Null

    # Scenario 1: fresh install activates the payload and records ownership.
    $InstallRoot1 = Join-Path $Root 'install1 with spaces'
    $PayloadSource1 = Join-Path $Root 'payload-v1'
    New-Payload -Directory $PayloadSource1 -Files @{ 'morpheus.exe' = 'v1-exe'; 'fileA.txt' = 'a' }
    $PayloadZip1 = Join-Path $Root 'payload-v1.zip'
    New-PayloadZip -StagingSource $PayloadSource1 -ZipPath $PayloadZip1

    & $Engine -InstallRoot $InstallRoot1 -PayloadZip $PayloadZip1 -Version '1.0.0'
    Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot1 'morpheus.exe')) 'Fresh install did not place morpheus.exe.'
    Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot1 'fileA.txt')) 'Fresh install did not place fileA.txt.'
    Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot1 '.morpheus-install.json')) 'Fresh install did not write the ownership marker.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot1 '.install-staging'))) 'Staging directory was not cleaned up.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot1 '.install-rollback'))) 'Rollback directory was not cleaned up.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot1 '.install-journal.json'))) 'Journal was not cleaned up.'

    # Scenario 2: idempotent reinstall with the same payload.
    & $Engine -InstallRoot $InstallRoot1 -PayloadZip $PayloadZip1 -Version '1.0.0'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot1 'morpheus.exe')) -eq 'v1-exe') 'Idempotent reinstall changed file content.'

    # Scenario 3: upgrade removes obsolete files and adds new ones.
    $PayloadSource2 = Join-Path $Root 'payload-v2'
    New-Payload -Directory $PayloadSource2 -Files @{ 'morpheus.exe' = 'v2-exe'; 'fileB.txt' = 'b'; 'sub\nested.txt' = 'n' }
    $PayloadZip2 = Join-Path $Root 'payload-v2.zip'
    New-PayloadZip -StagingSource $PayloadSource2 -ZipPath $PayloadZip2

    & $Engine -InstallRoot $InstallRoot1 -PayloadZip $PayloadZip2 -Version '2.0.0'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot1 'morpheus.exe')) -eq 'v2-exe') 'Upgrade did not activate the new morpheus.exe.'
    Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot1 'fileB.txt')) 'Upgrade did not add the new file.'
    Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot1 'sub\nested.txt')) 'Upgrade did not add the new nested file.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot1 'fileA.txt'))) 'Upgrade did not remove the obsolete file.'
    $Marker = Get-Content -Raw -LiteralPath (Join-Path $InstallRoot1 '.morpheus-install.json') | ConvertFrom-Json
    Assert-True ($Marker.version -eq '2.0.0') 'Ownership marker was not updated to the new version.'

    # Scenario 4: refuse a non-empty directory that MORPHEUS did not create.
    $ForeignRoot = Join-Path $Root 'foreign-install'
    New-Item -ItemType Directory -Force -Path $ForeignRoot | Out-Null
    Set-Content -LiteralPath (Join-Path $ForeignRoot 'unrelated.txt') -Value 'not ours' -Encoding ascii
    $Failed = $false
    try { & $Engine -InstallRoot $ForeignRoot -PayloadZip $PayloadZip1 -Version '1.0.0' }
    catch { $Failed = $true }
    Assert-True $Failed 'Engine did not refuse a foreign non-empty install root.'
    Assert-True (Test-Path -LiteralPath (Join-Path $ForeignRoot 'unrelated.txt')) 'Foreign file was removed despite refusal.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $ForeignRoot 'morpheus.exe'))) 'Foreign directory was activated despite refusal.'

    # Scenario 5: refuse a reparse point (directory junction) on the install root.
    $JunctionTarget = Join-Path $Root 'junction-target'
    New-Item -ItemType Directory -Force -Path $JunctionTarget | Out-Null
    $JunctionRoot = Join-Path $Root 'junction-install'
    $CmdExe = Join-Path ([Environment]::SystemDirectory) 'cmd.exe'
    & $CmdExe '/c' 'mklink' '/J' "$JunctionRoot" "$JunctionTarget" | Out-Null
    Assert-True (Test-Path -LiteralPath $JunctionRoot -PathType Container) 'Test setup could not create the junction.'
    $Failed = $false
    try { & $Engine -InstallRoot $JunctionRoot -PayloadZip $PayloadZip1 -Version '1.0.0' }
    catch { $Failed = $true }
    Assert-True $Failed 'Engine did not refuse a reparse point install root.'

    # Scenario 6: verification before activation -- a payload missing morpheus.exe must never touch the live
    # directory, and must fail before any journal/rollback is created.
    $InstallRoot6 = Join-Path $Root 'install6'
    New-Payload -Directory $InstallRoot6 -Files @{}
    & $Engine -InstallRoot $InstallRoot6 -PayloadZip $PayloadZip1 -Version '1.0.0'
    $BeforeCorrupt = Get-Content -Raw -LiteralPath (Join-Path $InstallRoot6 'morpheus.exe')
    $CorruptPayloadSource = Join-Path $Root 'payload-corrupt'
    New-Payload -Directory $CorruptPayloadSource -Files @{ 'notexe.txt' = 'no morpheus.exe here' }
    $CorruptZip = Join-Path $Root 'payload-corrupt.zip'
    New-PayloadZip -StagingSource $CorruptPayloadSource -ZipPath $CorruptZip
    $Failed = $false
    try { & $Engine -InstallRoot $InstallRoot6 -PayloadZip $CorruptZip -Version '9.9.9' }
    catch { $Failed = $true }
    Assert-True $Failed 'Engine accepted a payload without morpheus.exe.'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot6 'morpheus.exe')) -eq $BeforeCorrupt) 'Live installation was modified despite failed verification.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot6 '.install-journal.json'))) 'A journal was left behind after a pre-activation verification failure.'

    # Scenario 7: an expected payload checksum mismatch must also fail closed before touching the live install.
    $Failed = $false
    try { & $Engine -InstallRoot $InstallRoot6 -PayloadZip $PayloadZip1 -Version '1.0.0' -ExpectedPayloadSha256 '0000000000000000000000000000000000000000000000000000000000000000' }
    catch { $Failed = $true }
    Assert-True $Failed 'Engine accepted a payload with a mismatched checksum.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot6 '.install-staging\fileA.txt'))) 'A payload with a mismatched checksum was extracted.'

    # Scenario 8: crash recovery. Simulate a previous run that crashed mid-activation (journal phase
    # 'activating', old files already moved into .install-rollback, live directory left partial) and confirm
    # the next run rolls that back before applying the newly requested (valid) upgrade.
    $InstallRoot8 = Join-Path $Root 'install8'
    New-Payload -Directory $InstallRoot8 -Files @{ 'morpheus.exe' = 'crash-old-exe'; 'oldfile.txt' = 'old' }
    Set-Content -LiteralPath (Join-Path $InstallRoot8 '.morpheus-install.json') -Value '{"ownedBy":"MORPHEUS","version":"1.0.0"}' -Encoding ascii
    $RollbackDir8 = Join-Path $InstallRoot8 '.install-rollback'
    New-Item -ItemType Directory -Force -Path $RollbackDir8 | Out-Null
    Move-Item -LiteralPath (Join-Path $InstallRoot8 'morpheus.exe') -Destination (Join-Path $RollbackDir8 'morpheus.exe')
    Move-Item -LiteralPath (Join-Path $InstallRoot8 'oldfile.txt') -Destination (Join-Path $RollbackDir8 'oldfile.txt')
    Set-Content -LiteralPath (Join-Path $InstallRoot8 '.install-journal.json') -Value '{"phase":"activating"}' -Encoding ascii

    & $Engine -InstallRoot $InstallRoot8 -PayloadZip $PayloadZip2 -Version '2.0.0'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot8 'morpheus.exe')) -eq 'v2-exe') 'Crash recovery did not apply the freshly requested upgrade.'
    Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot8 'fileB.txt')) 'Crash recovery did not bring in the new payload files.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot8 '.install-rollback'))) 'Crash recovery left a stale rollback directory behind.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot8 '.install-journal.json'))) 'Crash recovery left a stale journal behind.'

    # Scenario 9: a file held for a while (an antivirus reading what was just written) delays the activation and does
    # not fail it. The holder releases it only after the engine has started to set files aside.
    $InstallRoot9 = Join-Path $Root 'install9'
    & $Engine -InstallRoot $InstallRoot9 -PayloadZip $PayloadZip2 -Version '2.0.0'
    $HeldSignal = Join-Path $Root 'held.signal'
    $Journal9 = Join-Path $InstallRoot9 '.install-journal.json'
    $Holder = Start-Job -ArgumentList (Join-Path $InstallRoot9 'sub\nested.txt'), $HeldSignal, $Journal9 -ScriptBlock {
        param($Path, $Signal, $Journal)
        $Handle = [System.IO.File]::Open($Path, 'Open', 'Read', 'ReadWrite')
        try {
            Set-Content -LiteralPath $Signal -Value 'held' -Encoding ascii
            $Deadline = [DateTime]::UtcNow.AddSeconds(60)
            while (-not (Test-Path -LiteralPath $Journal) -and [DateTime]::UtcNow -lt $Deadline) { Start-Sleep -Milliseconds 50 }
            Start-Sleep -Seconds 2
        }
        finally { $Handle.Close() }
    }
    try {
        Wait-ForFile -Path $HeldSignal
        & $Engine -InstallRoot $InstallRoot9 -PayloadZip $PayloadZip1 -Version '3.0.0'
    }
    finally { Wait-Job $Holder -Timeout 90 | Out-Null; Remove-Job $Holder -Force }
    Assert-Content -Path (Join-Path $InstallRoot9 'morpheus.exe') -Expected 'v1-exe' -Message 'A held file prevented the upgrade.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot9 'sub'))) 'A held file left an obsolete directory behind.'

    # Scenario 10: a file held for longer than the wait (morpheus.exe in use by an MCP client) refuses the upgrade
    # and leaves every file of the installed version, the ones not yet set aside included.
    $InstallRoot10 = Join-Path $Root 'install10'
    & $Engine -InstallRoot $InstallRoot10 -PayloadZip $PayloadZip2 -Version '2.0.0'
    # Inno Setup writes its uninstaller beside the payload. The engine sets morpheus.exe aside first: held, it stops the
    # upgrade before anything moved; the file under 'sub' stops it with entries on both sides.
    Set-Content -LiteralPath (Join-Path $InstallRoot10 'unins000.exe') -Value 'uninstaller' -Encoding ascii -NoNewline
    $FailureLog10 = Join-Path $Root 'logs10\install.log'
    foreach ($HeldName in @('morpheus.exe', 'sub\nested.txt')) {
        $Handle = [System.IO.File]::Open((Join-Path $InstallRoot10 $HeldName), 'Open', 'Read', 'Read')
        try {
            $Failed = $false
            try { & $Engine -InstallRoot $InstallRoot10 -PayloadZip $PayloadZip1 -Version '3.0.0' -ReleaseWaitSeconds 1 -FailureLogPath $FailureLog10 }
            catch { $Failed = $true }
        }
        finally { $Handle.Close() }
        Assert-True $Failed 'Engine reported success although a file of the installation stayed held.'
        foreach ($Expected in @(@('morpheus.exe', 'v2-exe'), @('fileB.txt', 'b'), @('sub\nested.txt', 'n'), @('unins000.exe', 'uninstaller'))) {
            $Path = Join-Path $InstallRoot10 $Expected[0]
            Assert-True (Test-Path -LiteralPath $Path -PathType Leaf) "A refused upgrade removed $($Expected[0]) of the installed version."
            Assert-True ((Get-Content -Raw -LiteralPath $Path) -eq $Expected[1]) "A refused upgrade changed $($Expected[0]) of the installed version."
        }
        Assert-True ((Get-Content -Raw -LiteralPath $FailureLog10).Contains($HeldName)) "The failure log does not name $HeldName."
    }
    Assert-True ((Get-Content -Raw -LiteralPath $FailureLog10) -match 'morpheus\.exe') 'The failure log does not name the held file.'
    & $Engine -InstallRoot $InstallRoot10 -PayloadZip $PayloadZip1 -Version '3.0.0'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot10 'morpheus.exe')) -eq 'v1-exe') 'The upgrade was not possible once the file was released.'

    # Scenario 11: what a failed fresh install leaves is MORPHEUS's own; it does not refuse the next attempt.
    $InstallRoot11 = Join-Path $Root 'install11'
    New-Payload -Directory (Join-Path $InstallRoot11 '.install-staging') -Files @{ 'leftover.txt' = 'x' }
    New-Item -ItemType Directory -Force -Path (Join-Path $InstallRoot11 '.install-rollback') | Out-Null
    & $Engine -InstallRoot $InstallRoot11 -PayloadZip $PayloadZip1 -Version '1.0.0'
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot11 'morpheus.exe')) -eq 'v1-exe') 'A failed fresh install refused the next attempt.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot11 'leftover.txt'))) 'A leftover of the failed attempt was activated.'

    # Scenario 12: a crash while the installed version was being set aside loses none of its files, even when the
    # attempt that follows is refused.
    $InstallRoot12 = Join-Path $Root 'install12'
    & $Engine -InstallRoot $InstallRoot12 -PayloadZip $PayloadZip2 -Version '2.0.0'
    $RollbackDir12 = Join-Path $InstallRoot12 '.install-rollback'
    New-Item -ItemType Directory -Force -Path $RollbackDir12 | Out-Null
    Move-Item -LiteralPath (Join-Path $InstallRoot12 'fileB.txt') -Destination (Join-Path $RollbackDir12 'fileB.txt')
    Set-Content -LiteralPath (Join-Path $InstallRoot12 '.install-journal.json') -Value '{"phase":"setting-aside"}' -Encoding ascii
    $Failed = $false
    try { & $Engine -InstallRoot $InstallRoot12 -PayloadZip $CorruptZip -Version '9.9.9' }
    catch { $Failed = $true }
    Assert-True $Failed 'Engine accepted a payload without morpheus.exe after a crash.'
    foreach ($Name in @('morpheus.exe', 'fileB.txt', 'sub\nested.txt')) {
        Assert-True (Test-Path -LiteralPath (Join-Path $InstallRoot12 $Name) -PathType Leaf) "Recovery from a crash lost $Name of the installed version."
    }

    # The states below are the ones a crash or a held file leaves; each attempt that follows is refused (its payload has
    # no morpheus.exe), so what remains is exactly what the recovery made of the installation.
    $OwnedMarker = '{"ownedBy":"MORPHEUS","version":"1.0.0"}'

    # Scenario 13: a real failure while the payload is being activated restores the installed version. The holder keeps
    # an installed file until it has caught a staged one, so the engine always reaches the activation and fails there.
    $InstallRoot13 = Join-Path $Root 'install13'
    & $Engine -InstallRoot $InstallRoot13 -PayloadZip $PayloadZip2 -Version '2.0.0'
    $PayloadSource13 = Join-Path $Root 'payload13'
    New-Payload -Directory $PayloadSource13 -Files @{ 'morpheus.exe' = 'v3-exe'; 'added.txt' = 'x'; 'zz.txt' = 'z' }
    $PayloadZip13 = Join-Path $Root 'payload13.zip'
    New-PayloadZip -StagingSource $PayloadSource13 -ZipPath $PayloadZip13
    $Held13 = Join-Path $Root 'held13.signal'
    $Release13 = Join-Path $Root 'release13.signal'
    $Holder = Start-Job -ArgumentList $InstallRoot13, $Held13, $Release13 -ScriptBlock {
        param($Install, $Signal, $Release)
        $Deadline = [DateTime]::UtcNow.AddSeconds(90)
        $Installed = [System.IO.File]::Open((Join-Path $Install 'morpheus.exe'), 'Open', 'Read', 'ReadWrite')
        $Staged = $null
        try {
            Set-Content -LiteralPath $Signal -Value 'held' -Encoding ascii
            while ($null -eq $Staged -and [DateTime]::UtcNow -lt $Deadline) {
                try { $Staged = [System.IO.File]::Open((Join-Path $Install '.install-staging\zz.txt'), 'Open', 'Read', 'ReadWrite') }
                catch { Start-Sleep -Milliseconds 20 }
            }
            $Installed.Close()
            while (-not (Test-Path -LiteralPath $Release) -and [DateTime]::UtcNow -lt $Deadline) { Start-Sleep -Milliseconds 50 }
        }
        finally { $Installed.Close(); if ($null -ne $Staged) { $Staged.Close() } }
    }
    $Failure13 = ''
    try {
        Wait-ForFile -Path $Held13
        try { & $Engine -InstallRoot $InstallRoot13 -PayloadZip $PayloadZip13 -Version '3.0.0' -ReleaseWaitSeconds 10 }
        catch { $Failure13 = $_.Exception.Message }
    }
    finally {
        Set-Content -LiteralPath $Release13 -Value 'release' -Encoding ascii
        Wait-Job $Holder -Timeout 90 | Out-Null; Remove-Job $Holder -Force
    }
    Assert-True ($Failure13 -match '\.install-staging\\zz\.txt') "The activation did not fail on the held staged file: $Failure13"
    Assert-Content -Path (Join-Path $InstallRoot13 'morpheus.exe') -Expected 'v2-exe' -Message 'A failed activation lost the installed version.'
    Assert-Content -Path (Join-Path $InstallRoot13 'sub\nested.txt') -Expected 'n' -Message 'A failed activation lost the installed version.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot13 'added.txt'))) 'A failed activation left a payload file.'

    # Scenario 14: the restoration itself fails twice, on a payload file then on a saved one, and loses nothing.
    $InstallRoot14 = Join-Path $Root 'install14'
    New-Payload -Directory $InstallRoot14 -Files @{
        '.morpheus-install.json' = $OwnedMarker; 'app\x.jar' = 'new'; 'morpheus.exe' = 'new'
        '.install-rollback\aaa.txt' = 'old'; '.install-rollback\app\x.jar' = 'old'; '.install-rollback\morpheus.exe' = 'old'
        '.install-staging\zz.txt' = 'new'
    }
    Set-Journal -InstallRoot $InstallRoot14 -Json '{"phase":"activating-payload","version":"3","payload":["app","morpheus.exe","zz.txt"]}'
    foreach ($HeldName in @('app\x.jar', '.install-rollback\morpheus.exe')) {
        $Handle = [System.IO.File]::Open((Join-Path $InstallRoot14 $HeldName), 'Open', 'Read', 'Read')
        try { Assert-Refused -InstallRoot $InstallRoot14 -PayloadZip $PayloadZip1 -Message "Engine went on although $HeldName was held." }
        finally { $Handle.Close() }
    }
    Assert-Refused -InstallRoot $InstallRoot14 -PayloadZip $CorruptZip -Message 'Engine accepted a payload without morpheus.exe.'
    foreach ($Name in @('aaa.txt', 'app\x.jar', 'morpheus.exe')) {
        Assert-Content -Path (Join-Path $InstallRoot14 $Name) -Expected 'old' -Message 'An interrupted restoration lost the installed version.'
    }
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot14 'app\app'))) 'The restoration nested a directory in another.'

    # Scenario 15: a crash after the activation keeps the new version. 1.2.1 leaves the journal 'activating' there.
    foreach ($Json in @('{"phase":"committed","version":"3.0.0","payload":["morpheus.exe","new.txt"]}', '{"phase":"activating"}')) {
        $InstallRoot15 = Join-Path $Root 'install15'
        New-Payload -Directory $InstallRoot15 -Files @{
            '.morpheus-install.json' = $OwnedMarker; 'morpheus.exe' = 'new'; 'new.txt' = 'new'; '.install-rollback\morpheus.exe' = 'old'
        }
        Set-Journal -InstallRoot $InstallRoot15 -Json $Json
        Assert-Refused -InstallRoot $InstallRoot15 -PayloadZip $CorruptZip -Message 'Engine accepted a payload without morpheus.exe.'
        foreach ($Name in @('morpheus.exe', 'new.txt')) {
            Assert-Content -Path (Join-Path $InstallRoot15 $Name) -Expected 'new' -Message "A finished upgrade was undone ($Json)."
        }
        Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot15 '.install-rollback'))) 'An obsolete rollback was kept.'
    }

    # Scenario 16: a journal of 1.2.1, or a damaged one, never makes the recovery delete the installed version, whether
    # the crash came while files were set aside or while the payload was activated.
    foreach ($Json in @('{"phase":"activating"}', '{"phase":"acti', '')) {
        foreach ($Activated in @($false, $true)) {
            $InstallRoot16 = Join-Path $Root 'install16'
            $Files = @{ '.morpheus-install.json' = $OwnedMarker; '.install-rollback\app\x.jar' = 'old'; '.install-staging\zz.txt' = 'new' }
            if ($Activated) {
                $Files['app\x.jar'] = 'new'; $Files['.install-rollback\morpheus.exe'] = 'old'; $Files['.install-staging\morpheus.exe'] = 'new'
            }
            else { $Files['morpheus.exe'] = 'old'; $Files['.install-staging\morpheus.exe'] = 'new'; $Files['.install-staging\app\x.jar'] = 'new' }
            New-Payload -Directory $InstallRoot16 -Files $Files
            Set-Journal -InstallRoot $InstallRoot16 -Json $Json
            Assert-Refused -InstallRoot $InstallRoot16 -PayloadZip $CorruptZip -Message 'Engine accepted a payload without morpheus.exe.'
            foreach ($Name in @('morpheus.exe', 'app\x.jar')) {
                Assert-Content -Path (Join-Path $InstallRoot16 $Name) -Expected 'old' -Message "Recovery lost the installed version ('$Json', $Activated)."
            }
        }
    }

    # The same holds for a restoration that stopped after morpheus.exe, with nothing staged any more.
    foreach ($Json in @('{"phase":"activating"}', '')) {
        $InstallRoot16 = Join-Path $Root 'install16'
        New-Payload -Directory $InstallRoot16 -Files @{
            '.morpheus-install.json' = $OwnedMarker; 'morpheus.exe' = 'old'; '.install-rollback\unins000.exe' = 'old'
        }
        Set-Journal -InstallRoot $InstallRoot16 -Json $Json
        $Handle = [System.IO.File]::Open((Join-Path $InstallRoot16 '.install-rollback\unins000.exe'), 'Open', 'Read', 'Read')
        try { Assert-Refused -InstallRoot $InstallRoot16 -PayloadZip $PayloadZip1 -Message 'Engine went on although a saved file was held.' }
        finally { $Handle.Close() }
        Assert-Refused -InstallRoot $InstallRoot16 -PayloadZip $CorruptZip -Message 'Engine accepted a payload without morpheus.exe.'
        foreach ($Name in @('morpheus.exe', 'unins000.exe')) {
            Assert-Content -Path (Join-Path $InstallRoot16 $Name) -Expected 'old' -Message "Recovery lost a saved file ('$Json')."
        }
    }

    # A journal another process holds is not a damaged one.
    $InstallRoot16 = Join-Path $Root 'install16'
    New-Payload -Directory $InstallRoot16 -Files @{
        '.morpheus-install.json' = $OwnedMarker; 'app\x.jar' = 'old'; '.install-rollback\morpheus.exe' = 'old'
    }
    Set-Journal -InstallRoot $InstallRoot16 -Json '{"phase":"restoring"}'
    $Handle = [System.IO.File]::Open((Join-Path $InstallRoot16 '.install-journal.json'), 'Open', 'Read', 'None')
    try { Assert-Refused -InstallRoot $InstallRoot16 -PayloadZip $PayloadZip1 -Message 'Engine went on without reading its journal.' }
    finally { $Handle.Close() }
    Assert-Content -Path (Join-Path $InstallRoot16 '.install-rollback\morpheus.exe') -Expected 'old' -Message 'A held journal lost a saved file.'

    # Scenario 17: a rollback without a journal is obsolete; a refused upgrade does not bring it back.
    $InstallRoot17 = Join-Path $Root 'install17'
    New-Payload -Directory $InstallRoot17 -Files @{
        '.morpheus-install.json' = $OwnedMarker; 'morpheus.exe' = 'new'; 'zzz.txt' = 'new'; '.install-rollback\zzz.txt' = 'old'
    }
    foreach ($HeldName in @('.install-rollback\zzz.txt', 'morpheus.exe')) {
        $Handle = [System.IO.File]::Open((Join-Path $InstallRoot17 $HeldName), 'Open', 'Read', 'Read')
        try { Assert-Refused -InstallRoot $InstallRoot17 -PayloadZip $PayloadZip1 -Message "Engine went on although $HeldName was held." }
        finally { $Handle.Close() }
        Assert-Content -Path (Join-Path $InstallRoot17 'zzz.txt') -Expected 'new' -Message 'An obsolete rollback replaced an installed file.'
    }

    # Scenario 18: a journal does not make a directory MORPHEUS's own: what the payload did not bring stays.
    foreach ($Json in @('{"phase":"activating-payload","version":"3","payload":["morpheus.exe"]}', '{"phase":"activating"}')) {
        $InstallRoot18 = Join-Path $Root 'install18'
        New-Payload -Directory $InstallRoot18 -Files @{ 'mine.txt' = 'mine' }
        Set-Journal -InstallRoot $InstallRoot18 -Json $Json
        Assert-Refused -InstallRoot $InstallRoot18 -PayloadZip $PayloadZip1 -Message 'Engine adopted a directory it does not own.'
        Assert-Content -Path (Join-Path $InstallRoot18 'mine.txt') -Expected 'mine' -Message 'Engine touched a foreign file.'
    }

    # Scenario 19: Setup only reads the exit code of a hidden process; a refusal must reach it, with its reason logged.
    $PowerShellExe = Join-Path ([Environment]::SystemDirectory) 'WindowsPowerShell\v1.0\powershell.exe'
    $FailureLog19 = Join-Path $Root 'logs19\install.log'
    $Arguments19 = "-NoProfile -ExecutionPolicy Bypass -File `"$Engine`" -InstallRoot `"$ForeignRoot`" " +
        "-PayloadZip `"$PayloadZip1`" -Version 1.0.0 -FailureLogPath `"$FailureLog19`""
    $Process = Start-Process -FilePath $PowerShellExe -ArgumentList $Arguments19 -Wait -PassThru -WindowStyle Hidden
    Assert-True ($Process.ExitCode -ne 0) 'A refusal did not reach the exit code Setup reads.'
    Assert-True ((Get-Content -Raw -LiteralPath $FailureLog19) -match 'was not created by MORPHEUS') 'The refusal was not logged.'

    # Scenario 20: Setup started from a PowerShell 7 terminal hands its module path to Windows PowerShell. Modules of
    # that other edition come first there and do not work in this one; each script Setup runs must use its own.
    $OtherEdition = Join-Path $Root 'other-edition-modules'
    New-Payload -Directory $OtherEdition -Files @{
        'Microsoft.PowerShell.Archive\Microsoft.PowerShell.Archive.psm1' = 'function Expand-Archive { throw "module of another PowerShell edition" }'
        'Microsoft.PowerShell.Utility\Microsoft.PowerShell.Utility.psm1' = 'function Get-FileHash { throw "module of another PowerShell edition" }'
    }
    $InstallRoot20 = Join-Path $Root 'install20'
    $FailureLog20 = Join-Path $Root 'logs20\install.log'
    $PayloadHash = [System.Security.Cryptography.SHA256]::Create()
    try { $PayloadSha256 = [BitConverter]::ToString($PayloadHash.ComputeHash([System.IO.File]::ReadAllBytes($PayloadZip1))).Replace('-', '') }
    finally { $PayloadHash.Dispose() }
    $Arguments20 = "-NoProfile -ExecutionPolicy Bypass -File `"$Engine`" -InstallRoot `"$InstallRoot20`" " +
        "-PayloadZip `"$PayloadZip1`" -ExpectedPayloadSha256 $PayloadSha256 -Version 1.0.0 -FailureLogPath `"$FailureLog20`""
    $ModulePathBefore = $env:PSModulePath
    try {
        $env:PSModulePath = $OtherEdition + ';' + $ModulePathBefore
        $Process = Start-Process -FilePath $PowerShellExe -ArgumentList $Arguments20 -Wait -PassThru -WindowStyle Hidden
    }
    finally { $env:PSModulePath = $ModulePathBefore }
    $Reason20 = if (Test-Path -LiteralPath $FailureLog20) { Get-Content -Raw -LiteralPath $FailureLog20 } else { 'no reason logged' }
    Assert-True ($Process.ExitCode -eq 0) "The engine used the modules of another PowerShell edition: $Reason20"
    Assert-Content -Path (Join-Path $InstallRoot20 'morpheus.exe') -Expected 'v1-exe' -Message 'Install under a foreign module path.'
    foreach ($Script in @('distribution\windows\update-installation.ps1', 'integration\configure-mcp-clients.ps1',
            'integration\configure-mcp-clients-setup.ps1')) {
        Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $RepoRoot $Script)).Contains(
                '$env:PSModulePath = (Join-Path $PSHOME ''Modules'') + '';'' + $env:PSModulePath')) `
            "$Script does not put the modules of its own PowerShell edition first."
    }

    # The scenarios below run real programs from throwaway installations, started by a stand-in for an AI client.
    $StopSignal = Join-Path $Root 'stop.signal'
    $ClientDirectory = Join-Path $Root 'client'
    New-Item -ItemType Directory -Force -Path $ClientDirectory | Out-Null
    $ClientExe = Join-Path $ClientDirectory 'fake-ai-client.exe'
    New-StandIn -Build 'installed' -Path $ClientExe
    $NextExe = Join-Path $ClientDirectory 'next.exe'
    New-StandIn -Build 'next' -Path $NextExe

    $ProgramSource = Join-Path $Root 'payload-program'
    New-Payload -Directory $ProgramSource -Files @{ 'app\held.txt' = 'installed'; 'installed-only.txt' = 'installed' }
    Copy-Item -LiteralPath $ClientExe -Destination (Join-Path $ProgramSource 'morpheus.exe')
    $ProgramZip = Join-Path $Root 'payload-program.zip'
    New-PayloadZip -StagingSource $ProgramSource -ZipPath $ProgramZip
    $NextSource = Join-Path $Root 'payload-next'
    New-Payload -Directory $NextSource -Files @{ 'app\held.txt' = 'next'; 'next-only.txt' = 'next' }
    Copy-Item -LiteralPath $NextExe -Destination (Join-Path $NextSource 'morpheus.exe')
    $NextZip = Join-Path $Root 'payload-next.zip'
    New-PayloadZip -StagingSource $NextSource -ZipPath $NextZip
    $Launchers = @{ installed = (Get-FileHash -LiteralPath $ClientExe).Hash; next = (Get-FileHash -LiteralPath $NextExe).Hash }
    Assert-True ($Launchers.installed -ne $Launchers.next) 'Test setup compiled the same launcher for both versions.'

    # The launcher is compared by its digest, the other files by their content.
    function Test-ProgramVersion([string] $InstallRoot, [string] $Version) {
        $Other = if ($Version -eq 'next') { 'installed' } else { 'next' }
        $Launcher = Join-Path $InstallRoot 'morpheus.exe'
        return (Test-Path -LiteralPath $Launcher -PathType Leaf) -and (Get-FileHash -LiteralPath $Launcher).Hash -eq $Launchers[$Version] -and
            (Test-WholeVersion -InstallRoot $InstallRoot -Version $Version -Files @('app\held.txt', "$Version-only.txt") -OnlyInTheOther "$Other-only.txt")
    }

    # Scenario 21: the survey names what runs from the installation and who started it, and nothing else: not a program
    # of a neighbouring directory whose name starts the same way, not a command line. It touches nothing.
    $InstallRoot21 = Join-Path $Root 'install with a long name'
    $Neighbour21 = Join-Path $Root 'install with a long name (copy)'
    foreach ($Target in @($InstallRoot21, $Neighbour21)) { & $Engine -InstallRoot $Target -PayloadZip $ProgramZip -Version '1.0.0' }
    $Report21 = Join-Path $Root 'report21.ini'
    & $Engine -InstallRoot $InstallRoot21 -SurveyPrograms -ReportPath $Report21
    Assert-True ((Read-Report -Path $Report21) -match '(?m)^Programs=0\r?$') 'The survey named a program although none runs.'
    $NeighbourClient = Start-Client -Name 'neighbour' -Executable (Join-Path $Neighbour21 'morpheus.exe') -Restarts 'once' -Servers 1
    & $Engine -InstallRoot $InstallRoot21 -SurveyPrograms -ReportPath $Report21
    Assert-True ((Read-Report -Path $Report21) -match '(?m)^Programs=0\r?$') 'The survey named a program of a neighbouring directory.'
    $Client21 = Start-Client -Name 'client21' -Executable (Join-Path $InstallRoot21 'morpheus.exe') -Restarts 'once' -Servers 2
    & $Engine -InstallRoot $InstallRoot21 -SurveyPrograms -ReportPath $Report21
    $Survey21 = Read-Report -Path $Report21
    foreach ($Line in @('Listed=1', 'Programs=1', 'Name=morpheus.exe', 'Count=2', 'Launcher=fake-ai-client.exe')) {
        Assert-True ($Survey21 -match "(?m)^$([regex]::Escape($Line))\r?$") "The survey does not say $Line`: $Survey21"
    }
    Assert-True (-not $Survey21.Contains('not-for-a-log')) 'The survey carries a command line.'
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client21')) -eq 2) 'The survey closed a program.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot21 '.install-staging'))) 'The survey touched the installation.'

    # Scenario 22: without the explicit switch nothing is closed and no file moves; the refusal names the held file, the
    # programs and the client, and says that the previous version is kept.
    $FailureLog22 = Join-Path $Root 'logs22\install.log'
    $Report22 = Join-Path $Root 'report22.ini'
    $Failure22 = ''
    try {
        & $Engine -InstallRoot $InstallRoot21 -PayloadZip $NextZip -Version '2.0.0' -ReleaseWaitSeconds 1 `
            -FailureLogPath $FailureLog22 -ReportPath $Report22
    }
    catch { $Failure22 = $_.Exception.Message }
    Assert-True ($Failure22 -match 'MORPHEUS is in use') "An open program did not refuse the upgrade: $Failure22"
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client21')) -eq 2) 'A program was closed without the explicit switch.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot21 '.install-journal.json'))) 'The refused upgrade started a transaction.'
    Assert-True (Test-ProgramVersion -InstallRoot $InstallRoot21 -Version 'installed') 'The refused upgrade moved a file.'
    $Log22 = Get-Content -Raw -LiteralPath $FailureLog22
    foreach ($Expected in @('app\held.txt', 'morpheus.exe x2 started by fake-ai-client.exe', 'the previous version is kept')) {
        Assert-True ($Log22.Contains($Expected)) "The failure log does not say '$Expected': $Log22"
    }
    $Refusal22 = Read-Report -Path $Report22
    foreach ($Expected in @('app\held.txt', 'Launcher=fake-ai-client.exe', 'Count=2')) {
        Assert-True ($Refusal22.Contains($Expected)) "The refusal report does not say '$Expected': $Refusal22"
    }
    Assert-True (-not ($Log22 + $Refusal22).Contains('not-for-a-log')) 'A refusal carries a command line.'

    # Scenario 23: once accepted, those programs are closed and no other: the client and the neighbour still run.
    & $Engine -InstallRoot $InstallRoot21 -PayloadZip $NextZip -Version '2.0.0' -CloseHeldPrograms
    Assert-True (Test-ProgramVersion -InstallRoot $InstallRoot21 -Version 'next') 'The accepted close did not lead to the new version.'
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client21')) -eq 0) 'A program of the installation was left open.'
    Assert-True (-not $Client21.HasExited) 'The client was closed.'
    Assert-True (-not $NeighbourClient.HasExited -and (Get-RunningCount -Ids (Get-ServerIds -Name 'neighbour')) -eq 1) 'A program of another directory was closed.'

    # Scenario 24: a client that starts its server again as soon as it ends does not refuse the upgrade. It names the
    # launcher by its short path, the form Windows then reports, when the volume has short names.
    $InstallRoot24 = Join-Path $Root 'install restarted by a client'
    & $Engine -InstallRoot $InstallRoot24 -PayloadZip $ProgramZip -Version '1.0.0'
    $ShortRoot24 = (New-Object -ComObject Scripting.FileSystemObject).GetFolder($InstallRoot24).ShortPath
    $ShortPath24 = if ($ShortRoot24.Contains('~')) { 'PASS' } else { 'NOT-EXERCISED(no short names on this volume)' }
    $Client24 = Start-Client -Name 'client24' -Executable (Join-Path $ShortRoot24 'morpheus.exe') -Restarts 'restarts' -Servers 2
    & $Engine -InstallRoot $InstallRoot24 -PayloadZip $NextZip -Version '2.0.0' -CloseHeldPrograms
    Assert-True (Test-ProgramVersion -InstallRoot $InstallRoot24 -Version 'next') 'A client that restarts its server mixed or kept the previous version.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot24 '.install-rollback'))) 'A restarted server kept the previous version on the disk.'
    Wait-ForServerOfBuild -Name 'client24' -Build 'next'
    Assert-True (-not $Client24.HasExited) 'The client that restarts its server was closed.'

    # Scenario 25: a file held by a program of another directory refuses the upgrade, with the previous version restored
    # and that program untouched, whether or not a client restarts its servers meanwhile.
    $InstallRoot25 = Join-Path $Root 'install25'
    & $Engine -InstallRoot $InstallRoot25 -PayloadZip $ProgramZip -Version '1.0.0'
    foreach ($WithClient in @($false, $true)) {
        $FailureLog25 = Join-Path $Root "logs25-$WithClient\install.log"
        $Holder25 = @{ InstallRoot = $InstallRoot25; PayloadZip = $NextZip; Version = '2.0.0'; ReleaseWaitSeconds = 3; FailureLogPath = $FailureLog25 }
        if ($WithClient) {
            $Client25 = Start-Client -Name 'client25' -Executable (Join-Path $InstallRoot25 'morpheus.exe') -Restarts 'restarts' -Servers 1
            $Holder25.CloseHeldPrograms = $true
        }
        $Handle = [System.IO.File]::Open((Join-Path $InstallRoot25 'installed-only.txt'), 'Open', 'Read', 'Read')
        try {
            $Failed = $false
            try { & $Engine @Holder25 } catch { $Failed = $true }
            Assert-True $Failed 'Engine reported success although a program of another directory held a file.'
            Assert-True ($Handle.ReadByte() -ge 0) 'The program that holds the file lost it.'
        }
        finally { $Handle.Close() }
        Assert-True (Test-ProgramVersion -InstallRoot $InstallRoot25 -Version 'installed') "The previous version was not restored (client: $WithClient)."
        $Log25 = Get-Content -Raw -LiteralPath $FailureLog25
        Assert-True ($Log25.Contains('installed-only.txt')) "The refusal does not name the held file: $Log25"
        Assert-True ($Log25.Contains('no program started from the installation is running')) "The refusal blames a program of the installation: $Log25"
        Assert-True ($Log25.Contains('the previous version is kept')) "The refusal does not say that the previous version is kept: $Log25"
    }
    Assert-True (-not $Client25.HasExited) 'The client was closed by a refused upgrade.'
    Set-Content -LiteralPath $StopSignal -Value 'stop' -Encoding ascii

    # Scenario 26: the engine killed after each of its file operations, in an upgrade that succeeds and in two that are
    # refused (at the last file activated, and when the transaction is committed). Every file operation goes through one
    # line of the engine; this copy counts them there. Whatever the journal has become, the next run, refused, finds one
    # whole version, and the one after it installs the new version. When the journal can be read, that next run is itself
    # interrupted after each of its operations, once. What the engine does depends on the files alone: the same files are checked once.
    $EngineText = (Get-Content -Raw -LiteralPath $Engine).Replace("`r`n", "`n")
    $OperationLine = '            & $FileOperation' + "`n"
    Assert-True (($EngineText.Split([string[]]@($OperationLine), 'None').Count - 1) -eq 1) 'The engine no longer runs its file operations through one line.'
    $CountedOperation = @'
            $script:SweepOperations++
            if ($script:SweepOperations -eq [int]$env:MORPHEUS_SWEEP_FAIL_AT) { throw 'refused by the sweep' }
            & $FileOperation
            Add-Content -LiteralPath $env:MORPHEUS_SWEEP_TRACE -Value $HeldPath
            if ($env:MORPHEUS_SWEEP_STATES) { Copy-Item -LiteralPath $InstallRoot -Destination (Join-Path $env:MORPHEUS_SWEEP_STATES $script:SweepOperations) -Recurse }
            if ($script:SweepOperations -eq [int]$env:MORPHEUS_SWEEP_KILL_AT) { [System.Diagnostics.Process]::GetCurrentProcess().Kill() }

'@
    $SweptEngine = Join-Path $Root 'swept-engine.ps1'
    Set-Content -LiteralPath $SweptEngine -Encoding ascii -Value ($EngineText.Replace($OperationLine, $CountedOperation.Replace("`r`n", "`n")).Replace(
            '$script:RefusalCause = $null' + "`n" + '$script:ClosesPrograms', '$script:SweepOperations = 0' + "`n" + '$script:RefusalCause = $null' + "`n" + '$script:ClosesPrograms'))
    $OldFiles26 = @('app\x.jar', 'morpheus.exe', 'runtime\r.dll', 'old-only.txt', 'unins000.exe')
    $NewFiles26 = @('app\x.jar', 'morpheus.exe', 'runtime\r.dll', 'new-only.txt')
    $Template26 = Join-Path $Root 'template26'
    New-Payload -Directory $Template26 -Files @{
        '.morpheus-install.json' = $OwnedMarker; 'app\x.jar' = 'old'; 'morpheus.exe' = 'old'; 'runtime\r.dll' = 'old'; 'old-only.txt' = 'old'; 'unins000.exe' = 'old'
    }
    $NewSource26 = Join-Path $Root 'payload26'
    New-Payload -Directory $NewSource26 -Files @{ 'app\x.jar' = 'new'; 'morpheus.exe' = 'new'; 'runtime\r.dll' = 'new'; 'new-only.txt' = 'new' }
    $NewZip26 = Join-Path $Root 'payload26.zip'
    New-PayloadZip -StagingSource $NewSource26 -ZipPath $NewZip26
    $InstallRoot26 = Join-Path $Root 'install26'

    # Each run has its own directory and its own trace, so that several can go on at once.
    function Start-SweptEngine([int] $FailAt, [int] $KillAt, [string] $InstallRoot) {
        Remove-Item -LiteralPath $InstallRoot -Recurse -Force -ErrorAction SilentlyContinue
        Copy-Item -LiteralPath $Template26 -Destination $InstallRoot -Recurse
        $env:MORPHEUS_SWEEP_TRACE = "$InstallRoot.trace"
        $env:MORPHEUS_SWEEP_FAIL_AT = $FailAt
        $env:MORPHEUS_SWEEP_KILL_AT = $KillAt
        Remove-Item -LiteralPath $env:MORPHEUS_SWEEP_TRACE -Force -ErrorAction SilentlyContinue
        $Arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$SweptEngine`" -InstallRoot `"$InstallRoot`" -PayloadZip `"$NewZip26`" -Version 2.0.0"
        if ($FailAt -ne 0) { $Arguments += ' -ReleaseWaitSeconds 0' }
        return Start-Process -FilePath $PowerShellExe -ArgumentList $Arguments -PassThru -WindowStyle Hidden
    }

    function Invoke-SweptEngine([int] $FailAt) {
        (Start-SweptEngine -FailAt $FailAt -KillAt 0 -InstallRoot $InstallRoot26).WaitForExit()
        return @(Get-Content -LiteralPath "$InstallRoot26.trace")
    }

    # Every file with its content and every directory; the date and the version of a journal or
    # a marker are left out, no decision reads them.
    function Get-Fingerprint([string] $Directory) {
        $Lines = @(foreach ($Path in [System.IO.Directory]::GetFileSystemEntries($Directory, '*', 'AllDirectories')) {
                $Content = if ([System.IO.File]::Exists($Path)) { [System.IO.File]::ReadAllText($Path) -replace '"(updatedAt|installedAt|version)":\s*"[^"]*"', '' } else { '' }
                $Path.Substring($Directory.Length) + '=' + $Content
            })
        [Array]::Sort($Lines, [StringComparer]::Ordinal)
        return $Lines -join "`n"
    }

    # Queues a copy of the files an interruption leaves. A journal that says what the files are allows a strict check: not
    # even a file that only the other version has may stay. A check that was not strict does not cover a strict one.
    function Add-State([string] $Directory, [bool] $Strict, [bool] $Interrupts, [string] $Label) {
        $Fingerprint = Get-Fingerprint -Directory $Directory
        if ($CheckedStates.ContainsKey($Fingerprint) -and ($CheckedStates[$Fingerprint] -or -not $Strict)) { return }
        $CheckedStates[$Fingerprint] = $Strict
        $Copy = Join-Path $States26 "$($CheckedStates.Count)-$Strict"
        Copy-Item -LiteralPath $Directory -Destination $Copy -Recurse
        $StateQueue.Enqueue(@{ Directory = $Copy; Strict = $Strict; Interrupts = $Interrupts; Label = $Label })
    }

    $States26 = Join-Path $Root 'states26'
    $Snapshots26 = Join-Path $Root 'snapshots26'
    New-Item -ItemType Directory -Force -Path $States26 | Out-Null
    $CheckedStates = New-Object 'System.Collections.Generic.Dictionary[string,bool]' ([StringComparer]::Ordinal)
    $StateQueue = New-Object 'System.Collections.Generic.Queue[hashtable]'
    $KillPoints = 0
    $RecoveryPoints = 0
    $KilledStates = 0
    try {
        $Forward26 = @(Invoke-SweptEngine -FailAt 0)
        Assert-True (Test-WholeVersion -InstallRoot $InstallRoot26 -Version 'new' -Files $NewFiles26 -OnlyInTheOther 'old-only.txt') 'The swept engine does not install.'
        $LastActivation = 1 + [array]::IndexOf($Forward26, (Join-Path $InstallRoot26 '.install-staging\morpheus.exe'))
        $FirstSetAside = 1 + [array]::IndexOf($Forward26, (Join-Path $InstallRoot26 'morpheus.exe'))
        Assert-True ($FirstSetAside -gt 1 -and $Forward26[$FirstSetAside - 2] -like '*.install-journal.json') 'morpheus.exe is not the first entry set aside.'
        Assert-True ($LastActivation -gt $FirstSetAside -and $Forward26[$LastActivation] -like '*.install-journal.json') 'morpheus.exe is not the last entry activated.'
        foreach ($FailAt in @(0, $LastActivation, ($LastActivation + 1))) {
            # The uninterrupted run copies the files after each operation; each kill must leave exactly that copy, which is
            # what allows the runs below to be interrupted by such copies instead of by one more process each.
            Remove-Item -LiteralPath $Snapshots26 -Recurse -Force -ErrorAction SilentlyContinue
            New-Item -ItemType Directory -Force -Path $Snapshots26 | Out-Null
            $env:MORPHEUS_SWEEP_STATES = $Snapshots26
            $Trace26 = @(Invoke-SweptEngine -FailAt $FailAt)
            Remove-Item -LiteralPath Env:MORPHEUS_SWEEP_STATES
            # The operation that is refused is counted and leaves no trace; the ones before it are the forward sweep's.
            $FirstPoint = if ($FailAt -eq 0) { 1 } else { $FailAt + 1 }
            $LastPoint = if ($FailAt -eq 0) { $Trace26.Count } else { $Trace26.Count + 1 }
            Assert-True ($LastPoint -ge $FirstPoint) 'A refused upgrade restored nothing.'
            $Runs = @{}
            for ($KillAt = $FirstPoint; $KillAt -le $LastPoint; $KillAt++) {
                # Four engines at a time: starting Windows PowerShell is most of the cost of a kill.
                for ($Next = $KillAt; $Next -le $LastPoint -and $Next -lt $KillAt + 4; $Next++) {
                    if (-not $Runs.ContainsKey($Next)) { $Runs[$Next] = Start-SweptEngine -FailAt $FailAt -KillAt $Next -InstallRoot (Join-Path $Root "killed26-$Next") }
                }
                $Runs[$KillAt].WaitForExit()
                $Killed26 = Join-Path $Root "killed26-$KillAt"
                $KillPoints++
                $Label26 = "failure at $FailAt, killed after $KillAt"
                Assert-True ((Get-Fingerprint -Directory $Killed26) -ceq (Get-Fingerprint -Directory (Join-Path $Snapshots26 $KillAt))) "A kill leaves other files than the copy taken at the same point ($Label26)."
                Add-State -Directory $Killed26 -Strict $true -Interrupts $true -Label "$Label26, journal kept"
                $JournalPath26 = Join-Path $Killed26 '.install-journal.json'
                if (-not (Test-Path -LiteralPath $JournalPath26)) { continue }
                Set-Journal -InstallRoot $Killed26 -Json '{"phase":"acti'
                Add-State -Directory $Killed26 -Strict $false -Interrupts $false -Label "$Label26, journal damaged"
                Remove-Item -LiteralPath $JournalPath26 -Force
                Add-State -Directory $Killed26 -Strict $false -Interrupts $false -Label "$Label26, journal lost"
            }
        }
        while ($StateQueue.Count -ne 0) {
            $State26 = $StateQueue.Dequeue()
            $KilledStates++
            foreach ($Directory in @($InstallRoot26, $Snapshots26)) { Remove-Item -LiteralPath $Directory -Recurse -Force -ErrorAction SilentlyContinue }
            Move-Item -LiteralPath $State26.Directory -Destination $InstallRoot26
            New-Item -ItemType Directory -Force -Path $Snapshots26 | Out-Null
            $env:MORPHEUS_SWEEP_STATES = if ($State26.Interrupts) { $Snapshots26 } else { '' }
            $env:MORPHEUS_SWEEP_FAIL_AT = 0
            $env:MORPHEUS_SWEEP_KILL_AT = 0
            # Nothing runs from this installation: allowing the close only spares each run the list of programs.
            $Failed = $false
            try { & $SweptEngine -InstallRoot $InstallRoot26 -PayloadZip $CorruptZip -Version '9.9.9' -CloseHeldPrograms }
            catch { $Failed = $_.Exception.Message -match 'missing morpheus\.exe' }
            finally { Remove-Item -LiteralPath Env:MORPHEUS_SWEEP_STATES -ErrorAction SilentlyContinue }
            Assert-True $Failed "The next run did not stop on its payload ($($State26.Label))."
            # Without a readable journal nothing says to which version a name that only one of them has belongs.
            $OldRemainder = if ($State26.Strict) { 'new-only.txt' } else { '' }
            $NewRemainder = if ($State26.Strict) { 'old-only.txt' } else { '' }
            $Whole = (Test-WholeVersion -InstallRoot $InstallRoot26 -Version 'old' -Files $OldFiles26 -OnlyInTheOther $OldRemainder) -or
                (Test-WholeVersion -InstallRoot $InstallRoot26 -Version 'new' -Files $NewFiles26 -OnlyInTheOther $NewRemainder)
            Assert-True $Whole "The next run did not find one whole version ($($State26.Label))."
            foreach ($Snapshot in @(Get-ChildItem -LiteralPath $Snapshots26 -Directory | Sort-Object -Property { [int]$_.Name })) {
                $RecoveryPoints++
                Add-State -Directory $Snapshot.FullName -Strict $State26.Strict -Interrupts $false -Label "$($State26.Label), next run interrupted after $($Snapshot.Name)"
            }
            & $Engine -InstallRoot $InstallRoot26 -PayloadZip $NewZip26 -Version '2.0.0' -CloseHeldPrograms
            Assert-True (Test-WholeVersion -InstallRoot $InstallRoot26 -Version 'new' -Files $NewFiles26 -OnlyInTheOther 'old-only.txt') "The next upgrade did not install one whole version ($($State26.Label))."
        }
    }
    finally { Remove-Item -Path 'Env:MORPHEUS_SWEEP_*' -ErrorAction SilentlyContinue }
    Write-Host "Killed after each file operation: $KillPoints points; next runs interrupted: $RecoveryPoints points; $KilledStates distinct states."

    # The scenarios below start programs again: those of the scenarios above have ended.
    Remove-Item -LiteralPath $StopSignal -Force

    function Get-Refusal([hashtable] $Arguments, [string] $Name) {
        $Log = Join-Path $Root "logs-$Name\install.log"
        $Report = Join-Path $Root "report-$Name.ini"
        $Refused = $false
        try { & $Engine @Arguments -FailureLogPath $Log -ReportPath $Report } catch { $Refused = $true }
        Assert-True $Refused "The engine did not refuse ($Name)."
        Assert-True (Test-Path -LiteralPath $Log) "The refusal was not logged ($Name)."
        return [pscustomobject]@{ Log = Get-Content -Raw -LiteralPath $Log; Report = Read-Report -Path $Report }
    }

    # Scenario 27: a refusal says 'held' only of what another program holds, and speaks of a previous version only when
    # there is one. Here Windows refuses the move for access rights, then a first installation has a bad payload.
    $InstallRoot27 = Join-Path $Root 'install27'
    & $Engine -InstallRoot $InstallRoot27 -PayloadZip $PayloadZip2 -Version '2.0.0'
    $User27 = '*' + [System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value
    & icacls.exe $InstallRoot27 /deny "${User27}:(DC)" | Out-Null
    & icacls.exe (Join-Path $InstallRoot27 'sub') /deny "${User27}:(DE)" | Out-Null
    try {
        $Denied27 = Get-Refusal -Name 'denied' -Arguments @{ InstallRoot = $InstallRoot27; PayloadZip = $PayloadZip1; Version = '3.0.0'; ReleaseWaitSeconds = 0 }
    }
    finally {
        & icacls.exe (Join-Path $InstallRoot27 'sub') /remove:d $User27 | Out-Null
        & icacls.exe $InstallRoot27 /remove:d $User27 | Out-Null
    }
    Assert-True (-not $Denied27.Log.Contains('held:')) "A refused access is reported as a held file: $($Denied27.Log)"
    Assert-True ($Denied27.Report -match '(?m)^HeldPath=\r?$') "The report names a held file although none is: $($Denied27.Report)"
    Assert-True ($Denied27.Report -match '(?m)^Reason=.*install27\\sub') "The report does not say what could not be replaced: $($Denied27.Report)"
    Assert-True ($Denied27.Report -match '(?m)^PreviousVersionKept=1\r?$') "The report does not say that the previous version is kept: $($Denied27.Report)"
    Assert-Content -Path (Join-Path $InstallRoot27 'morpheus.exe') -Expected 'v2-exe' -Message 'A refused access changed the installed version.'
    $First27 = Get-Refusal -Name 'first' -Arguments @{ InstallRoot = (Join-Path $Root 'install27-first'); PayloadZip = $CorruptZip; Version = '1.0.0' }
    Assert-True ($First27.Report -match '(?m)^PreviousVersionKept=0\r?$') "A failed first installation speaks of a previous version: $($First27.Report)"
    Assert-True (-not $First27.Log.Contains('previous version')) "A failed first installation logs a previous version: $($First27.Log)"
    # A program that only works in a directory holds that directory and no file: the refusal names the directory.
    foreach ($Working in @('sub', 'sub\deep')) {
        $WorkingDirectory27 = Join-Path $InstallRoot27 $Working
        New-Item -ItemType Directory -Force -Path $WorkingDirectory27 | Out-Null
        $Worker27 = Start-Process -FilePath $ClientExe -ArgumentList "client `"$StopSignal`" none none once 0" -WorkingDirectory $WorkingDirectory27 -PassThru -WindowStyle Hidden
        $Name27 = 'working-' + $Working.Replace('\', '-')
        $Held27 = Get-Refusal -Name $Name27 -Arguments @{ InstallRoot = $InstallRoot27; PayloadZip = $PayloadZip1; Version = '3.0.0'; ReleaseWaitSeconds = 0 }
        Assert-True (-not $Worker27.HasExited) 'Test setup: the program that works in the directory ended.'
        Assert-True ($Held27.Report -match '(?m)^Reason=.*install27\\sub.*working directory') "The refusal does not explain a directory in use ($Working): $($Held27.Report)"
        Assert-True ($Held27.Report -notmatch '(?m)^HeldPath=.*\.\w+\r?$') "The refusal names a file although none is held ($Working): $($Held27.Report)"
    }

    # Scenario 28: a directory MORPHEUS did not create is refused as such. Its programs are neither named nor closed, not
    # even when a journal lies there and settling it meets a file they hold.
    $ForeignRoot28 = Join-Path $Root 'foreign28'
    New-Payload -Directory $ForeignRoot28 -Files @{ 'app\held.txt' = 'mine' }
    Copy-Item -LiteralPath $ClientExe -Destination (Join-Path $ForeignRoot28 'other.exe')
    $Client28 = Start-Client -Name 'client28' -Executable (Join-Path $ForeignRoot28 'other.exe') -Restarts 'once' -Servers 1
    $Report28 = Join-Path $Root 'report28.ini'
    & $Engine -InstallRoot $ForeignRoot28 -SurveyPrograms -ReportPath $Report28
    Assert-True ((Read-Report -Path $Report28) -match '(?m)^Programs=0\r?$') 'The survey names the programs of a directory MORPHEUS did not create.'
    foreach ($Closes in @($false, $true)) {
        $Foreign28 = Get-Refusal -Name "foreign-$Closes" -Arguments @{ InstallRoot = $ForeignRoot28; PayloadZip = $PayloadZip1; Version = '1.0.0'; ReleaseWaitSeconds = 1; CloseHeldPrograms = $Closes }
        Assert-True ($Foreign28.Log.Contains('was not created by MORPHEUS') -and -not $Foreign28.Log.Contains('other.exe')) "The refusal does not speak of ownership: $($Foreign28.Log)"
    }
    Set-Journal -InstallRoot $ForeignRoot28 -Json '{"phase":"activating-payload","version":"3","payload":["app"]}'
    Assert-Refused -InstallRoot $ForeignRoot28 -PayloadZip $PayloadZip1 -Message 'Engine adopted a directory it does not own.' -CloseHeldPrograms
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client28')) -eq 1) 'A program of a directory MORPHEUS did not create was closed.'

    # Scenario 29: an error in the first lines of the engine reaches the log and the report too.
    $FailureLog29 = Join-Path $Root 'logs29\install.log'
    $Report29 = Join-Path $Root 'report29.ini'
    $Arguments29 = "-NoProfile -ExecutionPolicy Bypass -File `"$Engine`" -InstallRoot `"$Root\not|a|path`" " +
        "-PayloadZip `"$PayloadZip1`" -Version 1.0.0 -FailureLogPath `"$FailureLog29`" -ReportPath `"$Report29`""
    $Process = Start-Process -FilePath $PowerShellExe -ArgumentList $Arguments29 -Wait -PassThru -WindowStyle Hidden
    Assert-True ($Process.ExitCode -ne 0) 'An unusable installation path did not reach the exit code Setup reads.'
    Assert-True ((Test-Path -LiteralPath $FailureLog29) -and (Get-Content -Raw -LiteralPath $FailureLog29).Contains('installation refused')) 'An error in the first lines of the engine was not logged.'
    Assert-True ((Read-Report -Path $Report29) -match '(?m)^Reason=\S') 'An error in the first lines of the engine was not reported.'

    # Scenario 30: a program of another directory whose path has the form of a short name and cannot be read refuses
    # nothing: the upgrade goes on.
    $Denied30 = Join-Path $Root 'denied~1'
    New-Payload -Directory $Denied30 -Files @{ 'inner\app\held.txt' = 'x' }
    Copy-Item -LiteralPath $ClientExe -Destination (Join-Path $Denied30 'inner\other.exe')
    [void](Start-Client -Name 'client30' -Executable (Join-Path $Denied30 'inner\other.exe') -Restarts 'once' -Servers 1)
    $InstallRoot30 = Join-Path $Root 'install30'
    & $Engine -InstallRoot $InstallRoot30 -PayloadZip $PayloadZip1 -Version '1.0.0'
    & icacls.exe $Denied30 /deny "${User27}:(OI)(CI)(R,X)" | Out-Null
    try { & $Engine -InstallRoot $InstallRoot30 -PayloadZip $PayloadZip2 -Version '2.0.0' }
    finally { & icacls.exe $Denied30 /remove:d $User27 | Out-Null }
    Assert-Content -Path (Join-Path $InstallRoot30 'morpheus.exe') -Expected 'v2-exe' -Message 'An unreadable program of another directory refused the upgrade.'
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client30')) -eq 1) 'Test setup: the unreadable program was not running.'

    # Scenario 31: a program started after the first check, while the engine waits for a held file, is not closed without
    # the switch either.
    $InstallRoot31 = Join-Path $Root 'install31'
    & $Engine -InstallRoot $InstallRoot31 -PayloadZip $ProgramZip -Version '1.0.0'
    $Handle = [System.IO.File]::Open((Join-Path $InstallRoot31 'morpheus.exe'), 'Open', 'Read', 'Read')
    try {
        $Arguments31 = "-NoProfile -ExecutionPolicy Bypass -File `"$Engine`" -InstallRoot `"$InstallRoot31`" -PayloadZip `"$NextZip`" -Version 2.0.0 -ReleaseWaitSeconds 8"
        $Waiting31 = Start-Process -FilePath $PowerShellExe -ArgumentList $Arguments31 -PassThru -WindowStyle Hidden
        [void]$Waiting31.Handle
        Wait-ForFile -Path (Join-Path $InstallRoot31 '.install-journal.json')
        [void](Start-Client -Name 'client31' -Executable (Join-Path $InstallRoot31 'morpheus.exe') -Restarts 'once' -Servers 1)
        Assert-True (-not $Waiting31.HasExited) 'Test setup: the engine ended before the late program started.'
        $Waiting31.WaitForExit()
    }
    finally { $Handle.Close() }
    Assert-True ($Waiting31.ExitCode -ne 0) 'Engine reported success although morpheus.exe stayed held.'
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client31')) -eq 1) 'A program started after the first check was closed without the explicit switch.'
    Assert-True (Test-ProgramVersion -InstallRoot $InstallRoot31 -Version 'installed') 'The refused upgrade changed the installation.'

    # Scenario 32: when Windows does not give the list of programs, the engine goes on without the first check and closes
    # nothing; the held file then refuses the upgrade, and the installed version comes back.
    $InstallRoot32 = Join-Path $Root 'install32'
    & $Engine -InstallRoot $InstallRoot32 -PayloadZip $ProgramZip -Version '1.0.0'
    [void](Start-Client -Name 'client32' -Executable (Join-Path $InstallRoot32 'morpheus.exe') -Restarts 'once' -Servers 1)
    function Get-CimInstance { throw 'the list of programs is not available' }
    try { $Unlisted32 = Get-Refusal -Name 'unlisted' -Arguments @{ InstallRoot = $InstallRoot32; PayloadZip = $NextZip; Version = '2.0.0'; ReleaseWaitSeconds = 1 } }
    finally { Remove-Item -LiteralPath Function:Get-CimInstance }
    Assert-True ($Unlisted32.Log.Contains('could not be listed') -and $Unlisted32.Log.Contains('app\held.txt')) "The refusal does not say that the list is missing, or which file is held: $($Unlisted32.Log)"
    Assert-True ($Unlisted32.Report -match '(?m)^Listed=0\r?$') "The report does not say that the list is missing: $($Unlisted32.Report)"
    Assert-True ((Get-RunningCount -Ids (Get-ServerIds -Name 'client32')) -eq 1) 'A program was closed although the list is missing.'
    Assert-True (Test-ProgramVersion -InstallRoot $InstallRoot32 -Version 'installed') 'The previous version was not restored although the list is missing.'

    Write-Host 'MORPHEUS transactional upgrade verification: PASS' -ForegroundColor Green
    Write-Host ('fresh-install=PASS idempotent=PASS upgrade-obsolete-cleanup=PASS foreign-refusal=PASS reparse-refusal=PASS verify-before-activate=PASS checksum-mismatch=PASS crash-recovery=PASS held-briefly=PASS held-refusal-keeps-installed=PASS retry-after-failure=PASS crash-while-setting-aside=PASS ' +
        'failed-activation=PASS failed-restoration=PASS crash-after-activation=PASS unknown-journal=PASS ' +
        'obsolete-rollback=PASS foreign-with-journal=PASS exit-code=PASS foreign-module-path=PASS program-survey=PASS open-programs-refusal=PASS ' +
        "accepted-close=PASS relaunching-client=PASS short-path=$ShortPath24 foreign-holder=PASS killed-after-each-operation=PASS($KillPoints points, $RecoveryPoints points of the next runs, $KilledStates distinct states) " +
        'refusal-without-held-file=PASS first-installation-refusal=PASS foreign-programs=PASS early-error=PASS unreadable-program=PASS late-program=PASS missing-list=PASS')
}
finally {
    # The stand-in programs end by themselves when this file appears; no process is searched for or stopped here.
    if (Test-Path -LiteralPath $Root) { Set-Content -LiteralPath (Join-Path $Root 'stop.signal') -Value 'stop' -Encoding ascii }
    Start-Sleep -Milliseconds 500
    Remove-Item -LiteralPath $Root -Recurse -Force -ErrorAction SilentlyContinue
}
