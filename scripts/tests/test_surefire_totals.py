"""Behavioural tests of the two counters of Surefire executions, on one list of cases.

The validators that conclude from a build read the number of executions it recorded through
scripts/lib/surefire-totals.sh on Linux and through scripts/lib/Get-SurefireTotals.ps1 on Windows. A report that one
counter reads and the other ignores, a copy of the repository under .claude/worktrees that adds to a total, or a
`method()[N]` that is declared in one and generated in the other would give the same commit two verdicts. Every case
below is run against both counters: a case added for one is added for the other.
"""

from __future__ import annotations

import subprocess
import tempfile
import unittest
from pathlib import Path

from validator_harness import SCRIPTS, clean_environment, require_bash, require_powershell, squeeze

SCRIPTS_UNDER_TEST = ("lib/surefire-totals.sh", "lib/Get-SurefireTotals.ps1")

POM = ('<?xml version="1.0" encoding="UTF-8"?>\n'
       '<project xmlns="http://maven.apache.org/POM/4.0.0">\n'
       '  <modelVersion>4.0.0</modelVersion>\n'
       '  <packaging>pom</packaging>\n'
       '  <modules>\n{modules}  </modules>\n'
       '</project>\n')
POM_WITHOUT_MODULES = POM.replace("  <modules>\n{modules}  </modules>\n", "")


def suite_report(tests: int, names: tuple[str, ...] = (), failures: int = 0, errors: int = 0, skipped: int = 0) -> str:
    cases = "".join(f'  <testcase name="{name}" classname="fabricated.Test" time="0.001"/>\n' for name in names)
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            f'<testsuite name="fabricated.Test" time="0.001" tests="{tests}" errors="{errors}" skipped="{skipped}" '
            f'failures="{failures}">\n{cases}</testsuite>\n')


def write(root: Path, relative: str, text: str) -> None:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="") as handle:
        handle.write(text)


def report(module: str, name: str = "TEST-fabricated.Test.xml", prefix: str = "") -> str:
    return f"{prefix}{module}/target/surefire-reports/{name}"


def reactor(*modules: str) -> str:
    return POM.format(modules="".join(f"    <module>{module}</module>\n" for module in modules))


# (case, files of the checkout, the module asked for or "", counts read "written generated failures errors skipped
# suites" or None, what a refusal must say)
CASES = (
    ("declared executions are written", {"pom.xml": reactor("a", "b"), report("a"): suite_report(5)},
     "", "5 0 0 0 0 1", None),
    ("an invocation named method()[N] is generated, the others are written",
     {"pom.xml": reactor("a"), report("a"): suite_report(5, ("m()[1]", "m()[2]", "x", "y", "z"))},
     "", "3 2 0 0 0 1", None),
    ("a bracket that does not end the name is not an invocation",
     {"pom.xml": reactor("a"), report("a"): suite_report(2, ("m[1]x", "m()[a]"))},
     "", "2 0 0 0 0 1", None),
    ("failures, errors and skips are counted",
     {"pom.xml": reactor("a"), report("a"): suite_report(9, failures=1, errors=2, skipped=3)},
     "", "9 0 1 2 3 1", None),
    ("the reports of several suites and of several modules add up",
     {"pom.xml": reactor("a", "b"), report("a"): suite_report(4), report("a", "TEST-other.Test.xml"): suite_report(6),
      report("b"): suite_report(10, ("m()[1]",))},
     "", "19 1 0 0 0 3", None),
    ("a declared module without reports contributes nothing",
     {"pom.xml": reactor("a", "b"), report("a"): suite_report(7)}, "", "7 0 0 0 0 1", None),
    ("a copy of the repository under .claude/worktrees is not counted",
     {"pom.xml": reactor("a"), report("a"): suite_report(7),
      report("a", prefix=".claude/worktrees/copy/"): suite_report(100, failures=4),
      ".claude/worktrees/copy/pom.xml": reactor("a")},
     "", "7 0 0 0 0 1", None),
    ("a directory that is not a declared module is not counted",
     {"pom.xml": reactor("a"), report("a"): suite_report(7), report("elsewhere"): suite_report(100, failures=4)},
     "", "7 0 0 0 0 1", None),
    ("a report nested below a declared module is not counted",
     {"pom.xml": reactor("a"), report("a"): suite_report(7), report("a/nested"): suite_report(100, failures=4)},
     "", "7 0 0 0 0 1", None),
    ("a file of the reports directory that is not a suite report is not counted",
     {"pom.xml": reactor("a"), report("a"): suite_report(7), report("a", "other.xml"): suite_report(100)},
     "", "7 0 0 0 0 1", None),
    ("one module can be asked for alone",
     {"pom.xml": reactor("a", "b"), report("a"): suite_report(7), report("b"): suite_report(10, failures=1)},
     "b", "10 0 1 0 0 1", None),
    ("a module the POM does not declare is refused by name",
     {"pom.xml": reactor("a"), report("a"): suite_report(7)}, "c", None, "c is not a module the root POM declares"),
    ("a checkout without a root POM is refused", {report("a"): suite_report(7)}, "", None, "root POM"),
    ("a root POM that declares no module is refused",
     {"pom.xml": POM_WITHOUT_MODULES, report("a"): suite_report(7)}, "", None, "declares no reactor module"),
)


