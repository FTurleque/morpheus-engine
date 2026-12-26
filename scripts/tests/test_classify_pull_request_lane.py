"""Behavioural tests of scripts/classify-pull-request-lane.py, which grants or refuses the short CI lane.

Each case runs the script as CI does -- from the checkout of the pull request head, with the commit of the base branch
the event names -- in a throwaway Git repository whose base commit carries a list. Whatever is uncertain has to give the
complete lane: a wrong "documentation only" would skip the installer gate of a change that needs it.
"""

from __future__ import annotations

import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

from validator_harness import clean_environment

SCRIPTS = Path(__file__).resolve().parents[1]
SCRIPT = SCRIPTS / "classify-pull-request-lane.py"
SCRIPTS_UNDER_TEST = ("classify-pull-request-lane.py",)
LIST = "config/documentation-only-paths.txt"
REAL_LIST = SCRIPTS.parent / LIST
SHORT = "lane=documentation-only\n"
FULL = "lane=full\n"


class Repository:
    """A repository on which a base commit and a pull request head are written."""

    def __init__(self, directory: Path, paths: str | None) -> None:
        self.root = directory
        self.git("init", "--quiet", "--initial-branch=main")
        for relative in ("docs/user/CLI.md", "docs/user/MCP_CLIENTS.md", "scripts/tool.py",
                         "morpheus-cli/src/main/java/Main.java", "README.md"):
            self.write(relative, f"{relative}, as the base has it\n" * 5)
        if paths is not None:
            self.write(LIST, paths)
        self.base = self.commit()
        self.git("switch", "--quiet", "--create", "topic")

    def git(self, *arguments: str) -> str:
        identity = ("-c", "user.name=test", "-c", "user.email=test@example.invalid", "-c", "core.autocrlf=false",
                    "-c", "commit.gpgsign=false")
        completed = subprocess.run(["git", *identity, *arguments], cwd=self.root, env=clean_environment(),
                                   capture_output=True, text=True, check=True)
        return completed.stdout.strip()

    def write(self, relative: str, text: str) -> None:
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8", newline="\n")

    def commit(self) -> str:
        self.git("add", "--all")
        self.git("commit", "--quiet", "--message", "change")
        return self.git("rev-parse", "HEAD")


