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
$ReservedNames = @('.morpheus-install.json', '.install-staging', '.install-rollback', '.install-journal.json')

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

# A transactional upgrade must never silently take over a directory it did not create: an unrelated non-empty
# folder the user pointed the installer at is refused, not adopted. The ownership marker is the only proof
# that a non-empty {app} belongs to MORPHEUS. The engine's own staging, rollback and journal are not foreign
# content: a fresh install that failed leaves them without a marker, and the next attempt must be possible.
function Assert-SafeInstallRoot {
    if (Test-ReparsePointOnPath -Path $InstallRoot) {
        throw "MORPHEUS installation root contains a reparse point/symlink; refusing to install: $InstallRoot"
    }
    if (-not (Test-Path -LiteralPath $InstallRoot -PathType Container)) {
        return
    }
    if (@(Get-LiveEntries).Count -eq 0) {
        return
    }
    if (-not (Test-Path -LiteralPath $OwnershipMarker -PathType Leaf)) {
        throw "MORPHEUS installation root is not empty and was not created by MORPHEUS; refusing to install: $InstallRoot"
    }
}

function Write-JournalPhase([string] $Phase) {
    $Journal = [ordered]@{
        phase = $Phase
        updatedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
        installRoot = $InstallRoot
        payloadZip = $PayloadZip
    }
    ($Journal | ConvertTo-Json -Depth 8) | Set-Content -LiteralPath $JournalPath -Encoding UTF8
}

function Remove-JournalIfPresent {
    Remove-Item -LiteralPath $JournalPath -Force -ErrorAction SilentlyContinue
}

function Get-LiveEntries {
    return @(Get-ChildItem -LiteralPath $InstallRoot -Force -ErrorAction SilentlyContinue |
        Where-Object { $ReservedNames -notcontains $_.Name })
}

# An antivirus or an indexer opens files just after they are written, and Windows refuses to move a file, or the
# directory above it, while a handle is open on it. Such a handle is released within seconds; a program in use is
# not, and the wait is bounded for it.
function Move-EntriesWhenReleased([object[]] $Entries, [string] $Destination) {
    $Deadline = [DateTime]::UtcNow.AddSeconds($ReleaseWaitSeconds)
    foreach ($Entry in $Entries) {
        while ($true) {
            try {
                Move-Item -LiteralPath $Entry.FullName -Destination (Join-Path $Destination $Entry.Name) -Force
                break
            }
            catch {
                if ([DateTime]::UtcNow -ge $Deadline) {
                    throw "MORPHEUS could not move $($Entry.FullName) within $ReleaseWaitSeconds s; close the programs that use it and retry: $($_.Exception.Message)"
                }
                Start-Sleep -Milliseconds 250
            }
        }
    }
}

# The live entries are the payload being activated only once the installed version is entirely set aside
# (phase 'activating'). Before that they are files of the installed version, and rolling back must keep them.
function Restore-InstalledVersion([bool] $InstalledVersionIsSetAside) {
    if ($InstalledVersionIsSetAside) {
        foreach ($Entry in (Get-LiveEntries)) {
            Remove-Item -LiteralPath $Entry.FullName -Recurse -Force -ErrorAction SilentlyContinue
        }
    }
    if (Test-Path -LiteralPath $RollbackDir -PathType Container) {
        Move-EntriesWhenReleased -Entries @(Get-ChildItem -LiteralPath $RollbackDir -Force) -Destination $InstallRoot
        Remove-Item -LiteralPath $RollbackDir -Recurse -Force -ErrorAction SilentlyContinue
    }
    Remove-Item -LiteralPath $StagingDir -Recurse -Force -ErrorAction SilentlyContinue
}

# If a previous run crashed after it started to touch the installation, its journal is still there: the safest
# recovery is always to roll back that interrupted transaction rather than guess whether it finished, then proceed
# with the fresh request.
function Resume-InterruptedTransaction {
    if (-not (Test-Path -LiteralPath $JournalPath -PathType Leaf)) {
        return
    }
    Write-Warning 'Found an interrupted MORPHEUS installation transaction; rolling it back before continuing.'
    # A journal the crash truncated names no phase: nothing proves the live files are not the installed version's.
    $InterruptedPhase = ''
    try { $InterruptedPhase = [string](Get-Content -Raw -LiteralPath $JournalPath | ConvertFrom-Json).phase }
    catch { Write-Warning 'The interrupted transaction left an unreadable journal; keeping the files in place.' }
    Restore-InstalledVersion -InstalledVersionIsSetAside ($InterruptedPhase -eq 'activating')
    Remove-JournalIfPresent
}

function Expand-Payload {
    if (Test-Path -LiteralPath $StagingDir) {
        Remove-Item -LiteralPath $StagingDir -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $StagingDir | Out-Null
    Expand-Archive -LiteralPath $PayloadZip -DestinationPath $StagingDir -Force
}

function Test-StagedPayload {
    $Exe = Join-Path $StagingDir 'morpheus.exe'
    if (-not (Test-Path -LiteralPath $Exe -PathType Leaf)) {
        throw "Staged MORPHEUS payload is missing morpheus.exe: $StagingDir"
    }
    if (-not [string]::IsNullOrWhiteSpace($ExpectedPayloadSha256)) {
        $Actual = Get-FileSha256 -Path $PayloadZip
        if (-not $Actual.Equals($ExpectedPayloadSha256, [StringComparison]::OrdinalIgnoreCase)) {
            throw "MORPHEUS installation payload checksum mismatch: expected=$ExpectedPayloadSha256 actual=$Actual"
        }
    }
}

function Move-LiveEntriesToRollback {
    if (Test-Path -LiteralPath $RollbackDir) {
        Remove-Item -LiteralPath $RollbackDir -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $RollbackDir | Out-Null
    Move-EntriesWhenReleased -Entries (Get-LiveEntries) -Destination $RollbackDir
}

# Anything present in the previous version but absent from the new payload simply never comes back here --
# this is the obsolete-file cleanup an upgrade requires, without a separate deletion pass.
function Move-StagedEntriesToLive {
    Move-EntriesWhenReleased -Entries @(Get-ChildItem -LiteralPath $StagingDir -Force) -Destination $InstallRoot
}

New-Item -ItemType Directory -Force -Path $InstallRoot | Out-Null
Resume-InterruptedTransaction
Assert-SafeInstallRoot

Expand-Payload
Test-StagedPayload
Write-JournalPhase -Phase 'staged'

$InstalledVersionIsSetAside = $false
Write-JournalPhase -Phase 'setting-aside'
try {
    Move-LiveEntriesToRollback
    Write-JournalPhase -Phase 'activating'
    $InstalledVersionIsSetAside = $true
    Move-StagedEntriesToLive
}
catch {
    Write-Warning "MORPHEUS installation activation failed; rolling back: $($_.Exception.Message)"
    Restore-InstalledVersion -InstalledVersionIsSetAside $InstalledVersionIsSetAside
    Remove-JournalIfPresent
    throw
}

$Marker = [ordered]@{
    ownedBy = 'MORPHEUS'
    version = $Version
    installedAt = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
}
($Marker | ConvertTo-Json -Depth 4) | Set-Content -LiteralPath $OwnershipMarker -Encoding UTF8

Remove-Item -LiteralPath $RollbackDir -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item -LiteralPath $StagingDir -Recurse -Force -ErrorAction SilentlyContinue
Remove-JournalIfPresent

Write-Host "MORPHEUS installation activated: $InstallRoot"
