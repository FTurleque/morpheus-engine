#!/usr/bin/env bash
# Warns about the presence floors left further below their count than the margin allows: a forgotten floor lets that
# many tests disappear without a refusal.
#
# Usage (sourced): warn_forgotten_presence_floors <margin> <key> <count> <floor> [<key> <count> <floor> ...]
#
# The margin is presenceFloorMarginMaximum, read by the caller with read_quality_ratchet. Every floor is judged before
# the function returns, so one run names every value to write. A count below its floor is a regression the caller
# refuses before it calls this.
#
# One line per forgotten floor, as a ::warning:: annotation under GitHub Actions. PRESENCE_FLOOR_WARNINGS holds the
# same lines without the annotation, for the summary of the validator: call the function directly, never in a subshell.
#
# The PowerShell twin is lib/Test-PresenceFloor.ps1, which also refuses when the release rehearsal asks.

warn_forgotten_presence_floors() {
  local margin=$((10#$1)) key count floor gap line prefix=''
  shift
  PRESENCE_FLOOR_WARNINGS=()
  if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
    prefix='::warning::'
  fi
  while (( $# >= 3 )); do
    key="$1" count=$((10#$2)) floor=$((10#$3))
    shift 3
    gap=$((count - floor))
    if (( gap > margin )); then
      line="Forgotten presence floor $key: count $count, floor $floor, gap $gap exceeds"
      line+=" presenceFloorMarginMaximum $margin; write $key=$((count - margin))"
      PRESENCE_FLOOR_WARNINGS+=("$line")
      printf '%s\n' "$prefix$line"
    fi
  done
}
