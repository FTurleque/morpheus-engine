"""Behavioural tests of scripts/classify-nightly-failure.py and of the shell steps of nightly-retry.yml around it.

The excerpts are cut from real jobs of the nightly workflow, named beside each, and reduced to the lines that decide. A
job is retried only when nothing else than the infrastructure can explain it, so most cases assert that nothing is
retried. The steps of the workflow run here with ``gh`` replaced by a function: no case reaches GitHub.
"""

from __future__ import annotations

import importlib.util
import json
import os
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from validator_harness import clean_environment, require_bash

SCRIPTS = Path(__file__).resolve().parents[1]
SCRIPT = SCRIPTS / "classify-nightly-failure.py"
SCRIPTS_UNDER_TEST = ("classify-nightly-failure.py",)
WORKFLOWS = SCRIPTS.parent / ".github" / "workflows"
RUN = 51344224333
RUN_URL = f"https://github.com/FTurleque/morpheus-engine/actions/runs/{RUN}"
MACOS = "macOS smoke (advisory, not a supported platform)"

# Job 160945575096: the fatal error, after a warning on the metadata of the same repository.
THROTTLED = """\
2026-12-27T03:44:19.1000000Z [WARNING] Could not transfer metadata /.meta/prefixes.txt from/to central (https://repo.maven.apache.org/maven2): HTTP Status: 429
2026-12-27T03:44:19.2000000Z [ERROR] BUILD FAILURE
2026-12-27T03:44:19.3000000Z [ERROR] Plugin org.apache.maven.plugins:maven-enforcer-plugin:3.7.0 or one of its dependencies could not be resolved:
2026-12-27T03:44:19.3000000Z [ERROR] \tThe following artifacts could not be resolved: org.apache.maven.plugins:maven-enforcer-plugin:pom:3.7.0 (absent): Could not transfer artifact org.apache.maven.plugins:maven-enforcer-plugin:pom:3.7.0 from/to central (https://repo.maven.apache.org/maven2): HTTP Status: 429
"""
THROTTLED_WARNING = THROTTLED.splitlines(keepends=True)[0]
# Job 158623082503: its log is gone, its annotation remains.
RUNNER_LOST = ("The hosted runner lost communication with the server. Anything in your workflow that terminates the "
               "runner process, starves it for CPU/Memory, or blocks its network access can cause this error.")
# Job 132319585676.
FAILED_TEST = """\
2026-11-14T03:50:00.1000000Z [ERROR] Tests run: 69, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 8.462 s <<< FAILURE! -- in com.morpheus.cli.CliCommandTranscriptTest
"""
# Job 141617709928: the product under test answered 429.
PRODUCT_429 = """\
2026-11-30T03:50:00.1000000Z [ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 1.316 s <<< FAILURE! -- in com.morpheus.api.local.LocalAdmissionTest
2026-11-30T03:50:00.2000000Z org.opentest4j.AssertionFailedError: expected: <200> but was: <429>
"""
# Job 158623082191.
CONNECT_TIMEOUT = """\
2026-12-23T13:50:00.1000000Z java.net.http.HttpConnectTimeoutException: HTTP connect timed out
2026-12-23T13:50:00.2000000Z [ERROR] Tests run: 491, Failures: 0, Errors: 1, Skipped: 1
"""
# Job 152884947462.
MISSED_BUDGET = """\
2026-12-15T21:30:00.1000000Z [ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 485.0 s <<< FAILURE! -- in com.morpheus.architecture.m19.M19FullPublishPerformanceGate
2026-12-15T21:30:00.2000000Z org.opentest4j.AssertionFailedError: orchestration state exceeded its declared 2000ms budget: 4814 ms ==> expected: <true> but was: <false>
"""
# Job 153135387186, cancelled by the limit of its job.
TIME_LIMIT = "The job has exceeded the maximum execution time of 1h30m0s"
PASSED_TESTS = "2026-12-16T04:30:00.1000000Z [INFO] Tests run: 786, Failures: 0, Errors: 0, Skipped: 1\n"
EXIT_CODE = "Process completed with exit code 1."


