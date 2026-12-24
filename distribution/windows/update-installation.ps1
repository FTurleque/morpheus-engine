[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $InstallRoot,

    [Parameter(Mandatory = $true)]
    [string] $PayloadZip,

    [string] $ExpectedPayloadSha256 = '',

    [string] $Version = '',

    # How long one pass over the installation (setting aside, activating, restoring) waits for files another process
    # holds open before it gives up.
    [ValidateRange(0, 600)]
    [int] $ReleaseWaitSeconds = 30,

    # Where a refused installation writes its reason: Setup runs this script hidden and only sees its exit code.
    [string] $FailureLogPath = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

# Started from a PowerShell 7 terminal, Windows PowerShell inherits that edition's module path and would load modules
# it cannot run (Expand-Archive, Get-FileHash): the modules of the running edition come first.
$env:PSModulePath = (Join-Path $PSHOME 'Modules') + ';' + $env:PSModulePath

trap {
    if (-not [string]::IsNullOrWhiteSpace($FailureLogPath)) {
        try {
            New-Item -ItemType Directory -Force -Path (Split-Path -Parent $FailureLogPath) | Out-Null
            $Line = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ') + ' installation refused: ' + $_.Exception.Message
            Add-Content -LiteralPath $FailureLogPath -Value $Line -Encoding UTF8
        }
        catch { Write-Warning "Could not write the installation failure log: $($_.Exception.Message)" }
    }
    break
}

if (-not (Test-Path -LiteralPath $PayloadZip -PathType Leaf)) {
    throw "MORPHEUS installation payload not found: $PayloadZip"
}

$InstallRoot = [System.IO.Path]::GetFullPath($InstallRoot)
$OwnershipMarker = Join-Path $InstallRoot '.morpheus-install.json'
$StagingDir = Join-Path $InstallRoot '.install-staging'
$RollbackDir = Join-Path $InstallRoot '.install-rollback'
$JournalPath = Join-Path $InstallRoot '.install-journal.json'
$JournalDraftPath = Join-Path $InstallRoot '.install-journal.json.new'
$ReservedNames = @('.morpheus-install.json', '.install-staging', '.install-rollback', '.install-journal.json',
    '.install-journal.json.new')

function Test-ReparsePointOnPath([string] $Path) {
    $Current = $Path
    while (-not [string]::IsNullOrWhiteSpace($Current)) {
        if (Test-Path -LiteralPath $Current) {
            $Item = Get-Item -LiteralPath $Current -Force
            if ($Item.Attributes -band [System.IO.FileAttributes]::ReparsePoint) {
                return $true
            }
        }
        $Parent = Split-Path -Parent $Current
        if ($Parent -eq $Current) { break }
        $Current = $Parent
    }
    return $false
}

function Get-FileSha256([string] $Path) {
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

# An antivirus or an indexer opens files just after they are written, and Windows refuses to move or delete a file, or
# the directory above it, while a handle is open on it. Such a handle is released within seconds; a program in use is
# not, and the wait is bounded for it.
function Get-ReleaseDeadline {
    return [DateTime]::UtcNow.AddSeconds($ReleaseWaitSeconds)
}

function Invoke-WhenReleased([scriptblock] $FileOperation, [string] $HeldPath, [DateTime] $GiveUpAt) {
    while ($true) {
        try {
            & $FileOperation
            return
        }
        catch {
            if ([DateTime]::UtcNow -ge $GiveUpAt) {
                throw ("MORPHEUS could not replace $HeldPath within $ReleaseWaitSeconds s; " +
                    "close the programs that use it and retry: $($_.Exception.Message)")
            }
            Start-Sleep -Milliseconds 250
        }
    }
}

function Remove-WhenReleased([string] $Path, [DateTime] $Deadline) {
    Invoke-WhenReleased -HeldPath $Path -GiveUpAt $Deadline -FileOperation {
        if (Test-Path -LiteralPath $Path) { Remove-Item -LiteralPath $Path -Recurse -Force }
    }
}

# .NET moves refuse an existing target; Move-Item would move a directory inside it.
function Move-EntriesWhenReleased([object[]] $Entries, [string] $Destination) {
    $Deadline = Get-ReleaseDeadline
    foreach ($Entry in $Entries) {
        $Source = $Entry.FullName
        $Target = Join-Path $Destination $Entry.Name
        Invoke-WhenReleased -HeldPath $Source -GiveUpAt $Deadline -FileOperation {
            if ([System.IO.Directory]::Exists($Source)) { [System.IO.Directory]::Move($Source, $Target) }
            else { [System.IO.File]::Move($Source, $Target) }
        }
    }
}

# Leftovers that hold nothing of the installed version: the next run removes what stays.
function Remove-Leftover([string] $Path) {
    try { Remove-WhenReleased -Path $Path -Deadline (Get-ReleaseDeadline) }
    catch { Write-Warning $_.Exception.Message }
}

function Get-Entries([string] $Directory) {
    if (-not (Test-Path -LiteralPath $Directory -PathType Container)) { return }
    Get-ChildItem -LiteralPath $Directory -Force
}

function Get-LiveEntries {
    Get-Entries -Directory $InstallRoot | Where-Object { $ReservedNames -notcontains $_.Name }
}

function Assert-NoReparsePoint {
    if (Test-ReparsePointOnPath -Path $InstallRoot) {
        throw "MORPHEUS installation root contains a reparse point/symlink; refusing to install: $InstallRoot"
    }
}

# A transactional upgrade must never silently take over a directory it did not create: an unrelated non-empty
# folder the user pointed the installer at is refused, not adopted. The ownership marker is the only proof
# that a non-empty {app} belongs to MORPHEUS. The engine's own staging, rollback and journal are not foreign
# content: a fresh install that failed leaves them without a marker, and the next attempt must be possible.
function Assert-OwnedOrEmptyInstallRoot {
    if (@(Get-LiveEntries).Count -eq 0) {
        return
    }
    if (-not (Test-Path -LiteralPath $OwnershipMarker -PathType Leaf)) {
        throw "MORPHEUS installation root is not empty and was not created by MORPHEUS; refusing to install: $InstallRoot"
    }
}

# The journal says what the files in place are, so that rolling back never deletes one of the installed version:
#   setting-aside       every file in place belongs to the installed version; the others are in the rollback
#   activating-payload  the installed version is entirely in the rollback; the payload names in place are the payload's
#   restoring           the payload is entirely removed; every file in place belongs to the installed version again
#   committed           the payload is entirely in place; the rollback is obsolete
# It is replaced in one step: a crash leaves the previous phase or the new one, never half a file.
function Write-Journal([string] $Phase) {
    $Journal = [ordered]@{
        phase = $Phase
        version = $Version
        payload = @($script:PayloadNames)
        updatedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    }
    Invoke-WhenReleased -HeldPath $JournalPath -GiveUpAt (Get-ReleaseDeadline) -FileOperation {
        ($Journal | ConvertTo-Json -Depth 8) | Set-Content -LiteralPath $JournalDraftPath -Encoding UTF8
        if ([System.IO.File]::Exists($JournalPath)) {
            [System.IO.File]::Replace($JournalDraftPath, $JournalPath, [NullString]::Value)
        }
        else { [System.IO.File]::Move($JournalDraftPath, $JournalPath) }
    }
}

function Remove-Journal {
    Remove-Leftover -Path $JournalDraftPath
    Remove-Leftover -Path $JournalPath
}

function Restore-FromRollback {
    Move-EntriesWhenReleased -Entries @(Get-Entries -Directory $RollbackDir) -Destination $InstallRoot
    Remove-Leftover -Path $RollbackDir
    Remove-Leftover -Path $StagingDir
    Remove-Journal
}

# A failure here keeps the journal and the rollback: the next run takes the restoration up where it stopped.
function Restore-InstalledVersion([string] $Phase) {
    if ($Phase -eq 'activating-payload') {
        $Deadline = Get-ReleaseDeadline
        foreach ($Name in $script:PayloadNames) {
            Remove-WhenReleased -Path (Join-Path $InstallRoot $Name) -Deadline $Deadline
        }
        Write-Journal -Phase 'restoring'
    }
    Restore-FromRollback
}

# The new version is in place: a marker that cannot be written yet is a warning, and the journal stays for the next run
# to write it.
function Complete-CommittedTransaction([string] $CommittedVersion) {
    $Marker = [ordered]@{
        ownedBy = 'MORPHEUS'
        version = $CommittedVersion
        installedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
    }
    $MarkerIsWritten = $true
    try {
        Invoke-WhenReleased -HeldPath $OwnershipMarker -GiveUpAt (Get-ReleaseDeadline) -FileOperation {
            ($Marker | ConvertTo-Json -Depth 4) | Set-Content -LiteralPath $OwnershipMarker -Encoding UTF8
        }
    }
    catch {
        Write-Warning $_.Exception.Message
        $MarkerIsWritten = $false
    }
    Remove-Leftover -Path $RollbackDir
    Remove-Leftover -Path $StagingDir
    if ($MarkerIsWritten -and -not (Test-Path -LiteralPath $RollbackDir)) { Remove-Journal }
}

# MORPHEUS 1.2.1 and older write 'activating' before they set the installed version aside and keep it until the end;
# a damaged journal says nothing at all. The files then decide. A saved entry whose name is free always goes back. When
# the name is taken, the file in place is the one to keep if the payload under that name was not activated (it is still
# staged) or if every activation was (nothing is staged and morpheus.exe is in place); otherwise it is the payload's.
function Test-InstalledExe {
    return Test-Path -LiteralPath (Join-Path $InstallRoot 'morpheus.exe') -PathType Leaf
}

function Restore-FromUnknownPhase {
    $NothingLeftToActivate = @(Get-Entries -Directory $StagingDir).Count -eq 0 -and (Test-InstalledExe)
    $Deadline = Get-ReleaseDeadline
    foreach ($Saved in @(Get-Entries -Directory $RollbackDir)) {
        $InPlace = Join-Path $InstallRoot $Saved.Name
        if (-not (Test-Path -LiteralPath $InPlace)) { continue }
        if ($NothingLeftToActivate -or (Test-Path -LiteralPath (Join-Path $StagingDir $Saved.Name))) {
            Remove-WhenReleased -Path $Saved.FullName -Deadline $Deadline
        }
        else { Remove-WhenReleased -Path $InPlace -Deadline $Deadline }
    }
    Restore-FromRollback
}

# If a previous run stopped after it started to touch the installation, its journal is still there: a committed
# transaction is completed, any other is rolled back, then the fresh request proceeds.
function Resume-InterruptedTransaction {
    if (-not (Test-Path -LiteralPath $JournalPath -PathType Leaf)) {
        if (@(Get-Entries -Directory $RollbackDir).Count -ne 0 -and -not (Test-InstalledExe)) { Restore-FromUnknownPhase }
        return
    }
    Write-Warning 'Found an interrupted MORPHEUS installation transaction; settling it before continuing.'
    $Phase = ''
    $JournalVersion = ''
    # A journal another process holds is not a damaged one: it refuses the run and keeps what it says.
    $JournalText = Invoke-WhenReleased -HeldPath $JournalPath -GiveUpAt (Get-ReleaseDeadline) -FileOperation {
        [System.IO.File]::ReadAllText($JournalPath)
    }
    try {
        $Journal = $JournalText | ConvertFrom-Json
        $Phase = [string]$Journal.phase
        if (@('activating-payload', 'committed') -contains $Phase) {
            $JournalVersion = [string]$Journal.version
            $script:PayloadNames = @($Journal.payload | Where-Object {
                    $_ -and $ReservedNames -notcontains $_ -and $_ -eq [System.IO.Path]::GetFileName($_) -and $_ -notin '.', '..' })
        }
    }
    catch {
        Write-Warning 'The interrupted transaction left an unreadable journal; the files in place decide.'
        $Phase = ''
    }
    switch ($Phase) {
        'committed' { Complete-CommittedTransaction -CommittedVersion $JournalVersion }
        { @('setting-aside', 'activating-payload', 'restoring') -contains $_ } { Restore-InstalledVersion -Phase $Phase }
        # Written by 1.2.1 before it touches anything.
        'staged' { Remove-Journal }
        default { Restore-FromUnknownPhase }
    }
}

# Before the extraction: a payload that is not the expected one never reaches the installation directory.
function Assert-PayloadChecksum {
    if (-not [string]::IsNullOrWhiteSpace($ExpectedPayloadSha256)) {
        $Actual = Get-FileSha256 -Path $PayloadZip
        if (-not $Actual.Equals($ExpectedPayloadSha256, [StringComparison]::OrdinalIgnoreCase)) {
            throw "MORPHEUS installation payload checksum mismatch: expected=$ExpectedPayloadSha256 actual=$Actual"
        }
    }
}

function Expand-Payload {
    Remove-WhenReleased -Path $StagingDir -Deadline (Get-ReleaseDeadline)
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
    Expand-Archive -LiteralPath $PayloadZip -DestinationPath $StagingDir -Force
}

function Test-StagedPayload {
    $Exe = Join-Path $StagingDir 'morpheus.exe'
    if (-not (Test-Path -LiteralPath $Exe -PathType Leaf)) {
        throw "Staged MORPHEUS payload is missing morpheus.exe: $StagingDir"
    }
    $Reserved = @(Get-Entries -Directory $StagingDir | Where-Object { $ReservedNames -contains $_.Name })
    if ($Reserved.Count -ne 0) {
        throw "Staged MORPHEUS payload uses a name the installation engine reserves: $($Reserved[0].Name)"
    }
}

$script:PayloadNames = @()
New-Item -ItemType Directory -Force -Path $InstallRoot | Out-Null
Assert-NoReparsePoint
Resume-InterruptedTransaction
Assert-OwnedOrEmptyInstallRoot

Assert-PayloadChecksum
Expand-Payload
Test-StagedPayload
$script:PayloadNames = @(Get-Entries -Directory $StagingDir | ForEach-Object { $_.Name })

# A rollback no journal speaks of is obsolete. It goes before the transaction starts: rolling back would restore it.
Remove-WhenReleased -Path $RollbackDir -Deadline (Get-ReleaseDeadline)
New-Item -ItemType Directory -Force -Path $RollbackDir | Out-Null

$Phase = 'setting-aside'
Write-Journal -Phase $Phase
try {
    Move-EntriesWhenReleased -Entries @(Get-LiveEntries) -Destination $RollbackDir
    Write-Journal -Phase 'activating-payload'
    $Phase = 'activating-payload'
    # Anything present in the previous version but absent from the new payload simply never comes back here --
    # this is the obsolete-file cleanup an upgrade requires, without a separate deletion pass.
    Move-EntriesWhenReleased -Entries @(Get-Entries -Directory $StagingDir) -Destination $InstallRoot
    Write-Journal -Phase 'committed'
}
catch {
    $Cause = $_.Exception.Message
    Write-Warning "MORPHEUS installation activation failed; rolling back: $Cause"
    try { Restore-InstalledVersion -Phase $Phase }
    catch {
        throw ("$Cause -- the previous version is kept in $RollbackDir but is not fully restored; " +
            "running the installer again restores it: $($_.Exception.Message)")
    }
    throw $Cause
}
Complete-CommittedTransaction -CommittedVersion $Version

Write-Host "MORPHEUS installation activated: $InstallRoot"
