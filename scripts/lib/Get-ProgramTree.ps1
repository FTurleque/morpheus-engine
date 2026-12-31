# The photo of a program directory that a refused installation must leave as it was: every file and directory under it,
# with the time of its last write and the size of a file.
#
# Dot-source this file, then call:
#   $Before = @(Get-ProgramTree -Directory <dir>)
#   Assert-SameProgramTree -Before $Before -Directory <dir> -Message <what the difference means>
#
# Each entry is asked for its own time. The listing of its parent holds a copy that NTFS refreshes only when the entry is
# opened, and the recursion of a first listing opens every directory: two listings of an untouched tree, taken just after
# an installation, gave two different photos.

function Get-ProgramTree([string] $Directory) {
    if (-not (Test-Path -LiteralPath $Directory -PathType Container)) { return }
    $Root = (Get-Item -LiteralPath $Directory -Force).FullName
    foreach ($Entry in @(Get-ChildItem -LiteralPath $Root -Recurse -Force | Sort-Object -Property FullName)) {
        $Name = $Entry.FullName.Substring($Root.Length + 1)
        if ($Entry -is [System.IO.DirectoryInfo]) {
            $Item = New-Object System.IO.DirectoryInfo $Entry.FullName
            "$Name|$($Item.LastWriteTimeUtc.Ticks)|"
        }
        else {
            $Item = New-Object System.IO.FileInfo $Entry.FullName
            "$Name|$($Item.LastWriteTimeUtc.Ticks)|$($Item.Length)"
        }
    }
}

# Throws -Message followed by the entries that differ, each as name|ticks|size: the ones of the first photo that are gone
# or changed, then the ones of the directory as it is now. At most 20 of each are named.
function Assert-SameProgramTree([string[]] $Before, [string] $Directory, [string] $Message) {
    $After = @(Get-ProgramTree -Directory $Directory)
    if (($After -join "`n") -ceq ($Before -join "`n")) { return }
    $Sides = @(
        @{ Name = 'before'; Entries = @($Before | Where-Object { $After -cnotcontains $_ }) }
        @{ Name = 'after'; Entries = @($After | Where-Object { $Before -cnotcontains $_ }) }
    )
    $Described = foreach ($Side in $Sides) {
        $Text = "$($Side.Name) ($($Side.Entries.Count)): $(@($Side.Entries | Select-Object -First 20) -join ' ; ')"
        if ($Side.Entries.Count -gt 20) { $Text += ' ; ...' }
        $Text
    }
    throw "$Message $($Described -join ' / ')"
}
