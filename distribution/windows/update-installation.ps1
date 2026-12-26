[CmdletBinding(DefaultParameterSetName = 'Install')]
param(
    [Parameter(Mandatory = $true)]
    [string] $InstallRoot,

    [Parameter(Mandatory = $true, ParameterSetName = 'Install')]
    [string] $PayloadZip,

    # Lists the programs started from the installation into -ReportPath and touches nothing.
    [Parameter(Mandatory = $true, ParameterSetName = 'Survey')]
    [switch] $SurveyPrograms,

    # Closes the programs started from the installation, and only those. Setup passes it after the user chose it; without
    # it, a program still open when the wait ends refuses the installation before any file is moved.
    [Parameter(ParameterSetName = 'Install')]
    [switch] $CloseHeldPrograms,

    [string] $ExpectedPayloadSha256 = '',

    [string] $Version = '',

    # How long one pass over the installation (setting aside, activating, restoring) waits for files another process
    # holds open before it gives up.
    [ValidateRange(0, 600)]
    [int] $ReleaseWaitSeconds = 30,

    # Where a refused installation writes its reason: Setup runs this script hidden and only sees its exit code.
    [string] $FailureLogPath = '',

    # Where Setup reads the programs of a survey, or what refused an installation, to show them in its window.
    [string] $ReportPath = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

# Started from a PowerShell 7 terminal, Windows PowerShell inherits that edition's module path and would load modules
# it cannot run (Expand-Archive, Get-FileHash): the modules of the running edition come first.
$env:PSModulePath = (Join-Path $PSHOME 'Modules') + ';' + $env:PSModulePath

$script:RefusalCause = $null
$script:ClosesPrograms = [bool]$CloseHeldPrograms
$script:PathsAreKnown = $false

# The trap covers the whole script. Every function it needs is defined before the first statement that can fail.
trap {
    Write-Refusal -Reason $_.Exception.Message
    break
}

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

# A program started by the short name of a directory keeps that form, even once its file is moved. Windows expands a short
# name only where the path exists, so the existing part is expanded and the rest is kept. Every program of the machine comes
# through here: a path that cannot be read stays as it is.
function Expand-ShortPath([string] $Path) {
    if (-not $Path.Contains('~')) { return $Path }
    try { return Expand-ExistingPart -Path $Path }
    catch { return $Path }
}

function Expand-ExistingPart([string] $Path) {
    $Existing = $Path
    $Rest = ''
    while (-not (Test-Path -LiteralPath $Existing)) {
        $Parent = Split-Path -Parent $Existing
        if ([string]::IsNullOrEmpty($Parent)) { return $Path }
        $Rest = '\' + (Split-Path -Leaf $Existing) + $Rest
        $Existing = $Parent
    }
    return [System.IO.Path]::GetFullPath($Existing).TrimEnd('\') + $Rest
}

# The marker is what makes a directory MORPHEUS's own; a first installation that was interrupted only left its journal or
# its rollback. Without any of them the programs that run from there are none of MORPHEUS's business.
function Test-InstallationTrace {
    return (Test-Path -LiteralPath $OwnershipMarker -PathType Leaf) -or (Test-Path -LiteralPath $JournalPath -PathType Leaf) -or
        @(Get-Entries -Directory $RollbackDir).Count -ne 0
}

# A program belongs to the installation when its executable is under the installation root. Its launcher is the first
# ancestor outside the installation: the packaged launcher starts itself again as a child. Windows reuses process ids, so
# an ancestor younger than its child is another program. A command line can carry a secret: it is not even requested.
function Get-InstallationPrograms {
    if (-not (Test-InstallationTrace)) { return [pscustomobject]@{ Listed = $true; Programs = @() } }
    try {
        $Processes = @(Get-CimInstance -ClassName Win32_Process -OperationTimeoutSec 15 -ErrorAction Stop `
                -Property Name, ProcessId, ParentProcessId, ExecutablePath, CreationDate)
    }
    catch {
        Write-Warning "The running programs could not be listed: $($_.Exception.Message)"
        return [pscustomobject]@{ Listed = $false; Programs = @() }
    }
    $Prefix = $InstallRoot.TrimEnd('\') + '\'
    $ById = @{}
    $InstallationIds = @{}
    foreach ($Process in $Processes) {
        $ById[$Process.ProcessId] = $Process
        $Executable = Expand-ShortPath -Path ([string]$Process.ExecutablePath)
        if ($Executable.StartsWith($Prefix, [StringComparison]::OrdinalIgnoreCase)) {
            $InstallationIds[$Process.ProcessId] = $Executable
        }
    }
    $Programs = @(foreach ($Process in $Processes) {
            if (-not $InstallationIds.ContainsKey($Process.ProcessId)) { continue }
            $Launcher = ''
            $Child = $Process
            for ($Depth = 0; $Depth -lt 32; $Depth++) {
                $Parent = $ById[$Child.ParentProcessId]
                if ($null -eq $Parent -or $Parent.CreationDate -gt $Child.CreationDate) { break }
                if (-not $InstallationIds.ContainsKey($Parent.ProcessId)) { $Launcher = [string]$Parent.Name; break }
                $Child = $Parent
            }
            [pscustomobject]@{
                Name = [string]$Process.Name; ProcessId = $Process.ProcessId; StartedAt = $Process.CreationDate
                Executable = $InstallationIds[$Process.ProcessId]; Launcher = $Launcher
            }
        })
    return [pscustomobject]@{ Listed = $true; Programs = $Programs }
}

# The process object is opened, then compared with the listed one, before it is stopped: the id of a program that ended
# meanwhile may already belong to another. Only the marker allows a close: a journal can lie in any directory, and settling
# it comes before the ownership check.
function Stop-InstallationPrograms {
    if (-not (Test-Path -LiteralPath $OwnershipMarker -PathType Leaf)) { return }
    foreach ($Program in (Get-InstallationPrograms).Programs) {
        try { $Process = [System.Diagnostics.Process]::GetProcessById([int]$Program.ProcessId) }
        catch { continue }
        try {
            [void]$Process.Handle
            if ([Math]::Abs(($Process.StartTime - $Program.StartedAt).TotalMilliseconds) -gt 10) { continue }
            $Process.Kill()
            if (-not $Process.WaitForExit(5000)) { Write-Warning "$($Program.Name) did not end after it was closed." }
        }
        catch { Write-Warning "$($Program.Name) could not be closed: $($_.Exception.Message)" }
        finally { $Process.Dispose() }
    }
}

# ERROR_SHARING_VIOLATION is the one answer that proves that another program holds the path. Missing rights, a full disk or
# a path that is too long refuse the same operation.
function Test-SharingViolation([object] $Failure) {
    while ($null -ne $Failure) {
        if ($Failure -is [System.IO.IOException] -and ($Failure.HResult -band 0xFFFF) -eq 32) { return $true }
        $Failure = $Failure.InnerException
    }
    return $false
}

# Windows refuses to move a directory and names only the directory; the user needs the file. An exclusive open is refused
# exactly when another program holds the file open.
function Find-HeldFile([string] $Path) {
    $Candidates = Get-ChildItem -LiteralPath $Path -Recurse -File -Force -ErrorAction SilentlyContinue |
        Select-Object -First 20000
    foreach ($File in $Candidates) {
        try { [System.IO.File]::Open($File.FullName, 'Open', 'Read', 'None').Dispose() }
        catch { if (Test-SharingViolation -Failure $_.Exception) { return $File.FullName } }
    }
    return ''
}

# A program that works in a directory holds the directory itself and none of its files. Nothing is returned when no program
# is seen holding the path: the reason Windows gave then has to speak.
function Find-HeldPath([string] $Path, [object] $Failure) {
    $HeldFile = Find-HeldFile -Path $Path
    if ($HeldFile -eq '' -and (Test-SharingViolation -Failure $Failure)) { return $Path }
    return $HeldFile
}

# What refuses the installation is recorded when the wait ends: restoring the installed version takes time, and the
# programs that caused the refusal may be gone when it is over. The first cause is the one to name.
function Save-RefusalCause([string] $HeldPath, [object] $Survey) {
    if ($null -ne $script:RefusalCause) { return }
    $script:RefusalCause = [pscustomobject]@{ HeldPath = $HeldPath; Survey = $Survey }
}

function Get-Advice([string] $Path, [string] $Holding) {
    $IsDirectory = Test-Path -LiteralPath $Path -PathType Container
    if ($Holding -eq '' -and $IsDirectory) {
        return 'no file in it is held; a program may have it as its working directory, or Windows refuses the access'
    }
    if ($Holding -eq '') { return 'no program is seen holding it' }
    if ($Holding -eq $Path -and $IsDirectory) { return 'a program has it as its working directory; close it and retry' }
    return 'close the programs that use it and retry'
}

function Get-ProgramGroups([object[]] $Programs) {
    $Programs | Group-Object -Property Name, Launcher | Sort-Object -Property Name | ForEach-Object {
        [pscustomobject]@{ Name = $_.Group[0].Name; Launcher = $_.Group[0].Launcher; Count = $_.Count }
    }
}

# An INI file, like the client detection report: Inno Setup's script has no JSON parser. UTF-16 is what the Windows INI
# functions read without depending on the code page.
function Write-Report([object] $Survey, [string] $HeldPath, [string] $Reason, [bool] $PreviousVersionKept) {
    if ([string]::IsNullOrWhiteSpace($ReportPath)) { return }
    $Groups = @(Get-ProgramGroups -Programs $Survey.Programs)
    $Lines = @('[Report]', "Listed=$([int]$Survey.Listed)", "HeldPath=$HeldPath", "Reason=$Reason",
        "PreviousVersionKept=$([int]$PreviousVersionKept)", "Programs=$($Groups.Count)")
    for ($Index = 0; $Index -lt $Groups.Count; $Index++) {
        $Lines += @("[Program$($Index + 1)]", "Name=$($Groups[$Index].Name)", "Count=$($Groups[$Index].Count)",
            "Launcher=$($Groups[$Index].Launcher)")
    }
    [System.IO.File]::WriteAllLines($ReportPath, [string[]]$Lines, [System.Text.Encoding]::Unicode)
}

function Format-Programs([object] $Survey) {
    if (-not $Survey.Listed) { return 'the programs started from the installation could not be listed' }
    $Groups = @(Get-ProgramGroups -Programs $Survey.Programs | ForEach-Object {
            $Launcher = if ($_.Launcher -eq '') { 'an unknown program' } else { $_.Launcher }
            "$($_.Name) x$($_.Count) started by $Launcher"
        })
    if ($Groups.Count -eq 0) { return 'no program started from the installation is running' }
    return 'programs started from the installation: ' + ($Groups -join ', ')
}

function Write-Refusal([string] $Reason) {
    if ([string]::IsNullOrWhiteSpace($FailureLogPath) -and [string]::IsNullOrWhiteSpace($ReportPath)) { return }
    try {
        $Reason = $Reason -replace '\s+', ' '
        $Cause = $script:RefusalCause
        if ($null -eq $Cause) {
            $Survey = if ($script:PathsAreKnown) { Get-InstallationPrograms } else { [pscustomobject]@{ Listed = $false; Programs = @() } }
            $Cause = [pscustomobject]@{ HeldPath = ''; Survey = $Survey }
        }
        # A first installation that fails has nothing to keep.
        $PreviousVersionKept = $script:PathsAreKnown -and
            ((Test-Path -LiteralPath $OwnershipMarker) -or @(Get-Entries -Directory $RollbackDir).Count -ne 0)
        if (-not [string]::IsNullOrWhiteSpace($FailureLogPath)) {
            $Line = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ') + ' installation refused: ' + $Reason
            if ($Cause.HeldPath -ne '') { $Line += "; held: $($Cause.HeldPath)" }
            $Line += '; ' + (Format-Programs -Survey $Cause.Survey)
            if ($PreviousVersionKept) { $Line += '; the previous version is kept' }
            New-Item -ItemType Directory -Force -Path (Split-Path -Parent $FailureLogPath) | Out-Null
            Add-Content -LiteralPath $FailureLogPath -Value $Line -Encoding UTF8
        }
        Write-Report -Survey $Cause.Survey -HeldPath $Cause.HeldPath -Reason $Reason -PreviousVersionKept $PreviousVersionKept
    }
    catch { Write-Warning "Could not write why the installation was refused: $($_.Exception.Message)" }
}

# A command that is about to end is worth waiting for; a server of an AI client is not going to end.
function Assert-NoProgramOpen {
    $Deadline = Get-ReleaseDeadline
    while ($true) {
        $Survey = Get-InstallationPrograms
        if ($Survey.Programs.Count -eq 0) { return }
        if ([DateTime]::UtcNow -ge $Deadline) { break }
        Start-Sleep -Milliseconds 250
    }
    Save-RefusalCause -HeldPath (Find-HeldFile -Path $InstallRoot) -Survey $Survey
    throw ("MORPHEUS is in use: programs started from $InstallRoot are still open after $ReleaseWaitSeconds s; " +
        'no file was changed; close them and retry')
}

function Invoke-WhenReleased([scriptblock] $FileOperation, [string] $HeldPath, [DateTime] $GiveUpAt) {
    while ($true) {
        try {
            & $FileOperation
            return
        }
        catch {
            if ([DateTime]::UtcNow -ge $GiveUpAt) {
                $Failure = $_.Exception
                $Holding = Find-HeldPath -Path $HeldPath -Failure $Failure
                Save-RefusalCause -HeldPath $Holding -Survey (Get-InstallationPrograms)
                throw ("MORPHEUS could not replace $HeldPath within $ReleaseWaitSeconds s; " +
                    "$(Get-Advice -Path $HeldPath -Holding $Holding): $($Failure.Message)")
            }
            if ($script:ClosesPrograms) { Stop-InstallationPrograms }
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
    $CauseBefore = $script:RefusalCause
    try { Remove-WhenReleased -Path $Path -Deadline (Get-ReleaseDeadline) }
    catch {
        Write-Warning $_.Exception.Message
        # It refuses nothing: it is not what a later refusal must name.
        $script:RefusalCause = $CauseBefore
    }
}

function Get-Entries([string] $Directory) {
    if (-not (Test-Path -LiteralPath $Directory -PathType Container)) { return }
    Get-ChildItem -LiteralPath $Directory -Force
}

function Get-LiveEntries {
    Get-Entries -Directory $InstallRoot | Where-Object { $ReservedNames -notcontains $_.Name }
}

# A client restarts its server as soon as it ends, and can no longer do so once the launcher is gone. The launcher
# therefore leaves first and comes back last, whichever version is moved: morpheus.exe in place means that the version in
# place is whole, which is also what a recovery without a readable journal relies on.
function Select-LauncherLast([object[]] $Entries) {
    @($Entries | Where-Object { $_.Name -ne 'morpheus.exe' }) + @($Entries | Where-Object { $_.Name -eq 'morpheus.exe' })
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
    Move-EntriesWhenReleased -Entries @(Select-LauncherLast @(Get-Entries -Directory $RollbackDir)) -Destination $InstallRoot
    Remove-Leftover -Path $RollbackDir
    Remove-Leftover -Path $StagingDir
    Remove-Journal
}

# A failure here keeps the journal and the rollback: the next run takes the restoration up where it stopped.
function Restore-InstalledVersion([string] $Phase) {
    if ($Phase -eq 'activating-payload') {
        $Deadline = Get-ReleaseDeadline
        $LauncherFirst = @($script:PayloadNames -eq 'morpheus.exe') + @($script:PayloadNames -ne 'morpheus.exe')
        foreach ($Name in $LauncherFirst) {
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
        $script:RefusalCause = $null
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

$InstallRoot = [System.IO.Path]::GetFullPath($InstallRoot)
$OwnershipMarker = Join-Path $InstallRoot '.morpheus-install.json'
$StagingDir = Join-Path $InstallRoot '.install-staging'
$RollbackDir = Join-Path $InstallRoot '.install-rollback'
$JournalPath = Join-Path $InstallRoot '.install-journal.json'
$JournalDraftPath = Join-Path $InstallRoot '.install-journal.json.new'
$ReservedNames = @('.morpheus-install.json', '.install-staging', '.install-rollback', '.install-journal.json',
    '.install-journal.json.new')
$script:PathsAreKnown = $true

if ($SurveyPrograms) {
    Write-Report -Survey (Get-InstallationPrograms) -HeldPath '' -Reason '' -PreviousVersionKept (Test-Path -LiteralPath $OwnershipMarker)
    return
}
if (-not (Test-Path -LiteralPath $PayloadZip -PathType Leaf)) {
    throw "MORPHEUS installation payload not found: $PayloadZip"
}

$script:PayloadNames = @()
New-Item -ItemType Directory -Force -Path $InstallRoot | Out-Null
Assert-NoReparsePoint
if (-not $CloseHeldPrograms) { Assert-NoProgramOpen }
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
    $Launcher, $Others = @(Get-LiveEntries).Where({ $_.Name -eq 'morpheus.exe' }, 'Split')
    Move-EntriesWhenReleased -Entries @($Launcher) -Destination $RollbackDir
    # Windows moves the file of a running program: the programs still open are the last ones the launcher started.
    if ($script:ClosesPrograms) { Stop-InstallationPrograms }
    Move-EntriesWhenReleased -Entries @($Others) -Destination $RollbackDir
    Write-Journal -Phase 'activating-payload'
    $Phase = 'activating-payload'
    # Anything present in the previous version but absent from the new payload simply never comes back here --
    # this is the obsolete-file cleanup an upgrade requires, without a separate deletion pass.
    Move-EntriesWhenReleased -Entries @(Select-LauncherLast @(Get-Entries -Directory $StagingDir)) -Destination $InstallRoot
    Write-Journal -Phase 'committed'
    # A server started from here on belongs to the new version.
    $script:ClosesPrograms = $false
}
catch {
    $Cause = $_.Exception.Message
    Write-Warning "MORPHEUS installation activation failed; rolling back: $Cause"
    try { Restore-InstalledVersion -Phase $Phase }
    catch {
        throw ("$Cause -- the installed version is in $RollbackDir and is not fully restored; " +
            "running the installer again restores it: $($_.Exception.Message)")
    }
    throw $Cause
}
Complete-CommittedTransaction -CommittedVersion $Version

Write-Host "MORPHEUS installation activated: $InstallRoot"
