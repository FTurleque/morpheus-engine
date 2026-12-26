#!/usr/bin/env python3
"""Decide which lane a run of ci.yml takes on Windows: the complete one, or the documentation-only one.

The documentation-only lane is granted to a pull request whose every changed file is admitted by
config/documentation-only-paths.txt, and to nothing else. Any other event, an unreadable list, a comparison Git refuses
or an empty one gives the complete lane, with the reason in the log.

The list is read at the base commit, so that a pull request is not judged by a list it widens. The changes are compared
without rename detection: a script moved into docs/ is a deleted script, and has to be seen at its old path. File names
come from the pull request and are untrusted: they are compared with the list, and printed escaped, never executed.
"""

from __future__ import annotations

import argparse
import os
import re
import subprocess

LIST = "config/documentation-only-paths.txt"
SHORT_LANE = "documentation-only"
FULL_LANE = "full"
COMMIT = re.compile(r"[0-9a-f]{40}")
PATTERN = re.compile(r"!?[A-Za-z0-9._-][A-Za-z0-9._*-]*(?:/[A-Za-z0-9._*-]+)*|!?\*[A-Za-z0-9._-]+")


class CompleteLane(Exception):
    """The reason the short lane is refused."""


def git(*arguments: str) -> str:
    try:
        completed = subprocess.run(["git", *arguments], capture_output=True, timeout=120, check=False)
    except (OSError, subprocess.SubprocessError) as failure:
        raise CompleteLane(f"git {arguments[0]} did not run: {type(failure).__name__}") from failure
    if completed.returncode != 0:
        raise CompleteLane(f"git {arguments[0]} failed: {ascii(completed.stderr.decode('utf-8', 'replace').strip())}")
    return completed.stdout.decode("utf-8", "surrogateescape")


def compiled(pattern: str) -> re.Pattern[str]:
    """`dir/**` is everything below dir; elsewhere `*` stays inside one path segment."""
    below = pattern.endswith("/**")
    literal = pattern[:-2] if below else pattern
    if not PATTERN.fullmatch(pattern) or "**" in literal:
        raise CompleteLane(f"{LIST}: {ascii(pattern)} is not a pattern this script understands")
    expression = "[^/]*".join(re.escape(part) for part in literal.lstrip("!").split("*"))
    return re.compile(expression + (".+" if below else ""), re.DOTALL)


def patterns(text: str) -> tuple[list[re.Pattern[str]], list[re.Pattern[str]]]:
    lines = [line.strip() for line in text.splitlines()]
    declared = [line for line in lines if line and not line.startswith("#")]
    admitted = [compiled(line) for line in declared if not line.startswith("!")]
    if not admitted:
        raise CompleteLane(f"{LIST} declares no path at the base commit")
    return admitted, [compiled(line) for line in declared if line.startswith("!")]


def require_documentation_only(event: str, base: str) -> int:
    """The number of changed files when the short lane is granted; otherwise raises the reason it is not."""
    if event != "pull_request":
        raise CompleteLane(f"the event is {ascii(event)}, not a pull request")
    if not COMMIT.fullmatch(base):
        raise CompleteLane(f"the base is not a commit identifier: {ascii(base)}")
    admitted, taken_back = patterns(git("show", f"{base}:{LIST}"))
    changed = [path for path in git("diff", "--name-only", "--no-renames", "-z", f"{base}...HEAD", "--").split("\0")
               if path]
    if not changed:
        raise CompleteLane("Git reports no changed file")
    for path in changed:
        if not any(pattern.fullmatch(path) for pattern in admitted):
            raise CompleteLane(f"{ascii(path)} is outside {LIST}")
        if any(pattern.fullmatch(path) for pattern in taken_back):
            raise CompleteLane(f"{ascii(path)} is taken back by {LIST}")
    return len(changed)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--event", required=True, help="github.event_name")
    parser.add_argument("--base", required=True, help="github.event.pull_request.base.sha, empty for another event")
    arguments = parser.parse_args()
    try:
        count = require_documentation_only(arguments.event, arguments.base)
        lane = SHORT_LANE
        print(f"Documentation-only lane: the {count} changed files are all admitted by {LIST}")
    except CompleteLane as reason:
        lane = FULL_LANE
        print(f"Complete lane: {reason}")
    output = os.environ.get("GITHUB_OUTPUT")
    if output:
        with open(output, "a", encoding="utf-8", newline="\n") as stream:
            stream.write(f"lane={lane}\n")


if __name__ == "__main__":
    main()
