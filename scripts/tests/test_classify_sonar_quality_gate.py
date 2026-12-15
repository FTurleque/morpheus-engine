"""Behavioural tests of scripts/classify-sonar-quality-gate.sh, with SonarQube Cloud replaced by a stub `curl`.

The script decides what a failed scanner run means. Only main is analysed, so a refusal to read the quality gate is an
error that names its status, whatever branch name the environment happens to carry; a gate that passed or failed is
reported as such.
"""

from __future__ import annotations

import os
import shutil
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

from validator_harness import require_bash, require_tool

SCRIPT = Path(__file__).resolve().parents[2] / "scripts" / "classify-sonar-quality-gate.sh"
SCRIPTS_UNDER_TEST = ("classify-sonar-quality-gate.sh",)

STUB_CURL = """#!/usr/bin/env bash
# Stands for SonarQube Cloud: the compute-engine task always succeeded; the quality gate answers what the test set.
output=""
url=""
while [ "$#" -gt 0 ]; do
  case "$1" in
    -o) output="$2"; shift 2 ;;
    -w|-H|--connect-timeout|--max-time) shift 2 ;;
    -*) shift ;;
    *) url="$1"; shift ;;
  esac
done
case "$url" in
  *api/ce/task*) printf '%s' '{"task":{"status":"SUCCESS","analysisId":"analysis-1"}}' ;;
  *qualitygates*) printf '%s' "$STUB_GATE_BODY" > "$output"; printf '%s' "$STUB_GATE_HTTP" ;;
  *) exit 7 ;;
esac
"""


class ClassifySonarQualityGateTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        # In CI a missing tool fails the run; a leg that cannot run the classifier must not report success.
        cls.bash = require_bash()
        require_tool("jq", shutil.which("jq"), "the classifier reads the answers of the service with it")

    def classify(self, http: str, body: str = "{}", branch: str | None = None) -> subprocess.CompletedProcess:
        with tempfile.TemporaryDirectory() as temp:
            workspace = Path(temp)
            (workspace / "target" / "sonar").mkdir(parents=True)
            (workspace / "target" / "sonar" / "report-task.txt").write_text(
                "serverUrl=https://sonarcloud.io\nceTaskUrl=https://sonarcloud.io/api/ce/task?id=1\n",
                encoding="utf-8", newline="\n")
            stubs = workspace / "stubs"
            stubs.mkdir()
            curl = stubs / "curl"
            curl.write_text(STUB_CURL, encoding="utf-8", newline="\n")
            curl.chmod(curl.stat().st_mode | stat.S_IXUSR)

            environment = dict(os.environ)
            environment.pop("SONAR_BRANCH_NAME", None)
            environment.pop("GITHUB_STEP_SUMMARY", None)
            environment.update({
                "PATH": str(stubs) + os.pathsep + environment["PATH"],
                "SONAR_TOKEN": "stub-token",
                "GITHUB_WORKSPACE": str(workspace),
                "STUB_GATE_HTTP": http,
                "STUB_GATE_BODY": body,
            })
            if branch is not None:
                environment["SONAR_BRANCH_NAME"] = branch
            return subprocess.run([self.bash, SCRIPT.as_posix()], env=environment, capture_output=True, text=True, check=False)

    def test_a_refusal_to_serve_the_gate_is_an_error(self):
        result = self.classify("403")

        self.assertEqual(1, result.returncode)
        self.assertIn("Unable to read the quality gate", result.stdout + result.stderr)
        self.assertIn("HTTP 403", result.stdout + result.stderr)

    def test_a_branch_name_in_the_environment_does_not_turn_a_refusal_into_an_unknown_verdict(self):
        result = self.classify("403", branch="feature")

        self.assertEqual(1, result.returncode)
        self.assertIn("HTTP 403", result.stdout + result.stderr)
        self.assertNotIn("unknown, not failed", result.stdout + result.stderr)

    def test_another_refusal_stays_an_error(self):
        result = self.classify("500")

        self.assertEqual(1, result.returncode)
        self.assertIn("HTTP 500", result.stdout + result.stderr)

    def test_a_gate_that_passed_is_reported_as_passed(self):
        result = self.classify("200", '{"projectStatus":{"status":"OK"}}')

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn("quality gate: OK", result.stdout)

    def test_a_gate_that_failed_is_a_failure(self):
        body = ('{"projectStatus":{"status":"ERROR","conditions":[{"status":"ERROR","metricKey":"new_coverage",'
                '"actualValue":"10","comparator":"LT","errorThreshold":"80"}]}}')
        result = self.classify("200", body)

        self.assertEqual(1, result.returncode)
        self.assertIn("genuinely failed", result.stdout + result.stderr)
        self.assertIn("new_coverage", result.stdout + result.stderr)