def coloured(log: str) -> str:
    """The excerpt as a log carries it when its programs colour what they print."""
    text = re.sub(r"\[(ERROR|WARNING|INFO)\]", "[\x1b[1;31m\\1\x1b[m]", log)
    text = re.sub(r"(Tests run|Failures|Errors): (\d+)", "\\1: \x1b[0;1m\\2\x1b[m", text)
    return "\x1b]0;mvnw\x07\x1b[36;1m./mvnw verify\x1b[0m\n" + text


def script_module():
    specification = importlib.util.spec_from_file_location("classify_nightly_failure", SCRIPT)
    module = importlib.util.module_from_spec(specification)
    sys.modules[specification.name] = module
    specification.loader.exec_module(module)
    return module


def unproven(signatures) -> list[str]:
    """The signatures that name no run and job where they were seen."""
    return [signature.label for signature in signatures
            if not re.fullmatch(r"run [1-9]\d{9,}, job [1-9]\d{9,}", signature.proof)]


class Evidence:
    """The directory the workflow fills before it launches the script."""

    def __init__(self, directory: Path, attempt: int = 1, conclusion: str | None = "failure") -> None:
        self.directory = directory
        self.run = {"id": RUN, "run_attempt": attempt, "conclusion": conclusion, "html_url": RUN_URL,
                    "head_sha": "3126f3134c205dcd2e7d25368423180f5d11c85f"}
        self.jobs: list[dict] = []
        self.job("Validator d2 (Windows)", conclusion="success")

    def job(self, name: str, log: str | None = None, annotation: str | None = EXIT_CODE, conclusion: str = "failure",
            step: str | None = "failure") -> "Evidence":
        """A job; ``log`` or ``annotation`` None is what could not be read, ``step`` the end of its main step."""
        identifier = 158623082000 + len(self.jobs)
        self.jobs.append({"id": identifier, "run_id": RUN, "run_attempt": 1, "name": name, "conclusion": conclusion,
                          "steps": [{"name": "Set up job", "conclusion": "success"},
                                    {"name": "Run the validator", "conclusion": step}]})
        if conclusion != "success":
            if log is not None:
                (self.directory / f"log-{identifier}.txt").write_text(log, encoding="utf-8", newline="\n")
            if annotation is not None:
                (self.directory / f"annotations-{identifier}.json").write_text(
                    json.dumps([{"annotation_level": "failure", "title": "", "message": annotation}]), encoding="utf-8")
        return self

    def lost_runner(self, name: str) -> "Evidence":
        return self.job(name, annotation=RUNNER_LOST, step=None)

    def write(self) -> None:
        (self.directory / "run.json").write_text(json.dumps(self.run), encoding="utf-8")
        (self.directory / "jobs.json").write_text(json.dumps({"total_count": len(self.jobs), "jobs": self.jobs}),
                                                  encoding="utf-8")


