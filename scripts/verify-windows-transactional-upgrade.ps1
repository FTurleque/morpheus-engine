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

function Assert-Refused([string] $InstallRoot, [string] $PayloadZip, [string] $Message) {
    $Refused = $false
    try { & $Engine -InstallRoot $InstallRoot -PayloadZip $PayloadZip -Version '9.9.9' -ReleaseWaitSeconds 1 }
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
    # Inno Setup writes its uninstaller beside the payload; it sorts after morpheus.exe, so it is not set aside yet
    # when the held file stops the upgrade.
    Set-Content -LiteralPath (Join-Path $InstallRoot10 'unins000.exe') -Value 'uninstaller' -Encoding ascii -NoNewline
    $FailureLog10 = Join-Path $Root 'logs10\install.log'
    $Handle = [System.IO.File]::Open((Join-Path $InstallRoot10 'morpheus.exe'), 'Open', 'Read', 'Read')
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

    Write-Host 'MORPHEUS transactional upgrade verification: PASS' -ForegroundColor Green
    Write-Host ('fresh-install=PASS idempotent=PASS upgrade-obsolete-cleanup=PASS foreign-refusal=PASS reparse-refusal=PASS verify-before-activate=PASS checksum-mismatch=PASS crash-recovery=PASS held-briefly=PASS held-refusal-keeps-installed=PASS retry-after-failure=PASS crash-while-setting-aside=PASS ' +
        'failed-activation=PASS failed-restoration=PASS crash-after-activation=PASS unknown-journal=PASS ' +
        'obsolete-rollback=PASS foreign-with-journal=PASS exit-code=PASS foreign-module-path=PASS')
}
finally {
    Remove-Item -LiteralPath $Root -Recurse -Force -ErrorAction SilentlyContinue
}