STUB_RECORDING_CURL = """#!/usr/bin/env bash
# Stands for any host: it records each address it is asked for, with the arguments, and then fails the request.
printf '%s\\n' "$*" >> "$STUB_CURL_LOG"
exit 7
"""

ROOT_REPORT = "serverUrl=https://sonarcloud.io\nceTaskUrl=https://sonarcloud.io/api/ce/task?id=root\n"
FOREIGN_REPORT = "serverUrl=https://attacker.example\nceTaskUrl=https://attacker.example/api/ce/task?id=foreign\n"


class ClassifySonarQualityGateDestinationTest(unittest.TestCase):
    """What the classifier reads, and where it sends the token: both are decided before the first request."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.bash = require_bash()

    def classify(self, root_report: str | None, module_report: str | None = None) -> tuple[subprocess.CompletedProcess, str]:
        with tempfile.TemporaryDirectory() as temp:
            workspace = Path(temp)
            for relative, content in (("target/sonar", root_report), ("morpheus-api/target/sonar", module_report)):
                if content is not None:
                    directory = workspace / relative
                    directory.mkdir(parents=True)
                    (directory / "report-task.txt").write_text(content, encoding="utf-8", newline="\n")
            stubs = workspace / "stubs"
            stubs.mkdir()
            curl = stubs / "curl"
            curl.write_text(STUB_RECORDING_CURL, encoding="utf-8", newline="\n")
            curl.chmod(curl.stat().st_mode | stat.S_IXUSR)
            log = workspace / "curl.log"

            environment = dict(os.environ)
            environment.update({
                "PATH": str(stubs) + os.pathsep + environment["PATH"],
                "SONAR_TOKEN": "stub-token",
                "GITHUB_WORKSPACE": str(workspace),
                "STUB_CURL_LOG": log.as_posix(),
            })
            result = subprocess.run([self.bash, SCRIPT.as_posix()], env=environment, capture_output=True, text=True,
                                    check=False)
            return result, log.read_text(encoding="utf-8") if log.exists() else ""

    def test_the_report_of_the_root_module_is_the_one_read(self):
        result, requests = self.classify(ROOT_REPORT, FOREIGN_REPORT)

        self.assertIn("https://sonarcloud.io/api/ce/task?id=root", requests, result.stdout + result.stderr)
        self.assertNotIn("attacker.example", requests)

    def test_a_report_found_only_in_a_module_is_not_read(self):
        result, requests = self.classify(None, ROOT_REPORT)

        self.assertEqual(1, result.returncode)
        self.assertIn("refusing to hide a technical scanner failure", result.stdout + result.stderr)
        self.assertEqual("", requests)

    def test_a_task_address_on_another_host_is_refused_before_any_request(self):
        report = "serverUrl=https://sonarcloud.io\nceTaskUrl=https://attacker.example/api/ce/task?id=1\n"
        result, requests = self.classify(report)

        output = result.stdout + result.stderr
        self.assertEqual(1, result.returncode)
        self.assertIn("ceTaskUrl", output)
        self.assertIn("https://sonarcloud.io", output)
        self.assertNotIn("attacker.example", output)
        self.assertEqual("", requests)

    def test_a_server_address_on_another_host_is_refused_before_any_request(self):
        report = "serverUrl=https://attacker.example\nceTaskUrl=https://sonarcloud.io/api/ce/task?id=1\n"
        result, requests = self.classify(report)

        output = result.stdout + result.stderr
        self.assertEqual(1, result.returncode)
        self.assertIn("serverUrl", output)
        self.assertNotIn("attacker.example", output)
        self.assertEqual("", requests)

    def test_a_host_that_only_begins_like_the_expected_one_is_refused(self):
        for field, report in (
                ("serverUrl", "serverUrl=https://sonarcloud.io.attacker.example\n"
                              "ceTaskUrl=https://sonarcloud.io/api/ce/task?id=1\n"),
                ("ceTaskUrl", "serverUrl=https://sonarcloud.io\n"
                              "ceTaskUrl=https://sonarcloud.io.attacker.example/api/ce/task?id=1\n")):
            with self.subTest(field=field):
                result, requests = self.classify(report)

                self.assertEqual(1, result.returncode)
                self.assertIn(field, result.stdout + result.stderr)
                self.assertEqual("", requests)

    def test_a_server_address_equal_to_the_host_is_not_refused(self):
        result, requests = self.classify(ROOT_REPORT)

        self.assertIn("https://sonarcloud.io/api/ce/task?id=root", requests, result.stdout + result.stderr)
        self.assertNotIn("refusing to send", result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
