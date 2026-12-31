#!/usr/bin/env python3
"""Decide whether a failed run of the nightly workflow is run again, once, because only the infrastructure failed.

nightly-retry.yml launches it on the evidence it has read from GitHub: ``failed`` prints the identifiers of the failed
jobs, ``decide`` gives every one of them a cause and writes the decision, ``retry`` or ``leave``, to GITHUB_OUTPUT and
its reason to the step summary. The directory holds run.json (the run as GitHub shows it now), jobs.json (the jobs of
attempt 1) and, for each failed job, annotations-<job>.json and log-<job>.txt; one that is absent could not be read.

The run is retried only when it is a first attempt that failed and every failed job carries a signature of SIGNATURES.
A verdict, an unknown cause and a doubt all leave it red. The evidence is data: no text of a log or of an annotation is
executed or copied, and the name of a job is printed without the characters Markdown or HTML would interpret.

Exit code: 0 when a decision was taken, 2 when the evidence cannot support one; the summary then says so and why.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from dataclasses import dataclass
from pathlib import Path

RUNNER_LOST = "INFRASTRUCTURE_RUNNER_LOST"
REPOSITORY_THROTTLED = "INFRASTRUCTURE_REPOSITORY_THROTTLED"
VERDICT = "VERDICT"
UNKNOWN = "UNKNOWN"


@dataclass(frozen=True)
class Signature:
    """A failure of the infrastructure, as a real job showed it; ``proof`` names that job."""

    cause: str
    label: str
    proof: str
    pattern: re.Pattern[str]


LOST_RUNNER_ANNOTATION = Signature(
    RUNNER_LOST, "the hosted runner lost communication with the server, no step failed",
    "run 51344224333, job 158623082503",
    re.compile(r"\AThe hosted runner lost communication with the server\."))
THROTTLED_ARTIFACT = Signature(
    REPOSITORY_THROTTLED, "Maven Central answered 429 to the resolution of an artifact, before any test",
    "run 52052175512, job 160945575096",
    re.compile(r"(?m)^(?:\S+Z )?\[ERROR\]\s+The following artifacts could not be resolved: "
               r"\S+ \(absent\)(?:, \S+ \(absent\))*: Could not transfer artifact \S+ "
               r"from/to central \(https://repo\.maven\.apache\.org/maven2\): HTTP Status: 429\s*$"))
# The closed list: a failure that is not here is unknown. An entry is added with the job that proves it.
SIGNATURES = (LOST_RUNNER_ANNOTATION, THROTTLED_ARTIFACT)

# The banner Surefire prints before the first test of a module, and the totals it prints after each class.
TESTS_HAD_STARTED = re.compile(r"T E S T S|Tests run: \d")
# What Surefire prints of a test that failed; a passing class prints zeros.
A_TEST_HAD_FAILED = re.compile(r"(?:Failures|Errors): [1-9]")
# The jobs nightly.yml declares continue-on-error: they cannot fail the run.
ADVISORY_JOBS = ("macOS smoke (advisory, not a supported platform)",)
NOT_A_FAILURE = ("success", "skipped", "neutral")
# A log keeps the escape sequences that colour it, and one of them inside "[ERROR]" or "Tests run: 3" would hide both.
ESCAPE_SEQUENCE = re.compile(r"\x1b(?:\[[0-?]*[ -/]*[@-~]|\][^\x07\x1b\n]*(?:\x07|\x1b\\)|[@-Z\\^_])")
RUN_PAGE = re.compile(r"https://github\.com/[\w.-]+/[\w.-]+/actions/runs/\d+")


class UnusableEvidence(Exception):
    """The reason no decision can be taken."""


def document(directory: Path, name: str) -> dict:
    try:
        content = json.loads((directory / name).read_text(encoding="utf-8"))
    except (OSError, ValueError) as failure:
        raise UnusableEvidence(f"{name} cannot be read: {type(failure).__name__}") from failure
    if not isinstance(content, dict):
        raise UnusableEvidence(f"{name} does not hold what GitHub returns")
    return content


def jobs_of_the_first_attempt(directory: Path) -> list[dict]:
    content = document(directory, "jobs.json")
    jobs = content.get("jobs")
    if not isinstance(jobs, list) or not all(isinstance(job, dict) and isinstance(job.get("id"), int) for job in jobs):
        raise UnusableEvidence("jobs.json does not hold what GitHub returns")
    if content.get("total_count") != len(jobs):
        raise UnusableEvidence(f"jobs.json holds {len(jobs)} of {content.get('total_count')} jobs")
    if any(job.get("run_attempt") != 1 for job in jobs):
        raise UnusableEvidence("jobs.json holds the jobs of another attempt")
    return jobs


def failed(jobs: list[dict]) -> list[dict]:
    return [job for job in jobs if job.get("conclusion") not in NOT_A_FAILURE]


def annotations(directory: Path, job: int) -> list[str] | None:
    """The messages of the failure annotations of a job, or None when they could not be read."""
    try:
        content = json.loads((directory / f"annotations-{job}.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if not isinstance(content, list) or not all(isinstance(annotation, dict) for annotation in content):
        return None
    return [str(annotation.get("message")) for annotation in content if annotation.get("annotation_level") == "failure"]


def log(directory: Path, job: int) -> str | None:
    try:
        text = (directory / f"log-{job}.txt").read_text(encoding="utf-8", errors="replace")
    except OSError:
        return None
    return ESCAPE_SEQUENCE.sub("", text)


def cause(job: dict, messages: list[str] | None, text: str | None) -> tuple[str, str]:
    """The cause of a failed job, and what it was recognised by."""
    if job.get("conclusion") != "failure":
        return UNKNOWN, "the job was cut, by its time limit or by a person, before it could conclude"
    a_step_failed = any(step.get("conclusion") not in (*NOT_A_FAILURE, None) for step in job.get("steps") or [])
    if not a_step_failed and any(LOST_RUNNER_ANNOTATION.pattern.search(message) for message in messages or []):
        if A_TEST_HAD_FAILED.search(text or ""):
            return VERDICT, "a test had failed when the runner was lost"
        return LOST_RUNNER_ANNOTATION.cause, LOST_RUNNER_ANNOTATION.label
    if text is None:
        unread = "its log" if messages is not None else "its log and its annotations"
        return UNKNOWN, f"{unread} could not be read"
    if TESTS_HAD_STARTED.search(text):
        return VERDICT, "tests had started when the job failed"
    if THROTTLED_ARTIFACT.pattern.search(text):
        return THROTTLED_ARTIFACT.cause, THROTTLED_ARTIFACT.label
    return UNKNOWN, "no known signature in its log"


def printable(name: object) -> str:
    return re.sub(r"[^A-Za-z0-9 ._/(),:+'-]", "?", str(name))[:120]


def decide(directory: Path) -> tuple[bool, str]:
    """Whether the run is retried, and the summary that says why."""
    run = document(directory, "run.json")
    jobs = jobs_of_the_first_attempt(directory)
    if any(job.get("run_id") != run.get("id") for job in jobs):
        raise UnusableEvidence("jobs.json holds the jobs of another run")

    rows, judged, obstacles = [], 0, []
    for job in failed(jobs):
        name = printable(job.get("name"))
        if job.get("name") in ADVISORY_JOBS:
            rows.append(f"| {name} | not judged | advisory job: neither a reason to retry nor an obstacle |")
            continue
        judged += 1
        found, evidence = cause(job, annotations(directory, job["id"]), log(directory, job["id"]))
        rows.append(f"| {name} | {found} | {evidence} |")
        if not any(found == signature.cause for signature in SIGNATURES):
            obstacles.append(f"{name} ({found})")

    if run.get("run_attempt") != 1:
        obstacles = ["the run has already been run again"]
    elif run.get("conclusion") != "failure":
        obstacles = ["the run did not fail"]
    elif not judged:
        obstacles = ["no job that counts has failed"]
    retry = not obstacles
    page = run.get("html_url")
    shown = f"[{run['id']}]({page}/attempts/1)" if RUN_PAGE.fullmatch(str(page)) else printable(run.get("id"))
    decision = ("the failed jobs are run again, once: the infrastructure alone failed" if retry
                else "nothing is run again: " + ", ".join(obstacles))
    return retry, "\n".join([
        "## Nightly retry", "", f"Run judged: {shown}, attempt 1, commit {printable(run.get('head_sha'))}", "",
        "| Failed job | Cause | Recognised by |", "|---|---|---|", *rows, "", f"Decision: {decision}.", ""])


def append(variable: str, text: str) -> None:
    path = os.environ.get(variable)
    if path:
        with open(path, "a", encoding="utf-8", newline="\n") as stream:
            stream.write(text)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("command", choices=("failed", "decide"))
    parser.add_argument("evidence", type=Path, help="the directory that holds run.json, jobs.json and the logs")
    arguments = parser.parse_args()
    sys.stdout.reconfigure(newline="\n")
    try:
        if arguments.command == "failed":
            for job in failed(jobs_of_the_first_attempt(arguments.evidence)):
                print(job["id"])
            return 0
        retry, summary = decide(arguments.evidence)
    except UnusableEvidence as reason:
        print(f"No decision: {reason}", file=sys.stderr)
        append("GITHUB_STEP_SUMMARY", f"## Nightly retry\n\nNo decision: {printable(reason)}. Nothing is run again.\n")
        return 2
    print(summary)
    append("GITHUB_STEP_SUMMARY", summary)
    append("GITHUB_OUTPUT", f"decision={'retry' if retry else 'leave'}\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
