# PreToolUse hook: Bash | PowerShell
# Intercepts common mistakes before they run.
#
# ---------------------------------------------------------------------------
# ASCII ONLY. Do not reintroduce accented characters or em dashes in this file.
# ---------------------------------------------------------------------------
# .claude/settings.json runs this hook with Windows PowerShell 5.1, which decodes
# a BOM-less file as the ANSI code page instead of UTF-8. A UTF-8 em dash then
# decodes as a byte cp1252 maps to a curly quote, PowerShell treats curly quotes
# as string delimiters, and the whole script stops parsing. `rules/tooling.md`
# documents the constraint; post-edit.ps1 warns when a .ps1 gains a non-ASCII byte.
#
# Input (Claude Code contract): the tool arguments are wrapped in `tool_input`.
# A field read at the root is always null, and this hook then allows everything
# without a word. ClaudeHooksContractTest runs both hooks on the real shape.
#
# Exit codes (Claude Code contract):
#   0 -> allow. Advisories go out as JSON `additionalContext`: plain stdout of a
#        PreToolUse hook does not reach the model.
#   2 -> block. stderr is fed back to Claude so it can choose another command.
#   anything else -> non-blocking error. A `exit 1` here would NOT have blocked.
#
# Design principle: FAIL-OPEN on internal hook errors, FAIL-CLOSED only on a
# deliberately detected violation. A bug in this script must never block 100%
# of tool calls - that would be a worse outcome than the mistake it tries to
# prevent. Any unexpected exception falls through to the catch and allows the
# command through unmodified.

function Deny([string]$message) {
    [Console]::Error.WriteLine($message)
    exit 2
}

# Splits a command line into its simple commands. A separator inside a quoted text or
# a heredoc body separates nothing: it is masked first, so a commit message that
# quotes a dangerous command stays a commit message. What stands before the program
# name (assignment, `env`, `timeout`, `then`, `rtk`) is dropped, and the text handed
# to `bash -c` or `-Command` is read as commands in turn.
function Get-SimpleCommands([string]$text, [int]$depth) {
    $mask = [string][char]1
    $flat = $text -replace '[\\`]\r?\n', ' '
    $flat = [regex]::Replace($flat, '(?ms)<<-?\s*(["'']?)(\w+)\1([^\n]*)\n.*?^\s*\2\s*$', '$3')
    $quoted = New-Object System.Collections.ArrayList
    $flat = [regex]::Replace($flat, '"(?:[^"\\]|\\.)*"|''[^'']*''', {
        param($match)
        [void]$quoted.Add($match.Value)
        $mask + ($quoted.Count - 1) + $mask
    })
    $prefix = '^(?:[({!]+\s*|(?:if|then|else|elif|while|until|do|rtk|proxy|sudo|env|command|exec|nohup|time|xargs)\s+|' +
        'timeout\s+(?:-\S+\s+)*\S+\s+|[A-Za-z_]\w*=\S*\s+)+'
    foreach ($part in ($flat -split '\$\(|[\r\n;|&`]+')) {
        $simple = $part.Trim() -replace $prefix, ''
        $simple = [regex]::Replace($simple, $mask + '(\d+)' + $mask, { param($match) $quoted[[int]$match.Groups[1].Value] })
        if (-not $simple) { continue }
        $simple
        if ($depth -lt 3 -and $simple -match '(?s)^\S*?(?:bash|sh|powershell|pwsh|cmd)(?:\.exe)?\s.*?(?:-l?c|-Command|/c)\s+(.+)$') {
            Get-SimpleCommands ($Matches[1].Trim().Trim('"', "'")) ($depth + 1)
        }
    }
}