class ClassifyPullRequestLaneTest(unittest.TestCase):
    def repository(self, paths: str | None = REAL_LIST.read_text(encoding="utf-8")) -> Repository:
        temporary = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(temporary.cleanup)
        return Repository(Path(temporary.name), paths)

    def classify(self, repository: Repository, event: str = "pull_request", base: str | None = None):
        output = repository.root / ".git" / "github-output"
        output.unlink(missing_ok=True)
        environment = clean_environment()
        environment["GITHUB_OUTPUT"] = str(output)
        completed = subprocess.run(
            [sys.executable, "-B", str(SCRIPT), f"--event={event}",
             f"--base={repository.base if base is None else base}"],
            cwd=repository.root, env=environment, capture_output=True, text=True, check=False)
        self.assertEqual(0, completed.returncode, completed.stdout + completed.stderr)
        return output.read_text(encoding="utf-8"), completed.stdout

    def assert_full(self, repository: Repository, reason: str, **arguments) -> None:
        lane, log = self.classify(repository, **arguments)
        self.assertEqual(FULL, lane, log)
        self.assertIn("Complete lane", log)
        self.assertIn(reason, log)

    def change(self, *paths: str) -> Repository:
        repository = self.repository()
        for path in paths:
            repository.write(path, "changed by the pull request\n")
        repository.commit()
        return repository

    def test_a_page_alone_takes_the_short_lane(self):
        lane, log = self.classify(self.change("docs/user/CLI.md"))

        self.assertEqual(SHORT, lane, log)
        self.assertIn("Documentation-only lane", log)

    def test_every_documentation_root_takes_the_short_lane(self):
        lane, log = self.classify(self.change(
            "docs/user/CLI.md", "docs/architecture/adr/GEN-9999-a-decision.md", "openspec/changes/one/.openspec.yaml",
            "openspec/specs/one/spec.md", "README.md", "docs/user/une page accentuée.md"))

        self.assertEqual(SHORT, lane, log)

    def test_a_java_file_among_pages_takes_the_complete_lane_and_is_named(self):
        pages = [f"docs/user/PAGE_{number}.md" for number in range(10)]
        repository = self.change(*pages, "morpheus-cli/src/main/java/Main.java")

        self.assert_full(repository, "morpheus-cli/src/main/java/Main.java")

    def test_each_path_outside_the_list_takes_the_complete_lane(self):
        for path in (".github/workflows/ci.yml", "scripts/tool.py", LIST, "pom.xml", "mvnw", "contracts/public.tsv",
                     "distribution/README.md", "morpheus-cli/README.md", ".claude/rules/build.md", "never-seen.txt",
                     "docs/user/MCP_CLIENTS.md", "docs/developer/reference/openapi/morpheus-v1.yaml",
                     "docs/architecture/adr/GEN-9999-a-decision.rules.ts", "docsextra/page.md"):
            with self.subTest(path=path):
                self.assert_full(self.change(path), path)

    def test_a_script_moved_into_docs_is_seen_at_its_old_path(self):
        repository = self.repository()
        repository.git("mv", "scripts/tool.py", "docs/user/tool.md")
        repository.commit()

        self.assert_full(repository, "scripts/tool.py")

    def test_a_deleted_source_takes_the_complete_lane(self):
        repository = self.repository()
        repository.git("rm", "--quiet", "scripts/tool.py")
        repository.commit()

        self.assert_full(repository, "scripts/tool.py")

    def test_an_event_that_is_not_a_pull_request_takes_the_complete_lane(self):
        repository = self.change("docs/user/CLI.md")

        for event in ("push", "workflow_dispatch", "pull_request_target", ""):
            with self.subTest(event=event):
                self.assert_full(repository, "not a pull request", event=event)

    def test_a_base_that_cannot_be_compared_takes_the_complete_lane_and_says_why(self):
        repository = self.change("docs/user/CLI.md")

        self.assert_full(repository, "git ", base="0" * 39 + "1")
        self.assert_full(repository, "not a commit identifier", base="")
        self.assert_full(repository, "not a commit identifier", base="--output=docs/user/CLI.md")

    def test_a_base_without_a_common_ancestor_takes_the_complete_lane(self):
        repository = self.repository()
        repository.git("switch", "--quiet", "--orphan", "unrelated")
        repository.write("docs/user/CLI.md", "unrelated\n")
        repository.commit()

        self.assert_full(repository, "git diff")

    def test_a_pull_request_without_a_changed_file_takes_the_complete_lane(self):
        self.assert_full(self.repository(), "no changed file")

    def test_a_base_without_a_list_takes_the_complete_lane(self):
        repository = self.repository(paths=None)
        # The list the pull request brings is not the one that judges it.
        repository.write(LIST, "docs/**\nconfig/**\n")
        repository.commit()

        self.assert_full(repository, "git show")

    def test_a_pull_request_cannot_widen_the_list_that_judges_it(self):
        repository = self.repository()
        repository.write(LIST, "docs/**\nconfig/**\nscripts/**\n")
        repository.write("scripts/tool.py", "changed\n")
        repository.commit()

        self.assert_full(repository, LIST)

    def test_an_empty_list_takes_the_complete_lane(self):
        repository = self.repository(paths="# nothing\n\n!docs/user/CLI.md\n")
        repository.write("docs/user/CLI.md", "changed\n")
        repository.commit()

        self.assert_full(repository, "declares no path")

    def test_a_pattern_the_script_does_not_understand_takes_the_complete_lane(self):
        for pattern in ("docs/[a-z]*.md", "docs/**/page.md", "/docs/**", "! docs/user/CLI.md", "docs/?.md"):
            with self.subTest(pattern=pattern):
                repository = self.repository(paths=f"docs/**\n{pattern}\n")
                repository.write("docs/user/CLI.md", "changed\n")
                repository.commit()

                self.assert_full(repository, "is not a pattern")

    def test_a_commit_merged_on_main_since_does_not_count_as_a_change_of_the_pull_request(self):
        repository = self.change("docs/user/CLI.md")
        repository.git("switch", "--quiet", "main")
        repository.write("scripts/tool.py", "changed on main\n")
        base = repository.commit()
        repository.git("switch", "--quiet", "topic")

        lane, log = self.classify(repository, base=base)

        self.assertEqual(SHORT, lane, log)


if __name__ == "__main__":
    unittest.main()
