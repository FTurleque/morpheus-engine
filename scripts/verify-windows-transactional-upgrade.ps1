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

    # Scenario 9: a file held for a few seconds (an antivirus reading what was just written) delays the activation
    # and does not fail it. The holder signals once it has the file, so the engine always meets the held file.
    $InstallRoot9 = Join-Path $Root 'install9'
    & $Engine -InstallRoot $InstallRoot9 -PayloadZip $PayloadZip2 -Version '2.0.0'
    $HeldSignal = Join-Path $Root 'held.signal'
    $Holder = Start-Job -ArgumentList (Join-Path $InstallRoot9 'sub\nested.txt'), $HeldSignal -ScriptBlock {
        param($Path, $Signal)
        $Handle = [System.IO.File]::Open($Path, 'Open', 'Read', 'ReadWrite')
        try { Set-Content -LiteralPath $Signal -Value 'held' -Encoding ascii; Start-Sleep -Seconds 3 }
        finally { $Handle.Close() }
    }
    try {
        $Deadline = [DateTime]::UtcNow.AddSeconds(60)
        while (-not (Test-Path -LiteralPath $HeldSignal)) {
            Assert-True ([DateTime]::UtcNow -lt $Deadline) 'Test setup could not hold a file of the installation.'
            Start-Sleep -Milliseconds 100
        }
        & $Engine -InstallRoot $InstallRoot9 -PayloadZip $PayloadZip1 -Version '3.0.0'
    }
    finally {
        Wait-Job $Holder -Timeout 30 | Out-Null
        Remove-Job $Holder -Force
    }
    Assert-True ((Get-Content -Raw -LiteralPath (Join-Path $InstallRoot9 'morpheus.exe')) -eq 'v1-exe') 'A briefly held file prevented the upgrade.'
    Assert-True (-not (Test-Path -LiteralPath (Join-Path $InstallRoot9 'sub'))) 'A briefly held file left an obsolete directory behind.'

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

    Write-Host 'MORPHEUS transactional upgrade verification: PASS' -ForegroundColor Green
    Write-Host 'fresh-install=PASS idempotent=PASS upgrade-obsolete-cleanup=PASS foreign-refusal=PASS reparse-refusal=PASS verify-before-activate=PASS checksum-mismatch=PASS crash-recovery=PASS held-briefly=PASS held-refusal-keeps-installed=PASS retry-after-failure=PASS crash-while-setting-aside=PASS'
}
finally {
    Remove-Item -LiteralPath $Root -Recurse -Force -ErrorAction SilentlyContinue
}
