# Judges the presence floors left further below their count than the margin allows: a forgotten floor lets that many
# tests disappear without a refusal.
#
# Dot-source this file, then call:
#   Test-PresenceFloor -Margin <n> -Floors @(@{ Key = <key>; Count = <n>; Floor = <n> }, ...) [-Refuse]
#
# The margin is presenceFloorMarginMaximum, read by the caller with Get-QualityRatchet. Every floor is judged before the
# function concludes, so one run names every value to write. A count below its floor is a regression the caller refuses
# before it calls this.
#
# One line per forgotten floor, as a ::warning:: annotation under GitHub Actions. The same lines without the annotation
# are returned for the summary of the validator. With -Refuse, a forgotten floor throws after every line is said.
#
# The shell twin is lib/presence-floor.sh, which only warns: no shell validator is asked to refuse.

function Test-PresenceFloor {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][int]$Margin,
        [Parameter(Mandatory)][hashtable[]]$Floors,
        [switch]$Refuse
    )

    $prefix = ''
    if ($env:GITHUB_ACTIONS -ceq 'true') { $prefix = '::warning::' }
    $lines = @(foreach ($floor in $Floors) {
        $gap = [int]$floor.Count - [int]$floor.Floor
        if ($gap -gt $Margin) {
            "Forgotten presence floor $($floor.Key): count $($floor.Count), floor $($floor.Floor), gap $gap exceeds " +
            "presenceFloorMarginMaximum $Margin; write $($floor.Key)=$([int]$floor.Count - $Margin)"
        }
    })
    foreach ($line in $lines) { Write-Host "$prefix$line" }
    if ($Refuse -and $lines.Count -ne 0) {
        throw "Forgotten presence floor refused: $($lines -join ' | ')"
    }
    return $lines
}
