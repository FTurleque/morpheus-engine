"""Behavioural tests of the photo of a program directory, scripts/lib/Get-ProgramTree.ps1.

The smoke run of the Windows installer compares two photos of the installation around a refused Setup. A photo read from
the listing of the parent differs between two readings of a tree nothing touched; a photo that misses a change would let
a refusal modify the program. The first case builds the tree as the installer does, by moving staged directories into
place, and takes the two photos at once.
"""

from __future__ import annotations

import subprocess
import tempfile
import unittest
from pathlib import Path

from validator_harness import SCRIPTS, clean_environment, require_powershell, squeeze

SCRIPTS_UNDER_TEST = ("lib/Get-ProgramTree.ps1",)

PRELUDE = r"""
param([string] $Library, [string] $Root)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. $Library
$Staging = Join-Path $Root 'staging'
$Program = Join-Path $Root 'program'
New-Item -ItemType Directory -Force -Path $Staging, $Program | Out-Null
foreach ($Name in @('app', 'runtime\bin', 'runtime\lib\security', 'integration')) {
    $Directory = Join-Path $Staging $Name
    New-Item -ItemType Directory -Force -Path $Directory | Out-Null
    foreach ($Index in 1..20) { [System.IO.File]::WriteAllText((Join-Path $Directory "file$Index.txt"), 'content') }
}
foreach ($Entry in Get-ChildItem -LiteralPath $Staging -Force) {
    [System.IO.Directory]::Move($Entry.FullName, (Join-Path $Program $Entry.Name))
}
$Before = @(Get-ProgramTree -Directory $Program)
"""

COMPARE = "\nAssert-SameProgramTree -Before $Before -Directory $Program -Message 'CHANGED.'\nWrite-Output 'SAME'\n"

# (case, what happens between the two photos, the entry the refusal must name)
CHANGES = (
    ("a file added", r"[System.IO.File]::WriteAllText((Join-Path $Program 'runtime\lib\added.txt'), 'x')",
     r"runtime\lib\added.txt|"),
    ("a file removed", r"Remove-Item -LiteralPath (Join-Path $Program 'app\file7.txt')", r"app\file7.txt|"),
    ("a file rewritten", r"[System.IO.File]::WriteAllText((Join-Path $Program 'app\file3.txt'), 'longer content')",
     r"app\file3.txt|"),
    ("an empty directory added", r"New-Item -ItemType Directory -Path (Join-Path $Program 'data') | Out-Null", r"data|"),
    ("every entry removed", r"Get-ChildItem -LiteralPath $Program | Remove-Item -Recurse -Force", r"app\file1.txt|"),
)


def compare(between: str) -> subprocess.CompletedProcess[str]:
    powershell = require_powershell()
    with tempfile.TemporaryDirectory() as directory:
        script = Path(directory) / "case.ps1"
        script.write_text(PRELUDE + between + COMPARE, encoding="ascii")
        return subprocess.run(
            [powershell, "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File",
             str(script), str(SCRIPTS / "lib" / "Get-ProgramTree.ps1"), directory],
            capture_output=True, text=True, env=clean_environment(), check=False)


class ProgramTree(unittest.TestCase):

    def test_two_photos_of_an_untouched_installation_are_the_same(self) -> None:
        completed = compare("")

        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
        self.assertIn("SAME", completed.stdout)

    def test_a_change_is_refused_and_named(self) -> None:
        for case, between, named in CHANGES:
            with self.subTest(case):
                completed = compare(between)

                self.assertNotEqual(0, completed.returncode, completed.stdout)
                self.assertNotIn("SAME", completed.stdout)
                self.assertIn("CHANGED.", squeeze(completed.stderr))
                self.assertIn(squeeze(named), squeeze(completed.stderr))


if __name__ == "__main__":
    unittest.main()