class SharedCounterCases:
    """The cases of CASES, against one implementation. ``count`` returns (exit code, line printed, messages)."""

    def setUp(self) -> None:
        directory = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)

    def count(self, module: str) -> tuple[int, str, str]:
        raise NotImplementedError

    def test_every_shared_case(self) -> None:
        self.assertGreater(len(CASES), 10, "too few cases: the two counters would agree on nothing")
        for case, files, module, counts, refusal in CASES:
            with self.subTest(case=case):
                for entry in list(self.root.iterdir()):
                    if entry.is_dir():
                        self.remove(entry)
                    else:
                        entry.unlink()
                for relative, text in files.items():
                    write(self.root, relative, text)

                code, printed, messages = self.count(module)

                if refusal is None:
                    self.assertEqual(0, code, messages)
                    self.assertEqual(counts, printed.strip())
                else:
                    self.assertNotEqual(0, code, f"{case}: counted {printed!r}")
                    self.assertIn(squeeze(refusal), squeeze(messages))
                    self.assertEqual("", printed.strip(), "a refused count must print no total a caller could use")

    @staticmethod
    def remove(directory: Path) -> None:
        for entry in sorted(directory.rglob("*"), key=lambda path: len(path.parts), reverse=True):
            entry.rmdir() if entry.is_dir() else entry.unlink()
        directory.rmdir()


class ShellCounterTest(SharedCounterCases, unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.bash = require_bash()

    def count(self, module: str) -> tuple[int, str, str]:
        library = (SCRIPTS / "lib" / "surefire-totals.sh").as_posix()
        script = f'set -o pipefail; . "{library}"; surefire_totals "{self.root.as_posix()}" "{module}"'
        result = subprocess.run([self.bash, "-c", script], capture_output=True, text=True, check=False,
                                env=clean_environment())
        return result.returncode, result.stdout, result.stderr


class PowerShellCounterTest(SharedCounterCases, unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.powershell = require_powershell()

    def count(self, module: str) -> tuple[int, str, str]:
        library = SCRIPTS / "lib" / "Get-SurefireTotals.ps1"
        script = (f"$ErrorActionPreference = 'Stop'; . '{library}'; "
                  f"$t = Get-SurefireTotals -Root '{self.root}' -Module '{module}'; "
                  "[Console]::Out.Write(('{0} {1} {2} {3} {4} {5}' -f $t.Written, $t.Generated, $t.Failures, "
                  "$t.Errors, $t.Skipped, $t.Suites))")
        result = subprocess.run([self.powershell, "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy",
                                 "Bypass", "-Command", script], capture_output=True, text=True, encoding="utf-8",
                                errors="replace", check=False, env=clean_environment())
        return result.returncode, result.stdout, result.stderr


if __name__ == "__main__":
    unittest.main()