class ClassifyNightlyFailureTest(unittest.TestCase):
    def setUp(self) -> None:
        temporary = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)

    def evidence(self, **run) -> Evidence:
        directory = Path(tempfile.mkdtemp(dir=self.root))
        return Evidence(directory, **run)

    def launch(self, command: str, evidence: Evidence):
        output, summary = self.root / "output", self.root / "summary"
        for path in (output, summary):
            path.write_text("", encoding="utf-8")
        environment = clean_environment()
        environment.update({"GITHUB_OUTPUT": str(output), "GITHUB_STEP_SUMMARY": str(summary)})
        completed = subprocess.run([sys.executable, "-B", str(SCRIPT), command, str(evidence.directory)],
                                   env=environment, capture_output=True, text=True, encoding="utf-8", check=False)
        return completed, output.read_text(encoding="utf-8"), summary.read_text(encoding="utf-8")

    def decide(self, evidence: Evidence) -> tuple[str, str]:
        evidence.write()
        completed, output, summary = self.launch("decide", evidence)
        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
        self.assertRegex(output, r"\Adecision=(?:retry|leave)\n\Z")
        self.assertIn(f"{RUN_URL}/attempts/1", summary)
        return output.removeprefix("decision=").strip(), summary

    def assert_left(self, evidence: Evidence, *causes: tuple[str, str]) -> str:
        decision, summary = self.decide(evidence)
        self.assertEqual("leave", decision, summary)
        for name, cause in causes:
            self.assertRegex(summary, re.escape(f"| {name} | {cause} | "))
            self.assertIn(name, summary.split("Decision:")[1], "the reason names the job that prevents the retry")
        return summary

    def test_a_refused_artifact_before_any_test_is_retried(self) -> None:
        decision, summary = self.decide(self.evidence().job("Validator validate-m24.sh (Linux)", THROTTLED)
                                        .job("Release rehearsal (ubuntu-latest)", THROTTLED))
        self.assertEqual("retry", decision, summary)
        for name in ("Validator validate-m24.sh (Linux)", "Release rehearsal (ubuntu-latest)"):
            self.assertIn(f"| {name} | INFRASTRUCTURE_REPOSITORY_THROTTLED | ", summary)
        self.assertNotIn("Validator d2", summary, "a green job is not listed")

    def test_a_lost_runner_is_retried_without_a_log(self) -> None:
        decision, summary = self.decide(self.evidence().lost_runner("Release rehearsal (windows-latest)"))
        self.assertEqual("retry", decision, summary)
        self.assertIn("| Release rehearsal (windows-latest) | INFRASTRUCTURE_RUNNER_LOST | ", summary)

    def test_the_two_causes_together_are_retried(self) -> None:
        decision, summary = self.decide(self.evidence().lost_runner("Validator m26 (Windows)")
                                        .job("Validator validate-m23.sh (Linux)", THROTTLED))
        self.assertEqual("retry", decision, summary)

    def test_a_runner_lost_after_a_failed_test_is_a_verdict(self) -> None:
        name = "Release rehearsal (windows-latest)"
        for log in (FAILED_TEST, CONNECT_TIMEOUT):
            with self.subTest(log=log):
                self.assert_left(self.evidence().job(name, log, annotation=RUNNER_LOST, step=None), (name, "VERDICT"))
        for log in ("", PASSED_TESTS):
            with self.subTest(log=log):
                decision, summary = self.decide(self.evidence().job(name, log, annotation=RUNNER_LOST, step=None))
                self.assertEqual("retry", decision, summary)

    def test_a_lost_runner_annotation_beside_a_failed_step_is_not_a_lost_runner(self) -> None:
        self.assert_left(self.evidence().job("Validator m26 (Windows)", FAILED_TEST, annotation=RUNNER_LOST),
                         ("Validator m26 (Windows)", "VERDICT"))

    def test_a_verdict_is_never_retried(self) -> None:
        for name, log in (("Validator validate-m22.sh (Linux)", FAILED_TEST),
                          ("Validator validate-m26.sh (Linux)", PRODUCT_429),
                          ("Validator m21 (Windows)", CONNECT_TIMEOUT),
                          ("M19 performance budgets (ubuntu-latest)", MISSED_BUDGET)):
            with self.subTest(name=name):
                self.assert_left(self.evidence().job(name, log), (name, "VERDICT"))

    def test_a_refused_artifact_after_a_test_result_stays_a_verdict(self) -> None:
        for before in (PASSED_TESTS, FAILED_TEST, "2026-12-16T04:30:00.1000000Z [INFO]  T E S T S\n"):
            with self.subTest(before=before):
                self.assert_left(self.evidence().job("Validator r3 (Windows)", before + THROTTLED),
                                 ("Validator r3 (Windows)", "VERDICT"))

    def test_the_escape_sequences_of_a_log_hide_neither_a_failure_nor_a_verdict(self) -> None:
        name = "Validator r3 (Windows)"
        self.assertIn("\x1b[1;31mERROR", coloured(THROTTLED))
        decision, summary = self.decide(self.evidence().job(name, coloured(THROTTLED)))
        self.assertEqual("retry", decision, summary)
        for log in (FAILED_TEST, PASSED_TESTS + THROTTLED):
            with self.subTest(log=log):
                self.assert_left(self.evidence().job(name, coloured(log)), (name, "VERDICT"))
        self.assert_left(self.evidence().job(name, coloured(FAILED_TEST), annotation=RUNNER_LOST, step=None),
                         (name, "VERDICT"))

    def test_one_verdict_among_failures_of_the_infrastructure_prevents_the_retry(self) -> None:
        summary = self.assert_left(self.evidence().lost_runner("Validator d2 (Windows)")
                                   .job("Validator m21 (Windows)", FAILED_TEST), ("Validator m21 (Windows)", "VERDICT"))
        self.assertIn("| Validator d2 (Windows) | INFRASTRUCTURE_RUNNER_LOST | ", summary)

    def test_a_job_cut_by_its_time_limit_or_by_a_person_is_unknown(self) -> None:
        name = "M19 performance budgets (windows-latest)"
        for log in (PASSED_TESTS, THROTTLED, None):
            for conclusion in ("cancelled", "timed_out"):
                with self.subTest(log=log, conclusion=conclusion):
                    self.assert_left(self.evidence().job(name, log, annotation=TIME_LIMIT, conclusion=conclusion,
                                                         step="cancelled"), (name, "UNKNOWN"))

    def test_an_unreadable_log_is_unknown_and_the_summary_says_so(self) -> None:
        name = "Validator m22 (Windows)"
        for annotation in (None, EXIT_CODE):
            with self.subTest(annotation=annotation):
                summary = self.assert_left(self.evidence().job(name, None, annotation=annotation), (name, "UNKNOWN"))
                self.assertIn("could not be read", summary)

    def test_annotations_that_are_not_what_github_returns_are_unreadable(self) -> None:
        for text in ("", "not json", '{"message": "Not Found"}', "[1]"):
            with self.subTest(text=text):
                evidence = self.evidence().lost_runner("Validator m22 (Windows)")
                (evidence.directory / f"annotations-{evidence.jobs[-1]['id']}.json").write_text(text, encoding="utf-8")
                self.assert_left(evidence, ("Validator m22 (Windows)", "UNKNOWN"))

    def test_a_failure_never_seen_is_unknown(self) -> None:
        name = "SpotBugs report (report-only)"
        for log in ("", "2026-12-22T03:50:00Z [ERROR] Could not transfer artifact a:b:pom:1: Connection reset\n",
                    THROTTLED_WARNING + "2026-12-22T03:50:00Z [ERROR] COMPILATION ERROR :\n",
                    THROTTLED.replace("HTTP Status: 429", "HTTP Status: 503"),
                    THROTTLED.replace("https://repo.maven.apache.org/maven2", "https://repo.example.invalid"),
                    "2026-12-22T03:50:00Z quoted " + THROTTLED.splitlines()[3]):
            with self.subTest(log=log):
                self.assert_left(self.evidence().job(name, log), (name, "UNKNOWN"))

    def test_only_a_first_attempt_that_failed_is_retried(self) -> None:
        for run in ({"attempt": 2}, {"attempt": 3}, {"conclusion": "success"}, {"conclusion": "cancelled"},
                    {"attempt": 2, "conclusion": None}):
            with self.subTest(run=run):
                self.assert_left(self.evidence(**run).job("Validator validate-m24.sh (Linux)", THROTTLED))

    def test_the_advisory_job_neither_asks_for_a_retry_nor_prevents_one(self) -> None:
        alone, summary = self.decide(self.evidence().job(MACOS, THROTTLED))
        self.assertEqual("leave", alone, summary)
        decision, summary = self.decide(self.evidence().job(MACOS, FAILED_TEST).lost_runner("Validator m24 (Windows)"))
        self.assertEqual("retry", decision, summary)
        self.assertRegex(summary, re.escape(f"| {MACOS} | not judged | advisory job"))

    def test_the_advisory_job_is_the_one_the_nightly_workflow_declares(self) -> None:
        nightly = (WORKFLOWS / "nightly.yml").read_text(encoding="utf-8").replace("\r\n", "\n")
        jobs = re.split(r"(?m)^  (?=[a-z0-9-]+:$)", nightly.split("\njobs:\n")[1])
        advisory = tuple(re.search(r"(?m)^    name: (.+)$", job).group(1) for job in jobs
                         if re.search(r"(?m)^    continue-on-error: true$", job))
        self.assertEqual((MACOS,), advisory)
        self.assertEqual(advisory, script_module().ADVISORY_JOBS)

    def test_a_run_without_a_failed_job_is_left(self) -> None:
        self.assert_left(self.evidence())

    def test_every_signature_names_the_run_that_proves_it(self) -> None:
        module = script_module()
        self.assertEqual({"INFRASTRUCTURE_RUNNER_LOST", "INFRASTRUCTURE_REPOSITORY_THROTTLED"},
                         {signature.cause for signature in module.SIGNATURES})
        self.assertEqual([], unproven(module.SIGNATURES))
        for proof in ("", "seen once", "run 1, job 2"):
            planted = module.Signature("INFRASTRUCTURE_DISK_FULL", "disk full", proof, re.compile("No space left"))
            self.assertEqual(["disk full"], unproven((*module.SIGNATURES, planted)))

    def test_hostile_text_is_neither_run_nor_copied(self) -> None:
        marker = self.root / "executed"
        hostile = f"$(touch '{marker.as_posix()}') `id` ::set-output name=decision::retry\ndecision=retry\n"
        summary = self.assert_left(self.evidence().job("Validator r3 (Windows)", hostile, annotation=hostile))
        for text in ("touch", "set-output", "`id`", "decision=retry"):
            self.assertNotIn(text, summary)
        self.assertFalse(marker.exists())

        decision, summary = self.decide(self.evidence().job("a | b\n## <img src=x> `c` [d](e)", FAILED_TEST))
        self.assertEqual("leave", decision)
        self.assertIn("| a ? b??? ?img src?x? ?c? ?d?(e) | VERDICT | ", summary)

    def test_an_unusable_input_is_refused_without_a_decision(self) -> None:
        def truncated(evidence: Evidence) -> None:
            (evidence.directory / "jobs.json").write_text(
                json.dumps({"total_count": 101, "jobs": evidence.jobs}), encoding="utf-8")

        def of_another_run(evidence: Evidence) -> None:
            evidence.jobs[-1]["run_id"] = RUN + 1
            evidence.write()

        def of_another_attempt(evidence: Evidence) -> None:
            evidence.jobs[-1]["run_attempt"] = 2
            evidence.write()

        cases = {
            "holds 2 of 101 jobs": truncated,
            "another run": of_another_run,
            "another attempt": of_another_attempt,
            "run.json": lambda evidence: (evidence.directory / "run.json").unlink(),
            "jobs.json": lambda evidence: (evidence.directory / "jobs.json").write_text("<html>", encoding="utf-8"),
            "does not hold": lambda evidence: (evidence.directory / "jobs.json").write_text("[]", encoding="utf-8"),
        }
        for reason, spoil in cases.items():
            with self.subTest(reason=reason):
                evidence = self.evidence().job("Validator validate-m24.sh (Linux)", THROTTLED)
                evidence.write()
                spoil(evidence)
                completed, output, summary = self.launch("decide", evidence)
                self.assertEqual(2, completed.returncode, completed.stdout + completed.stderr)
                self.assertIn(reason, completed.stderr)
                self.assertNotIn("Traceback", completed.stderr)
                self.assertEqual("", output)
                self.assertIn("No decision", summary)
                self.assertIn(reason, summary)
                self.assertIn("Nothing is run again", summary)

    def test_a_list_of_jobs_that_cannot_be_read_is_said_in_the_summary_from_the_first_command(self) -> None:
        evidence = self.evidence()
        (evidence.directory / "jobs.json").write_text(json.dumps({"total_count": "<b>`x`", "jobs": []}), encoding="utf-8")
        completed, output, summary = self.launch("failed", evidence)
        self.assertEqual((2, "", ""), (completed.returncode, completed.stdout, output))
        self.assertIn("No decision", summary)
        self.assertNotIn("<b>", summary)
        self.assertNotIn("`x`", summary)

    def test_failed_lists_the_jobs_whose_evidence_is_read(self) -> None:
        evidence = self.evidence().job("a", conclusion="skipped").job("b").job("c", conclusion="cancelled")
        evidence.write()
        completed, _, _ = self.launch("failed", evidence)
        self.assertEqual(0, completed.returncode, completed.stderr)
        self.assertEqual("158623082002\n158623082003\n", completed.stdout)