try {
    $json = $Input | Out-String | ConvertFrom-Json -ErrorAction SilentlyContinue
    if (-not $json) { exit 0 }

    $command = $json.tool_input.command
    if (-not $command) { exit 0 }

    $notes = New-Object System.Collections.ArrayList
    function Note([string]$text) { [void]$notes.Add($text) }

    # Each rule reads one simple command at a time, and only where the program name
    # stands first: a commit message or a grep that quotes a dangerous command is
    # not that command, and a path that merely contains "main" is not the branch.
    # not a boundary: this hook catches mistakes, it does not contain an adversary.
    $segments = @(Get-SimpleCommands $command 0)

    foreach ($segment in $segments) {
        $isGit = $segment -match '^"?([^\s"]*[/\\])?git(\.exe)?"?\s'
        $git = $segment -replace '^"?([^\s"]*[/\\])?git(\.exe)?"?(\s+(-c|--git-dir|--work-tree|--namespace)\s+("[^"]*"|\S+)|\s+--?[\w-]+(=\S+)?)*\s+', 'git '
        $namesProtectedBranch = $segment -match '(?<![\w.-])(main|master)(?![\w./-])'

        if ($isGit -and $git -match '^git push\b' -and $namesProtectedBranch) {
            if ($git -match '\s--force' -or $git -cmatch '\s-[a-zA-Z]*f' -or $git -match '\s"?\+\S*(main|master)(?![\w./-])') {
                Deny "[DANGER] Force push sur une branche protegee - bloque (voir rules/governance.md)"
            }
            if ($git -match '\s--delete\b' -or $git -cmatch '\s-d\s' -or $git -match '\s:(refs/heads/)?(main|master)(?![\w./-])') {
                Deny "[DANGER] Suppression distante d'une branche protegee - bloque"
            }
        }

        if ($isGit -and $namesProtectedBranch -and
                ($git -cmatch '^git branch\s.*-D\b' -or $git -match '^git branch\s.*--delete\s+--force')) {
            Deny "[DANGER] Suppression forcee d'une branche protegee - bloque"
        }

        # Recursive removal: the target itself decides. A build folder or a worktree
        # below .claude/worktrees is ordinary work; the repository or a module is not.
        $isWindowsRemoval = $segment -match '^(Remove-Item|ri|rd|rmdir|del|erase)\s(.*\s)?(-r(ec\w*)?|/s)(\s|$)'
        $isRecursiveRemoval = $isWindowsRemoval -or
            $segment -match '^(\S*[/\\])?rm(\.exe)?\s(.*\s)?-(-recursive|[a-z]*r)'
        if ($isRecursiveRemoval) {
            foreach ($token in ($segment -split '\s+' | Select-Object -Skip 1)) {
                $target = $token -replace '["'']', ''
                if (-not $target -or $target.StartsWith('-')) { continue }
                if ($isWindowsRemoval -and $target -match '^/[sq]$') { continue }
                if ($target -match '^(~|\$HOME|\$\{HOME\}|\$env:USERPROFILE|[a-z]:|/[a-z]|\.{1,2})?[/\\]*\*?$' -or
                        $target -match '(^|[/\\])\.git[/\\]*$') {
                    Deny "[DANGER] Suppression recursive non bornee - bloque"
                }
                $isWorktree = $target -match '(^|[/\\])\.claude[/\\]worktrees[/\\][^/\\]+[/\\]*$'
                if (-not $isWorktree -and $target -match '(^|[/\\])morpheus(-[\w-]+)?[/\\]*\*?$') {
                    Deny "[DANGER] Suppression recursive d'un repertoire morpheus - bloque. Utiliser './mvnw clean'"
                }
            }
        }

        # Maven must go through the wrapper. RTK rewrites `./mvnw ...` into `rtk mvn ...`,
        # which resolves the wrapper distribution and not the `mvn` on PATH, so a command
        # that carries the rtk prefix is not reported.
        if ($segment -match '^mvnd?(\.cmd)?\s' -and $command -notmatch '(?i)rtk\s+mvnd?\b') {
            Note "[WARNING] Utiliser './mvnw' (Maven Wrapper) plutot que 'mvn'"
        }

        if ($isGit -and $git -match '^git reset\s.*--hard') {
            Note "[WARNING] 'git reset --hard' efface les modifications locales non commitees : verifier 'git status' avant de continuer"
        }
        if ($isGit -and $git -match '^git clean\s.*-[a-zA-Z]*f') {
            Note "[WARNING] 'git clean' supprime des fichiers non suivis de facon irreversible"
        }

        # A `git commit --amend` with no explicit path once swept an untracked scratch
        # directory into a published PR. Naming the paths is the fix that stuck.
        if ($isGit -and $git -match '^git add\s+(-A|--all|\.)(\s|$)') {
            Note "[WARNING] 'git add' sans chemin explicite embarque tout le repertoire de travail : nommer les fichiers"
        }
        if ($isGit -and $git -match '^git commit\s' -and $git -match '(\s-a\b|\s-am\b|--all\b|--amend\b)' -and $git -notmatch '\s--\s+\S') {
            Note "[WARNING] 'git commit' global ou --amend sans chemin explicite : ce qui est deja indexe partira avec le commit"
        }

        # Each validate-m<N> script defaults to the version that was current when its
        # milestone shipped, so a bare invocation validates against a stale version.
        $runsValidator = $segment -match '(?i)^(&\s*)?((powershell|pwsh)(\.exe)?\s.*-File\s+|bash\s+|sh\s+)?"?\S*scripts[/\\]validate([-.][a-z0-9]+)?\.(ps1|sh|cmd)'
        if ($runsValidator -and $segment -notmatch '\d+\.\d+\.\d+' -and $segment -notmatch '(?i)validate-m19|validate\.cmd"?\s+m19') {
            Note "[WARNING] Validateur lance sans argument de version : la valeur par defaut est datee du milestone, passer la version lue dans ProductMetadata"
        }
    }

    if ($notes.Count -gt 0) {
        $payload = @{
            hookSpecificOutput = @{
                hookEventName     = 'PreToolUse'
                additionalContext = ($notes -join [Environment]::NewLine)
            }
        }
        Write-Output ($payload | ConvertTo-Json -Compress -Depth 5)
    }
    exit 0
}
catch {
    # Any unexpected failure in this hook must never block the underlying
    # command. Log to stderr for diagnosis, then fail open.
    [Console]::Error.WriteLine("[HOOK ERROR] pre-bash.ps1 a leve une exception, execution autorisee par defaut: $($_.Exception.Message)")
    exit 0
}
