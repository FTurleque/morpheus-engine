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

    # The effective data and configuration directories of this installation: neither may be the program directory or lie
    # under it.
    [Parameter(ParameterSetName = 'Install')]
    [string] $DataRoot = '',

    [Parameter(ParameterSetName = 'Install')]
    [string] $ConfigRoot = '',

    # The registry of the MCP clients, which names the roots MORPHEUS gave them.
    [Parameter(ParameterSetName = 'Install')]
    [string] $ClientRegistryPath = '',

    # Refuses when a MORPHEUS state lies under -InstallRoot and touches nothing: the build asks it of a payload.
    [Parameter(Mandatory = $true, ParameterSetName = 'StateCheck')]
    [switch] $CheckPersistentState,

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
$script:NamedStates = @()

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

# .NET moves refuse an existing target; Move-Item would move a directory inside it. A program that writes again where an
# entry was set aside creates such a target: neither is deleted, and only the user can tell which one to keep.
function Move-EntriesWhenReleased([object[]] $Entries, [string] $Destination) {
    $Deadline = Get-ReleaseDeadline
    foreach ($Entry in $Entries) {
        $Source = $Entry.FullName
        $Target = Join-Path $Destination $Entry.Name
        try {
            Invoke-WhenReleased -HeldPath $Source -GiveUpAt $Deadline -FileOperation {
                if ([System.IO.Directory]::Exists($Source)) { [System.IO.Directory]::Move($Source, $Target) }
                else { [System.IO.File]::Move($Source, $Target) }
            }
        }
        catch {
            if (-not (Test-Path -LiteralPath $Source) -or -not (Test-Path -LiteralPath $Target)) { throw }
            throw ("$Target already exists, so $Source cannot be moved there; stop every MORPHEUS server, move $Target out of " +
                "$InstallRoot, then run the installer again; do not uninstall before: the uninstaller of an older version deletes both")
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

# Both sides in the long form, without a final separator: Windows ignores the case and accepts short names. -Giver says
# where the path comes from: a value that is no path refuses, and the user has to find it.
function Get-PathInProgramDirectory([string] $Path, [string] $Giver) {
    $Program = Get-ComparablePath -Path $InstallRoot
    try { $Candidate = Get-ComparablePath -Path $Path }
    catch {
        throw ("$Giver cannot be compared with the program directory ${InstallRoot}: $($_.Exception.Message); correct it, then run " +
            'the installer again')
    }
    if (-not "$Candidate\".StartsWith("$Program\", [StringComparison]::OrdinalIgnoreCase)) { return $null }
    return $Candidate.Substring($Program.Length).TrimStart('\')
}

function Get-ComparablePath([string] $Path) {
    $Plain = $Path -replace '^\\\\[?.]\\UNC\\', '\\' -replace '^\\\\[?.]\\(?=[A-Za-z]:)', ''
    return (Resolve-Link -Path (Expand-ExistingPart -Path ([System.IO.Path]::GetFullPath($Plain)))).TrimEnd('\')
}

# A link elsewhere can lead into the program directory. A link whose target Windows does not give as a drive path is left
# as it is, like a mapped or substituted drive: the search under the program directory remains. The root of a drive or of a
# share is not a link and has no parent, which GetDirectoryName says and Split-Path refuses.
function Resolve-Link([string] $Path) {
    for ($Step = 0; $Step -lt 32; $Step++) {
        $Target = ''
        $Rest = ''
        $Current = $Path
        while (-not [string]::IsNullOrEmpty([System.IO.Path]::GetDirectoryName($Current))) {
            $Item = Get-Item -LiteralPath $Current -Force -ErrorAction SilentlyContinue
            if ($null -ne $Item -and ($Item.Attributes -band [System.IO.FileAttributes]::ReparsePoint)) {
                $Target = [string]@($Item.Target)[0]
                break
            }
            $Rest = '\' + [System.IO.Path]::GetFileName($Current) + $Rest
            $Current = [System.IO.Path]::GetDirectoryName($Current)
        }
        if ($Target -notmatch '^[A-Za-z]:\\') { return $Path }
        $Path = $Target.TrimEnd('\') + $Rest
    }
    return $Path
}

function Assert-RootsOutsideProgramDirectory {
    foreach ($Root in @(@('data', $DataRoot), @('configuration', $ConfigRoot))) {
        if ([string]::IsNullOrWhiteSpace($Root[1])) { continue }
        if ($null -eq (Get-PathInProgramDirectory -Path $Root[1] -Giver "the $($Root[0]) directory $($Root[1])")) { continue }
        throw ("the $($Root[0]) directory $($Root[1]) is the program directory $InstallRoot or lies under it, which an upgrade " +
            'replaces; no file was changed; choose a directory outside the program directory; if it already holds data, move the ' +
            'data first and do not uninstall the version in place, its uninstaller would delete it')
    }
}

# What the registry or a MORPHEUS_* variable names is a state whatever it holds, at its place or where an interrupted
# transaction set it aside. The program directory itself is not one: a file MORPHEUS does not know cannot be told there from
# an obsolete file of the program.
function Read-NamedStates {
    $Named = @(foreach ($Variable in @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR', 'MORPHEUS_DB')) {
            $Value = [Environment]::GetEnvironmentVariable($Variable)
            [pscustomobject]@{ Path = $Value; Giver = "the variable $Variable $Value" }
        }) + @(Read-RegisteredRoots)
    foreach ($State in $Named) {
        if ([string]::IsNullOrWhiteSpace($State.Path)) { continue }
        $Relative = Get-PathInProgramDirectory -Path $State.Path -Giver $State.Giver
        if (-not [string]::IsNullOrEmpty($Relative)) { (Join-Path $InstallRoot $Relative); (Join-Path $RollbackDir $Relative) }
    }
}

function Read-RegisteredRoots {
    if ([string]::IsNullOrWhiteSpace($ClientRegistryPath) -or -not (Test-Path -LiteralPath $ClientRegistryPath -PathType Leaf)) { return }
    try {
        $Registry = [System.IO.File]::ReadAllText($ClientRegistryPath) | ConvertFrom-Json
        if ($null -eq $Registry) { return }
        $Owners = @($Registry)
        $Clients = $Registry.PSObject.Properties['clients']
        if ($null -ne $Clients) { $Owners += @($Clients.Value | Where-Object { $null -ne $_ }) }
        foreach ($Owner in $Owners) {
            foreach ($Name in @('dataRoot', 'configRoot')) {
                $Property = $Owner.PSObject.Properties[$Name]
                if ($null -eq $Property) { continue }
                [pscustomobject]@{
                    Path = [string]$Property.Value
                    Giver = "$Name $($Property.Value) in the registry of the MCP clients $ClientRegistryPath"
                }
            }
        }
    }
    catch {
        throw ("the registry of the MCP clients $ClientRegistryPath cannot be read: $($_.Exception.Message); repair it or move it " +
            'away, then run the installer again; once it is away, MORPHEUS no longer knows which clients it configured')
    }
}

# MORPHEUS_DB gives the database any name: a database is known by its first bytes. The other files are known by the names
# SQLite and MORPHEUS give them. The journal of a database alone can undo a transaction half written, and it stays behind
# when the database is moved alone.
function Test-PersistentStateFile([System.IO.FileInfo] $File) {
    if ($File.Name -match '-(journal|wal|shm)$') { return $true }
    if ($File.Name -like 'morpheus-remote-access*.jsonl' -or @('remote-auth.txt', 'mcp-client-integrations.json') -contains $File.Name) { return $true }
    $StatePath = $File.FullName
    try { $Head = Read-Head -Path $StatePath }
    catch {
        if (-not (Test-SharingViolation -Failure $_.Exception)) { throw }
        $Head = Invoke-WhenReleased -HeldPath $StatePath -GiveUpAt (Get-ReleaseDeadline) -FileOperation { Read-Head -Path $StatePath }
    }
    return $Head -ceq "SQLite format 3$([char]0)"
}

function Read-Head([string] $Path) {
    $Stream = [System.IO.File]::Open($Path, 'Open', 'Read', 'ReadWrite, Delete')
    try {
        $Head = New-Object byte[] 16
        return [System.Text.Encoding]::ASCII.GetString($Head, 0, $Stream.Read($Head, 0, 16))
    }
    finally { $Stream.Dispose() }
}

# Replacing the program deletes what lies under its directory. A state found there is neither moved nor deleted: the user
# moves it. A link is not followed, and what cannot be read is not known to hold no state: both refuse. -RestoredTo names
# the place an entry goes back to before the user reads the refusal.
function Assert-NoPersistentState([string] $Path, [string] $RestoredTo = $Path) {
    if (-not (Test-Path -LiteralPath $Path)) { return }
    $Pending = New-Object 'System.Collections.Generic.Queue[System.IO.FileSystemInfo]'
    $Pending.Enqueue((Get-Item -LiteralPath $Path -Force))
    while ($Pending.Count -ne 0) {
        $Entry = $Pending.Dequeue()
        $Place = $RestoredTo + $Entry.FullName.Substring($Path.Length)
        if ($Entry.Attributes -band [System.IO.FileAttributes]::ReparsePoint) {
            throw "a link lies under the MORPHEUS program directory and is not followed: $Place; remove it, then run the installer again"
        }
        $IsState = $script:NamedStates -contains $Entry.FullName -or ($Entry -is [System.IO.DirectoryInfo] -and $Entry.Name -eq 'provider-plugins')
        try {
            if ($Entry -isnot [System.IO.DirectoryInfo]) { $IsState = $IsState -or (Test-PersistentStateFile -File $Entry) }
            elseif (-not $IsState) { $Entry.GetFileSystemInfos() | Sort-Object -Property Name | ForEach-Object { $Pending.Enqueue($_) } }
        }
        catch {
            throw "$Place cannot be read, so it may hold a MORPHEUS state: $($_.Exception.Message)"
        }
        if ($IsState) {
            throw ("a MORPHEUS state lies under the program directory, which an upgrade replaces: $Place; " +
                "stop every MORPHEUS server, move it out of $InstallRoot, a database together with the files beside it that start " +
                'with its name, then run the installer again; do not uninstall before: the uninstaller of an older version deletes it')
        }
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

# A failure here keeps the journal and the rollback: the next run takes the restoration up where it stopped. A program can
# have written a state where the payload goes: every payload name is searched before the first one is deleted.
function Restore-InstalledVersion([string] $Phase) {
    if ($Phase -eq 'activating-payload') {
        foreach ($Name in $script:PayloadNames) { Assert-NoPersistentState -Path (Join-Path $InstallRoot $Name) }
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
    $Obsolete = @(foreach ($Saved in @(Get-Entries -Directory $RollbackDir)) {
            $InPlace = Join-Path $InstallRoot $Saved.Name
            if (-not (Test-Path -LiteralPath $InPlace)) { continue }
            if ($NothingLeftToActivate -or (Test-Path -LiteralPath (Join-Path $StagingDir $Saved.Name))) { $Saved.FullName } else { $InPlace }
        })
    foreach ($Path in $Obsolete) { Assert-NoPersistentState -Path $Path }
    $Deadline = Get-ReleaseDeadline
    foreach ($Path in $Obsolete) { Remove-WhenReleased -Path $Path -Deadline $Deadline }
    Restore-FromRollback
}

# If a previous run stopped after it started to touch the installation, its journal is still there: a committed
# transaction is completed, any other is rolled back, then the fresh request proceeds. Nothing is deleted before it is
# searched for a state; restoring the installed version puts its state back in place, where the next search finds it.
function Resume-InterruptedTransaction {
    Assert-NoPersistentState -Path $StagingDir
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
        'committed' {
            Assert-NoPersistentState -Path $RollbackDir
            Complete-CommittedTransaction -CommittedVersion $JournalVersion
        }
        { @('setting-aside', 'activating-payload', 'restoring') -contains $_ } {
            Restore-InstalledVersion -Phase $Phase
        }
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
if ($CheckPersistentState) {
    Assert-NoPersistentState -Path $InstallRoot
    return
}
if (-not (Test-Path -LiteralPath $PayloadZip -PathType Leaf)) {
    throw "MORPHEUS installation payload not found: $PayloadZip"
}
Assert-RootsOutsideProgramDirectory
$script:NamedStates = @(Read-NamedStates)

$script:PayloadNames = @()
New-Item -ItemType Directory -Force -Path $InstallRoot | Out-Null
Assert-NoReparsePoint
if (-not $CloseHeldPrograms) { Assert-NoProgramOpen }
Resume-InterruptedTransaction
Assert-OwnedOrEmptyInstallRoot
Assert-NoPersistentState -Path $InstallRoot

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
    # A program could still write a state between the search and the move; nothing reaches it any more once it is here.
    Assert-NoPersistentState -Path $RollbackDir -RestoredTo $InstallRoot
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
            "the next run of the installer takes the restoration up: $($_.Exception.Message)")
    }
    throw $Cause
}
Complete-CommittedTransaction -CommittedVersion $Version

Write-Host "MORPHEUS installation activated: $InstallRoot"