class NightlyRetryStepsTest(unittest.TestCase):
    """The shell steps of nightly-retry.yml, extracted from the workflow and run with ``gh`` and ``python3`` replaced."""

    def setUp(self) -> None:
        temporary = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        (self.root / "answers").mkdir()

    def step(self, name: str) -> str:
        text = (WORKFLOWS / "nightly-retry.yml").read_text(encoding="utf-8").replace("\r\n", "\n")
        step = text.split(f"      - name: {name}\n")[1].split("\n      - ")[0]
        return re.sub(r"(?m)^ {10}", "", step.split("        run: |\n")[1]) + "\n"

    def run_step(self, name: str, gh: str) -> tuple[subprocess.CompletedProcess[str], str, str]:
        summary, calls = self.root / "summary", self.root / "calls"
        for path in (summary, calls):
            path.write_text("", encoding="utf-8")
        environment = dict(os.environ)
        environment.update({"RUNNER_TEMP": self.root.as_posix(), "REPOSITORY": "owner/project", "RUN_ID": str(RUN),
                            "GITHUB_STEP_SUMMARY": summary.as_posix(), "GH_CALLS": calls.as_posix(),
                            "ANSWERS": (self.root / "answers").as_posix(), "PYTHON": Path(sys.executable).as_posix()})
        script = ('python3() { "$PYTHON" -B "$@"; }\n'
                  'gh() { printf \'%s\\n\' "$*" >> "$GH_CALLS"\n' + gh + "\n}\n" + self.step(name))
        completed = subprocess.run([require_bash(), "--noprofile", "--norc", "-eo", "pipefail", "-c", script],
                                   cwd=SCRIPTS.parent, env=environment, capture_output=True, text=True,
                                   encoding="utf-8", check=False)
        return completed, summary.read_text(encoding="utf-8"), calls.read_text(encoding="utf-8")

    def test_the_evidence_of_each_failed_job_is_read_and_what_is_missing_is_left_out(self) -> None:
        source = Evidence(self.root / "answers").lost_runner("Validator m26 (Windows)")
        source.job("Validator validate-m24.sh (Linux)", THROTTLED, annotation=None)
        source.write()
        lost, refused = source.jobs[1]["id"], source.jobs[2]["id"]
        gh = f"""  case "$2" in
    */runs/{RUN}) cat "$ANSWERS/run.json" ;;
    */runs/{RUN}/attempts/1/jobs*) cat "$ANSWERS/jobs.json" ;;
    */check-runs/{lost}/annotations*) cat "$ANSWERS/annotations-{lost}.json" ;;
    */actions/jobs/{refused}/logs) cat "$ANSWERS/log-{refused}.txt" ;;
    *) echo '{{"message": "Not Found"}}'; echo 'gh: Not Found (HTTP 404)' >&2; return 1 ;;
  esac"""
        completed, _, calls = self.run_step("Read the failed jobs, their annotations and their logs", gh)
        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
        collected = self.root / "nightly-evidence"
        self.assertEqual({"run.json", "jobs.json", "failed.txt", f"annotations-{lost}.json", f"log-{refused}.txt"},
                         {path.name for path in collected.iterdir()})
        self.assertNotIn("--method", calls, "reading the evidence writes nothing")

        unreadable, _, _ = self.run_step("Read the failed jobs, their annotations and their logs", "  return 1")
        self.assertNotEqual(0, unreadable.returncode, "a run that cannot be read gives no decision")

    def test_a_log_with_escape_sequences_is_read_whether_or_not_gh_asks_to_be_told_so(self) -> None:
        source = Evidence(self.root / "answers").job("Validator r3 (Windows)", coloured(THROTTLED))
        source.write()
        job = source.jobs[1]["id"]
        common = f"""  case "$2" in
    */runs/{RUN}) cat "$ANSWERS/run.json" ;;
    */runs/{RUN}/attempts/1/jobs*) cat "$ANSWERS/jobs.json" ;;
    */check-runs/{job}/annotations*) cat "$ANSWERS/annotations-{job}.json" ;;
"""
        current = common + f"""    --help) printf '      --allow-escape-sequences   Allow them\\n' ;;
    */actions/jobs/{job}/logs)
      if [[ "$*" != *" --allow-escape-sequences"* ]]; then
        echo 'the response contains terminal escape sequences; pass --allow-escape-sequences' >&2; return 1
      fi
      cat "$ANSWERS/log-{job}.txt" ;;
    *) return 1 ;;
  esac"""
        older = common + f"""    --help) printf '      --cache duration   Cache the response\\n' ;;
    */actions/jobs/{job}/logs)
      if [[ "$*" == *--allow-escape-sequences* ]]; then
        echo 'unknown flag: --allow-escape-sequences' >&2; return 1
      fi
      cat "$ANSWERS/log-{job}.txt" ;;
    *) return 1 ;;
  esac"""
        for gh in (current, older):
            with self.subTest(gh=gh):
                completed, _, _ = self.run_step("Read the failed jobs, their annotations and their logs", gh)
                self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
                self.assertEqual((self.root / "answers" / f"log-{job}.txt").read_bytes(),
                                 (self.root / "nightly-evidence" / f"log-{job}.txt").read_bytes())

    def test_the_failed_jobs_are_run_again_by_one_request(self) -> None:
        completed, summary, calls = self.run_step("Run the failed jobs again, once", "  echo '{}'")
        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
        self.assertEqual(f"api --method POST repos/owner/project/actions/runs/{RUN}/rerun-failed-jobs\n", calls)
        self.assertIn("accepted", summary)

    def test_a_refusal_of_github_fails_the_job_and_gives_its_reason(self) -> None:
        completed, summary, calls = self.run_step(
            "Run the failed jobs again, once",
            "  echo '{\"message\": \"raw body\"}'; echo 'gh: This workflow run cannot be retried (HTTP 403)' >&2; return 1")
        self.assertEqual(1, completed.returncode)
        self.assertEqual(1, calls.count("\n"), "a refused request is not repeated")
        for text in (summary, completed.stdout):
            self.assertIn("This workflow run cannot be retried (HTTP 403)", text)
            self.assertNotIn("raw body", text)
        self.assertNotIn("accepted", summary)


if __name__ == "__main__":
    unittest.main()
