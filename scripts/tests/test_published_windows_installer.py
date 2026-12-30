"""Behavioural tests of scripts/verify-published-windows-installer.ps1, which installs what GitHub published.

No case downloads, builds or runs an installer of MORPHEUS. One program compiled for the run stands for every program the
script launches, and answers by the name it was copied under: ``gh``, the published Setup, ``morpheus.exe`` and
``unins000.exe``. It writes under the profile the case gives it and into a registry key made for the case, never into the
places MORPHEUS uses. The lifecycle verification is a script of the fabricated repository, at the tag the case tries.

The double writes one observation for each start: its role, its arguments, and which credential or Java it was given. That
is how a case shows that nothing was launched, or that nothing it launched could read the token.

The script runs under the interpreter it was asked to prove, so every case runs under Windows PowerShell 5.1 and under
PowerShell 7. The real trial runs on a hosted runner, by published-installer-trial.yml.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import subprocess
import tempfile
import unittest
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from validator_harness import (REPOSITORY, SCRIPTS, WINDOWS, clean_environment, require_powershell, require_tool, squeeze)

if WINDOWS:
    import winreg

SCRIPTS_UNDER_TEST = ("verify-published-windows-installer.ps1",)

SCRIPT = SCRIPTS / "verify-published-windows-installer.ps1"
SAMPLE = "experiments/m0/fixtures/openspec-basic"
RECORD = "validation-output/published-installer-trial/published-installer-trial.txt"
VERSION = "9.8.7"
TAG = f"v{VERSION}"
SETUP = f"MORPHEUS-{VERSION}-windows-x64-setup.exe"
CREDENTIAL = "fabricated-credential-of-the-test"

DOUBLE_SOURCE = r"""
using System;
using System.Collections.Generic;
using System.IO;
using System.Reflection;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using Microsoft.Win32;

[assembly: AssemblyProduct("@PRODUCT@")]

static class TrialDouble {
    static readonly UTF8Encoding Utf8 = new UTF8Encoding(false);
    static string home;
    static string fault;
    static string role;

    static string Setting(string name) { return Environment.GetEnvironmentVariable("TRIAL_DOUBLE_" + name) ?? ""; }
    static string Program { get { return Path.Combine(home, "Programs", "MORPHEUS"); } }
    static string Database { get { return Path.Combine(home, "MORPHEUS", "data", "morpheus.db"); } }

    static bool JavaIsReachable() {
        foreach (string entry in (Environment.GetEnvironmentVariable("PATH") ?? "").Split(';')) {
            string directory = entry.Trim().Trim('"');
            if (directory != "" && File.Exists(Path.Combine(directory, "java.exe"))) return true;
        }
        return false;
    }

    static void Observe(string[] args) {
        List<string> given = new List<string>();
        foreach (string name in new[] { "GH_TOKEN", "GITHUB_TOKEN", "ACTIONS_RUNTIME_TOKEN", "NVD_API_KEY", "JAVA_HOME", "JAVA_TOOL_OPTIONS" })
            if (Environment.GetEnvironmentVariable(name) != null) given.Add(name);
        if (JavaIsReachable()) given.Add("java-on-path");
        File.AppendAllText(Setting("OBSERVATIONS"), role + "|" + String.Join(" ", args) + "|" + String.Join(",", given.ToArray())
            + "|" + System.Diagnostics.Process.GetCurrentProcess().Id + "\n", Utf8);
    }

    // What GitHub attests of the double: the bytes come from this workflow, this tag and this commit.
    static bool AttestationMatches(string[] args) {
        return After(args, "--repo") == "fabricated/repository"
            && After(args, "--signer-workflow") == "fabricated/repository/.github/workflows/release.yml"
            && After(args, "--source-ref") == Setting("ATTESTED_REF")
            && After(args, "--source-digest") == Setting("ATTESTED_COMMIT");
    }

    static string After(string[] args, string name) {
        int index = Array.IndexOf(args, name);
        return index >= 0 && index + 1 < args.Length ? args[index + 1] : "";
    }

    static int Gh(string[] args) {
        string command = args[0] + " " + args[1];
        if (fault == "hanging-" + args[0] + "-" + args[1]) { Thread.Sleep(120000); return 0; }
        if (command == "repo view") { Console.Out.WriteLine("fabricated/repository"); return 0; }
        if (command == "release view") {
            if (fault == "absent-release") { Console.Error.WriteLine("release not found"); return 1; }
            Console.Out.WriteLine("{\"tagName\":\"" + (fault == "other-tag" ? "v1.0.0" : args[2]) + "\",\"isDraft\":" + (fault == "draft-release" ? "true" : "false") + "}");
            return 0;
        }
        if (command == "release download") {
            foreach (string asset in Directory.GetFiles(Setting("ASSETS")))
                File.Copy(asset, Path.Combine(After(args, "--dir"), Path.GetFileName(asset)));
            return 0;
        }
        if (command == "attestation verify") { return AttestationMatches(args) ? 0 : 1; }
        return 64;
    }

    static int Setup(string[] args) {
        if (fault == "hang") { Thread.Sleep(120000); return 0; }
        foreach (string argument in args)
            if (argument.StartsWith("/LOG=")) File.WriteAllText(argument.Substring(5), "log line of the double\r\n");
        Directory.CreateDirectory(Path.Combine(home, "MORPHEUS"));
        File.WriteAllText(Path.Combine(home, "MORPHEUS", "install.log"), "install.log line of the double\r\n");
        if (fault == "refused-setup") return 7;
        Directory.CreateDirectory(Program);
        string self = Assembly.GetExecutingAssembly().Location;
        File.Copy(self, Path.Combine(Program, "morpheus.exe"));
        File.Copy(self, Path.Combine(Program, "unins000.exe"));
        using (RegistryKey key = Registry.CurrentUser.CreateSubKey(Setting("KEY"))) key.SetValue("InstallLocation", Program + "\\");
        return 0;
    }

    static int Uninstall() {
        if (fault == "changed-database") File.AppendAllText(Database, "changed");
        if (fault != "kept-key") Registry.CurrentUser.DeleteSubKeyTree(Setting("KEY"));
        if (fault == "kept-program") return 0;
        File.Move(Assembly.GetExecutingAssembly().Location, Path.Combine(home, "moved-" + Guid.NewGuid().ToString("N") + ".exe"));
        Directory.Delete(Program, true);
        return 0;
    }

    static string Requirement() {
        string workspace = File.ReadAllLines(Database)[0];
        foreach (string file in Directory.GetFiles(Path.Combine(workspace, "openspec", "specs"), "spec.md", SearchOption.AllDirectories)) {
            Match title = Regex.Match(File.ReadAllText(file), "(?m)^### Requirement: (.+?)\\r?$");
            if (title.Success) return title.Groups[1].Value;
        }
        return "";
    }

    static int Mcp() {
        Stream input = Console.OpenStandardInput();
        Stream output = Console.OpenStandardOutput();
        while (true) {
            List<byte> received = new List<byte>();
            int next;
            while ((next = input.ReadByte()) >= 0 && next != '\n') received.Add((byte)next);
            if (received.Count == 0) break;
            if (received[0] != '{') { Console.Error.WriteLine("a message starts with the byte " + received[0]); return 65; }
            string line = Utf8.GetString(received.ToArray());
            Match id = Regex.Match(line, "\"id\":\\s*(\\d+)");
            if (!id.Success) continue;
            if (fault == "silent-server") Thread.Sleep(120000);
            string result = "{\"protocolVersion\":\"2025-06-18\"}";
            if (line.Contains("tools/call")) {
                string title = fault == "other-requirement" ? "Something else" : Requirement();
                result = "{\"content\":[{\"type\":\"text\",\"text\":\"" + title + "\"}],\"isError\":" + (fault == "tool-error" ? "true" : "false") + "}";
            }
            byte[] bytes = Utf8.GetBytes("{\"jsonrpc\":\"2.0\",\"id\":" + id.Groups[1].Value + ",\"result\":" + result + "}\n");
            output.Write(bytes, 0, bytes.Length);
            output.Flush();
        }
        if (fault == "lingering-server") Console.Error.WriteLine("the server of the double stays");
        if (fault == "lingering-server") Thread.Sleep(120000);
        return fault == "failing-server" ? 9 : 0;
    }

    static int Morpheus(string[] args) {
        switch (args[0]) {
            case "--version": Console.Out.WriteLine("MORPHEUS " + Setting("VERSION")); return 0;
            case "paths":
                Console.Out.WriteLine("data=" + Path.GetDirectoryName(Database));
                Console.Out.WriteLine("database=" + (fault == "database-elsewhere" ? "C:\\elsewhere\\morpheus.db" : Database));
                return 0;
            case "projects":
                Directory.CreateDirectory(Path.GetDirectoryName(Database));
                File.WriteAllText(Database, After(args, "--workspace") + "\n");
                Console.Out.WriteLine("projectId=01890000-0000-7000-8000-000000000001");
                return 0;
            case "sync":
                if (fault == "refused-sync") { Console.Error.WriteLine("the sync of the double refuses"); return 5; }
                Console.Out.WriteLine("published=true");
                return 0;
            case "mcp": return Mcp();
        }
        return 64;
    }

    static int Main(string[] args) {
        home = Setting("HOME");
        fault = Setting("FAULT");
        role = Path.GetFileNameWithoutExtension(Assembly.GetExecutingAssembly().Location).ToLowerInvariant();
        if (role.EndsWith("-setup")) role = "setup";
        Observe(args);
        if (role == "gh") return Gh(args);
        if (role == "git") { Thread.Sleep(120000); return 0; }
        if (role == "setup") return Setup(args);
        if (role == "unins000") return Uninstall();
        return Morpheus(args);
    }
}
"""

TAGGED_LIFECYCLE = """param([Parameter(Mandatory = $true)][string] $SetupExePath)
$given = @('GH_TOKEN', 'GITHUB_TOKEN', 'JAVA_HOME' | Where-Object { Test-Path -LiteralPath "Env:$_" }) -join ','
[System.IO.File]::AppendAllText($env:TRIAL_DOUBLE_OBSERVATIONS, "lifecycle|$($PSVersionTable.PSEdition) $SetupExePath|$given|$PID`n")
if ($env:TRIAL_DOUBLE_FAULT -eq 'altered-setup') { [System.IO.File]::AppendAllText($SetupExePath, 'altered') }
if ($env:TRIAL_DOUBLE_FAULT -eq 'refused-lifecycle') { throw 'the lifecycle of the double refuses' }
Write-Host 'lifecycle of the tag'
"""
LATER_LIFECYCLE = "throw 'this is the lifecycle of a later revision, not the one of the tag'\n"


def git(root: Path, *arguments: str) -> str:
    completed = subprocess.run(
        ["git", "-c", "user.name=fabricated", "-c", "user.email=fabricated@example.invalid", "-c", "commit.gpgsign=false",
         "-c", "tag.gpgsign=false", "-c", "core.autocrlf=false", "-c", "core.safecrlf=false", *arguments],
        cwd=root, capture_output=True, text=True, check=False)
    if completed.returncode != 0:
        raise AssertionError(f"git {arguments[0]} failed in the fabricated repository: {completed.stderr}")
    return completed.stdout.strip()


def quoted(value: object) -> str:
    return "'" + str(value).replace("'", "''") + "'"


class Trial:
    """One run of the script on a fabricated release, repository, profile and registry key."""

    def __init__(self, case: "PublishedInstallerCases | type[PublishedInstallerCases]", fault: str = "") -> None:
        directory = tempfile.TemporaryDirectory(prefix="mpt-", ignore_cleanup_errors=True)
        add_cleanup = case.addClassCleanup if isinstance(case, type) else case.addCleanup
        add_cleanup(directory.cleanup)
        self.returncode: int | None = None
        self.interpreter = case.interpreter
        self.edition = case.edition
        self.home = Path(directory.name).resolve()
        self.profile = self.home / "profile"
        self.assets = self.home / "assets"
        self.observations = self.home / "observations.txt"
        self.repository = self.home / "repository"
        for path in (self.profile, self.assets, self.home / "tools", self.home / "jdk" / "bin"):
            path.mkdir(parents=True)
        shutil.copytree(case.template, self.repository)
        shutil.copyfile(case.double, self.assets / SETUP)
        self.publish_checksum()
        shutil.copyfile(case.double, self.home / "tools" / "gh.exe")
        (self.home / "jdk" / "bin" / "java.exe").write_bytes(b"not a program")
        self.key = rf"Software\MORPHEUS script test {uuid.uuid4().hex}"
        add_cleanup(self.remove_key)
        self.arguments = ["-Tag", TAG, "-ExpectedEdition", self.edition, "-Repository", str(self.repository),
                          "-ProfileRoot", str(self.profile), "-UninstallRegistryKey", "HKCU:\\" + self.key]
        self.environment = clean_environment()
        self.environment.update({
            "GH_TOKEN": CREDENTIAL, "GITHUB_TOKEN": CREDENTIAL, "ACTIONS_RUNTIME_TOKEN": CREDENTIAL,
            "NVD_API_KEY": CREDENTIAL, "JAVA_HOME": str(self.home / "jdk"), "JAVA_TOOL_OPTIONS": "-Dfabricated=true",
            "TRIAL_DOUBLE_HOME": str(self.profile), "TRIAL_DOUBLE_ASSETS": str(self.assets), "TRIAL_DOUBLE_FAULT": fault,
            "TRIAL_DOUBLE_VERSION": VERSION, "TRIAL_DOUBLE_KEY": self.key,
            "TRIAL_DOUBLE_ATTESTED_REF": f"refs/tags/{TAG}", "TRIAL_DOUBLE_ATTESTED_COMMIT": case.tagged_commit,
            "TRIAL_DOUBLE_OBSERVATIONS": str(self.observations)})
        path = next(name for name in self.environment if name.upper() == "PATH")
        self.environment[path] = os.pathsep.join([str(self.home / "tools"), str(self.home / "jdk" / "bin"), self.environment[path]])

    def publish_checksum(self, digest: str | None = None) -> str:
        digest = digest or hashlib.sha256((self.assets / SETUP).read_bytes()).hexdigest()
        (self.assets / (SETUP + ".sha256")).write_text(f"{digest}  {SETUP}\n", encoding="ascii")
        return digest

    def replace(self, name: str, value: str) -> "Trial":
        self.arguments[self.arguments.index(name) + 1] = value
        return self

    def limit(self, name: str) -> "Trial":
        """Five seconds for one kind of program, which the double exceeds however fast the machine is; the others keep theirs."""
        self.arguments += ["-TestTimeLimits", f"{name}=5"]
        return self

    def without(self, name: str) -> "Trial":
        index = self.arguments.index(name)
        del self.arguments[index:index + 2]
        return self

    def create_key(self) -> None:
        with winreg.CreateKey(winreg.HKEY_CURRENT_USER, self.key) as key:
            winreg.SetValueEx(key, "InstallLocation", 0, winreg.REG_SZ, "somewhere")

    def key_exists(self) -> bool:
        try:
            winreg.OpenKey(winreg.HKEY_CURRENT_USER, self.key).Close()
            return True
        except FileNotFoundError:
            return False

    def remove_key(self) -> None:
        if self.key_exists():
            winreg.DeleteKey(winreg.HKEY_CURRENT_USER, self.key)

    def run(self) -> "Trial":
        return self.start("-File", str(SCRIPT), *self.arguments)

    def start(self, *command: str, creationflags: int = 0) -> "Trial":
        # A file and not a pipe: a program the script leaves behind holds a pipe open, and the case would wait for its end
        # instead of finding it alive.
        output = self.home / "output.txt"
        with output.open("wb") as stream:
            completed = subprocess.run(
                [self.interpreter, "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", *command],
                stdout=stream, stderr=subprocess.STDOUT, env=self.environment, cwd=self.home, check=False, timeout=300,
                creationflags=creationflags)
        self.returncode = completed.returncode
        self.output = output.read_text(encoding="utf-8", errors="replace")
        return self

    def run_from_a_utf8_console(self) -> "Trial":
        """In a console of its own set to code page 65001, whose encoding is written after the script."""
        script = " ".join([quoted(SCRIPT), *(name if name.startswith("-") else quoted(name) for name in self.arguments)])
        return self.start(
            "-Command",
            f"[Console]::InputEncoding = New-Object System.Text.UTF8Encoding($true); & {script}; $code = $LASTEXITCODE; "
            "Write-Output ('preamble=' + [Console]::InputEncoding.GetPreamble().Length); exit $code", creationflags=subprocess.CREATE_NO_WINDOW)

    def observed(self) -> list[tuple[str, str, str]]:
        if not self.observations.is_file():
            return []
        return [tuple(line.split("|")[:3]) for line in self.observations.read_text(encoding="utf-8").splitlines()]

    def last_program_is_running(self) -> bool:
        """Whether the last program that wrote an observation is still a process, whatever name it runs under."""
        identifier = self.observations.read_text(encoding="utf-8").splitlines()[-1].split("|")[3]
        tasks = subprocess.run(["tasklist", "/FI", f"PID eq {identifier}", "/FO", "CSV", "/NH"], capture_output=True, text=True,
                               errors="replace", check=True).stdout
        return f'"{identifier}"' in tasks

    def launched(self) -> list[str]:
        """The role of each program started from the published bytes, and the lifecycle verification."""
        return [role for role, _, _ in self.observed() if role not in ("gh", "git")]

    def record(self) -> str:
        path = self.repository / RECORD
        return path.read_text(encoding="utf-8") if path.is_file() else ""


def together(trials: dict[str, Trial]) -> dict[str, Trial]:
    """Runs trials that share nothing at the same time; the case then reads each of them."""
    with ThreadPoolExecutor(max_workers=3) as pool:
        list(pool.map(Trial.run, trials.values()))
    return trials


class PublishedInstallerCases:
    """The cases, run once under each interpreter by the two classes below."""

    edition = ""
    accepted_trial: Trial | None = None

    @classmethod
    def setUpClass(cls) -> None:
        cls.windows_powershell = require_powershell()
        cls.interpreter = cls.find_interpreter()
        directory = tempfile.TemporaryDirectory(prefix="mpt-template-", ignore_cleanup_errors=True)
        cls.addClassCleanup(directory.cleanup)
        work = Path(directory.name)
        cls.double = cls.compile(work / "double.exe", "MORPHEUS trial double")
        cls.stranger = cls.compile(work / "stranger.exe", "MORPHEUS")
        cls.template = work / "repository"
        shutil.copytree(REPOSITORY / SAMPLE, cls.template / SAMPLE)
        lifecycle = cls.template / "scripts" / "verify-windows-setup-lifecycle.ps1"
        lifecycle.parent.mkdir()
        lifecycle.write_text(TAGGED_LIFECYCLE, encoding="ascii")
        git(cls.template, "init", "--quiet", "--initial-branch=main")
        git(cls.template, "config", "maintenance.auto", "false")
        git(cls.template, "config", "gc.auto", "0")
        git(cls.template, "add", "--all")
        git(cls.template, "commit", "--quiet", "--message", "the tagged revision")
        git(cls.template, "tag", TAG)
        lifecycle.write_text(LATER_LIFECYCLE, encoding="ascii")
        git(cls.template, "commit", "--quiet", "--all", "--message", "a later revision")
        cls.tagged_commit = git(cls.template, "rev-parse", TAG)

    def accepted(self) -> Trial:
        """One accepted trial for each interpreter, read by the cases that change nothing in it."""
        cls = type(self)
        if cls.accepted_trial is None:
            # What the trial leaves is needed by the later cases: it is removed with the class, not with this case.
            cls.accepted_trial = Trial(cls).run()
        trial = cls.accepted_trial
        self.assertEqual(0, trial.returncode, trial.output)
        return trial

    @classmethod
    def compile(cls, target: Path, product: str) -> Path:
        source = target.with_suffix(".cs")
        source.write_text(DOUBLE_SOURCE.replace("@PRODUCT@", product), encoding="ascii")
        completed = subprocess.run(
            [cls.windows_powershell, "-NoLogo", "-NoProfile", "-NonInteractive", "-Command",
             f"$ErrorActionPreference = 'Stop'; Add-Type -OutputAssembly {quoted(target)} -OutputType ConsoleApplication "
             f"-TypeDefinition ([System.IO.File]::ReadAllText({quoted(source)}))"],
            capture_output=True, text=True, env=clean_environment(), check=False)
        if completed.returncode != 0 or not target.is_file():
            raise AssertionError(f"the double does not compile: {completed.stdout}{completed.stderr}")
        return target

    def says(self, trial: Trial, *fragments: str) -> None:
        for fragment in fragments:
            self.assertIn(squeeze(fragment), squeeze(trial.output))

    def refused(self, trial: Trial, *fragments: str) -> Trial:
        if trial.returncode is None:
            trial.run()
        self.assertNotEqual(0, trial.returncode, trial.output)
        self.says(trial, *fragments)
        self.assertIn("result              FAIL", trial.record())
        self.assertRegex(trial.record(), r"(?m)^time limits         \d+ seconds given$")
        self.assertNotIn("PUBLISHED INSTALLER TRIAL PASS", trial.output)
        self.assertNotIn(CREDENTIAL, trial.output + trial.record())
        return trial

    def stopped(self, trial: Trial, *fragments: str) -> Trial:
        self.refused(trial, *fragments)
        self.assertFalse(trial.last_program_is_running(), f"the script left the program running: {trial.observed()[-1]}")
        return trial

    def refused_before_download(self, trial: Trial, *fragments: str) -> Trial:
        self.refused(trial, *fragments)
        self.assertEqual([], trial.observed(), "a program was started before the refusal")
        return trial

    def refused_before_launch(self, trial: Trial, *fragments: str) -> Trial:
        self.refused(trial, *fragments)
        self.assertEqual([], trial.launched(), "an installer was started before the refusal")
        self.assertIn("gh", [role for role, _, _ in trial.observed()])
        return trial

    # -- The accepted case, which every refusal below is paired with -------------------------------------------------

    def test_a_published_installer_goes_through_the_whole_trial(self) -> None:
        trial = self.accepted()
        self.says(trial, f"PUBLISHED INSTALLER TRIAL PASS: {TAG}", "lifecycle of the tag")
        self.assertEqual(["lifecycle", "setup", "morpheus", "morpheus", "morpheus", "morpheus", "morpheus", "unins000"],
                         trial.launched())

        calls = [arguments for role, arguments, _ in trial.observed() if role == "gh"]
        self.assertEqual(["repo view", "release view", "release download", "attestation verify"],
                         [" ".join(call.split()[:2]) for call in calls])
        for binding in ("--repo fabricated/repository", f"--source-ref refs/tags/{TAG}", f"--source-digest {self.tagged_commit}",
                        "--signer-workflow fabricated/repository/.github/workflows/release.yml"):
            self.assertIn(binding, calls[-1])

        setup = next(arguments for role, arguments, _ in trial.observed() if role == "setup")
        self.assertIn("/VERYSILENT", setup)
        self.assertNotIn("/DIR", setup)
        lifecycle = next(arguments for role, arguments, _ in trial.observed() if role == "lifecycle")
        self.assertTrue(lifecycle.startswith(self.edition + " "), lifecycle)
        self.assertTrue(lifecycle.endswith(SETUP), lifecycle)

        record = trial.record()
        digest = hashlib.sha256((trial.assets / SETUP).read_bytes()).hexdigest()
        for line in (f"tag                 {TAG}", f"tag commit          {self.tagged_commit}", f"installer           {SETUP}",
                     f"sha256              {digest}", "result              PASS",
                     "locations           test locations: this record qualifies no release"):
            self.assertIn(line + "\n", record)
        self.assertRegex(record, rf"(?m)^powershell          {self.edition} \d+\.\d+")
        self.assertRegex(record, r"(?m)^windows             .*\d+\.\d+")
        self.assertRegex(record, r"(?m)^machine             .*administrator=(True|False)$")
        for step in ("checksum", "attestation", "lifecycle", "installation", "version", "synchronization", "mcp", "uninstallation",
                     "database"):
            self.assertRegex(record, rf"(?m)^step                {step}=PASS")
        self.assertFalse((trial.profile / "Programs" / "MORPHEUS").exists())
        self.assertTrue((trial.profile / "MORPHEUS" / "data" / "morpheus.db").is_file())

    def test_no_launched_program_receives_java_or_a_credential(self) -> None:
        trial = self.accepted()
        gh = {given for role, _, given in trial.observed() if role == "gh"}
        self.assertEqual({"GH_TOKEN,GITHUB_TOKEN"}, gh, "gh alone receives the token of the run, and nothing else")
        others = {role: given for role, _, given in trial.observed() if role != "gh" and given}
        self.assertEqual({}, others)

        # The double does see what a program is given: the same environment, without the script.
        trial = Trial(self)
        subprocess.run([trial.home / "tools" / "gh.exe", "repo", "view"], env=trial.environment, check=True, capture_output=True)
        self.assertEqual("GH_TOKEN,GITHUB_TOKEN,ACTIONS_RUNTIME_TOKEN,NVD_API_KEY,JAVA_HOME,JAVA_TOOL_OPTIONS,java-on-path",
                         trial.observed()[0][2])

    def test_the_time_limits_end_the_trial_before_the_job(self) -> None:
        """The script adds up the limits it gave; the job leaves ten minutes at least for the rest of its steps."""
        trial = self.accepted()
        granted = int(re.search(r"(?m)^time limits         (\d+) seconds given$", trial.record()).group(1))
        workflow = (REPOSITORY / ".github/workflows/published-installer-trial.yml").read_text(encoding="utf-8")
        job = int(re.search(r"(?m)^    timeout-minutes: (\d+)$", workflow).group(1))
        self.assertLessEqual(granted + 600, job * 60)

    # -- Refused before any download ---------------------------------------------------------------------------------

    def test_a_malformed_tag_is_refused_with_the_expected_form(self) -> None:
        tags = (VERSION, "v9.8", "v9.8.7-rc1", "refs/tags/v9.8.7", "v9.8.7;whoami", "v9.8.7\n")
        for tag, trial in together({tag: Trial(self).replace("-Tag", tag) for tag in tags}).items():
            with self.subTest(tag=tag):
                self.refused_before_download(trial, "vX.Y.Z")

    def test_an_unexpected_interpreter_is_refused_with_both_versions(self) -> None:
        other = {"Core": "Desktop", "Desktop": "Core"}[self.edition]
        trial = self.refused_before_download(Trial(self).replace("-ExpectedEdition", other),
                                             f"expected PowerShell edition {other}", f"this session is {self.edition}")
        self.assertRegex(squeeze(trial.output), rf"thissessionis{self.edition}\d+\.\d+")

    def test_a_machine_where_morpheus_is_registered_is_refused_and_left_alone(self) -> None:
        trial = Trial(self)
        trial.create_key()
        self.refused_before_download(trial, "MORPHEUS is already registered on this machine")
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, trial.key) as key:
            self.assertEqual("somewhere", winreg.QueryValueEx(key, "InstallLocation")[0])

    def test_a_profile_that_holds_a_directory_of_morpheus_is_refused_and_left_alone(self) -> None:
        for relative in ("MORPHEUS/data/morpheus.db", "Programs/MORPHEUS/morpheus.exe"):
            with self.subTest(relative=relative):
                trial = Trial(self)
                kept = trial.profile / relative
                kept.parent.mkdir(parents=True)
                kept.write_text("kept", encoding="ascii")
                self.refused_before_download(trial, "already holds", str(kept.parent if "Programs" in relative
                                                                        else kept.parent.parent))
                self.assertEqual("kept", kept.read_text(encoding="ascii"))

    def test_a_variable_that_moves_the_data_of_morpheus_is_refused_without_its_value(self) -> None:
        trial = Trial(self)
        trial.environment["MORPHEUS_DATA_DIR"] = "Z:\\a-private-place"
        self.refused_before_download(trial, "MORPHEUS_DATA_DIR")
        self.assertNotIn("a-private-place", trial.output + trial.record())

    def test_a_tag_the_repository_does_not_have_is_refused(self) -> None:
        self.refused_before_download(Trial(self).replace("-Tag", "v9.9.9"), "v9.9.9", "git fetch --tags")

    def test_a_test_location_cannot_stand_beside_a_real_one(self) -> None:
        # The real location of either would be examined on this machine; the pair is refused first.
        self.refused_before_download(Trial(self).without("-ProfileRoot"), "given together")
        self.refused_before_download(Trial(self).without("-UninstallRegistryKey"), "given together")

    def test_a_time_limit_of_the_tests_is_refused_without_the_test_locations(self) -> None:
        trial = Trial(self).without("-UninstallRegistryKey").without("-ProfileRoot").limit("setup")
        self.refused_before_download(trial, "given together")
        self.refused_before_download(Trial(self).limit("unknown"), "not a time limit")

    def test_a_git_that_never_ends_is_stopped(self) -> None:
        trial = Trial(self).limit("git")
        shutil.copyfile(self.double, trial.home / "tools" / "git.exe")
        self.stopped(trial, "git.exe did not end within 5 seconds")
        self.assertEqual([("git", "")], [(role, given) for role, _, given in trial.observed()], "git receives no token")

    def test_a_key_among_the_installed_programs_is_no_test_location(self) -> None:
        keys = (r"HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\elsewhere", r"HKLM:\Software\elsewhere",
                r"HKCU:\Software\..\Environment")
        for key, trial in together({key: Trial(self).replace("-UninstallRegistryKey", key) for key in keys}).items():
            with self.subTest(key=key):
                self.refused_before_download(trial, "not a test location")

    # -- Refused after the download, before anything is launched -----------------------------------------------------

    def test_an_absent_release_is_refused(self) -> None:
        self.refused_before_launch(Trial(self, "absent-release"), f"release {TAG} was not read")

    def test_a_draft_release_is_refused(self) -> None:
        self.refused_before_launch(Trial(self, "draft-release"), "is not published")

    def test_another_release_than_the_one_asked_is_refused(self) -> None:
        self.refused_before_launch(Trial(self, "other-tag"), "v1.0.0", f"not {TAG}")

    def test_a_gh_that_never_ends_is_stopped(self) -> None:
        calls = {"repo-view": "gh", "release-download": "download", "attestation-verify": "attestation"}
        for call, trial in together({call: Trial(self, f"hanging-{call}").limit(name) for call, name in calls.items()}).items():
            with self.subTest(call=call):
                self.stopped(self.refused_before_launch(trial, "gh.exe did not end within 5 seconds"))
                self.assertEqual(call.replace("-", " "), " ".join(trial.observed()[-1][1].split()[:2]))

    def test_a_missing_asset_is_refused(self) -> None:
        for name in (SETUP, SETUP + ".sha256"):
            with self.subTest(name=name):
                trial = Trial(self)
                (trial.assets / name).unlink()
                self.refused_before_launch(trial, f"does not publish {name}")

    def test_another_checksum_is_refused_with_both(self) -> None:
        trial = Trial(self)
        actual = hashlib.sha256((trial.assets / SETUP).read_bytes()).hexdigest()
        published = trial.publish_checksum("a" * 64)
        self.refused_before_launch(trial, published, actual)
        self.assertNotIn("attestation verify", [" ".join(a.split()[:2]) for _, a, _ in trial.observed()])

    def test_a_checksum_file_that_holds_no_checksum_is_refused(self) -> None:
        trial = Trial(self)
        (trial.assets / (SETUP + ".sha256")).write_text("", encoding="ascii")
        self.refused_before_launch(trial, "holds no SHA-256")

    def test_a_refused_attestation_is_refused(self) -> None:
        """The installer attested from another commit, or from another tag, than the one this trial names."""
        for name, value in (("COMMIT", "b" * 40), ("REF", "refs/heads/main")):
            with self.subTest(attested=name):
                trial = Trial(self)
                trial.environment[f"TRIAL_DOUBLE_ATTESTED_{name}"] = value
                self.refused_before_launch(trial, "attestation did not verify", self.tagged_commit)

    def test_test_locations_launch_nothing_but_the_double(self) -> None:
        """What keeps the two parameters from trying a real installer on a machine that has MORPHEUS."""
        trial = Trial(self)
        shutil.copyfile(self.stranger, trial.assets / SETUP)
        trial.publish_checksum()
        self.refused_before_launch(trial, "test locations", "MORPHEUS trial double")

    # -- Failures of the installer or of the program -----------------------------------------------------------------

    def test_a_refused_lifecycle_stops_the_trial(self) -> None:
        trial = self.refused(Trial(self, "refused-lifecycle"), "lifecycle verification of the tag failed")
        self.assertEqual(["lifecycle"], trial.launched())

    def test_a_setup_altered_after_its_verification_is_not_launched(self) -> None:
        trial = self.refused(Trial(self, "altered-setup"), "changed since it was verified",
                             hashlib.sha256(self.double.read_bytes()).hexdigest())
        self.assertEqual(["lifecycle"], trial.launched())

    def test_a_refused_installation_prints_the_logs(self) -> None:
        trial = self.refused(Trial(self, "refused-setup"), "exit code 7", "log line of the double",
                             "install.log line of the double")
        self.assertEqual(["lifecycle", "setup"], trial.launched())
        self.assertTrue((trial.repository / RECORD).with_name("install.log").is_file())

    def test_an_installer_that_never_ends_is_stopped(self) -> None:
        trial = self.stopped(Trial(self, "hang").limit("setup"), "did not end within 5 seconds")
        self.assertEqual("setup", trial.launched()[-1])

    def test_another_version_is_refused_with_both(self) -> None:
        trial = Trial(self)
        trial.environment["TRIAL_DOUBLE_VERSION"] = "9.8.70"
        self.refused(trial, "MORPHEUS 9.8.70", f"MORPHEUS {VERSION}")
        self.assertNotIn("version=PASS", trial.record())

    def test_a_refused_synchronization_is_refused_with_its_message(self) -> None:
        self.refused(Trial(self, "refused-sync"), "the sync of the double refuses")

    def test_a_database_elsewhere_is_refused(self) -> None:
        self.refused(Trial(self, "database-elsewhere"), "elsewhere", "default locations")

    def test_an_answer_without_the_requirement_is_refused(self) -> None:
        self.refused(Trial(self, "other-requirement"), "Session expiration")

    def test_an_error_of_the_tool_is_refused(self) -> None:
        self.refused(Trial(self, "tool-error"), "Session expiration")

    def test_a_server_that_does_not_answer_is_stopped(self) -> None:
        trial = self.stopped(Trial(self, "silent-server").limit("mcp"), "did not answer")
        self.assertEqual("mcp --stdio", trial.observed()[-1][1])

    def test_a_server_that_fails_after_its_answers_is_refused(self) -> None:
        trial = self.refused(Trial(self, "failing-server"), "exit code 9")
        self.assertNotIn("mcp=PASS", trial.record())

    def test_a_server_that_outlives_its_input_is_stopped_and_refused(self) -> None:
        trial = self.stopped(Trial(self, "lingering-server").limit("mcp-end"),
                             "the MCP server had not ended 5 seconds after the end of its input", "the server of the double stays")
        self.assertEqual("mcp --stdio", trial.observed()[-1][1])
        self.assertNotIn("mcp=PASS", trial.record())

    def test_a_utf8_console_adds_no_byte_to_the_first_message(self) -> None:
        trial = Trial(self).run_from_a_utf8_console()
        self.assertEqual(0, trial.returncode, trial.output)
        self.says(trial, "PUBLISHED INSTALLER TRIAL PASS", "preamble=3")

    def test_a_utf8_console_is_restored_after_a_failure(self) -> None:
        self.refused(Trial(self, "tool-error").run_from_a_utf8_console(), "Session expiration", "preamble=3")

    def test_a_changed_database_is_refused(self) -> None:
        trial = self.refused(Trial(self, "changed-database"), "the uninstaller changed the database")
        self.assertNotIn("database=PASS", trial.record())

    def test_a_program_left_behind_is_refused(self) -> None:
        self.refused(Trial(self, "kept-program").limit("removal"), "program directory", "still exists")

    def test_a_registration_left_behind_is_refused(self) -> None:
        self.refused(Trial(self, "kept-key").limit("removal"), "uninstall registration", "still exists")

    def test_a_record_of_an_earlier_run_does_not_survive_a_refusal(self) -> None:
        trial = Trial(self)
        stale = trial.repository / RECORD
        stale.parent.mkdir(parents=True)
        stale.write_text("result              PASS\n", encoding="ascii")
        self.refused_before_download(trial.replace("-Tag", "9.8.7"), "vX.Y.Z")
        self.assertNotIn("PASS", trial.record())


class UnderPowerShell7Test(PublishedInstallerCases, unittest.TestCase):
    edition = "Core"

    @classmethod
    def find_interpreter(cls) -> str:
        return require_tool("pwsh", shutil.which("pwsh"))


class UnderWindowsPowerShellTest(PublishedInstallerCases, unittest.TestCase):
    edition = "Desktop"

    @classmethod
    def find_interpreter(cls) -> str:
        return cls.windows_powershell


class SourcesOfTheExpectedNamesTest(unittest.TestCase):
    """The names the script expects are those the installer and the release workflow write."""

    def setUp(self) -> None:
        self.script = SCRIPT.read_bytes().decode("ascii")
        installer = (REPOSITORY / "distribution/windows/MORPHEUS.iss").read_text(encoding="utf-8")
        # The production branch: what stands between #else and #endif of the [Setup] section.
        self.production = installer.split("#ifdef SmokeMode", 1)[1].split("#else", 1)[1].split("#endif", 1)[0]
        self.installer = installer

    def test_the_refused_registration_is_the_one_of_the_installer(self) -> None:
        identifier = re.search(r"^AppId=\{(\{[0-9A-F-]+\})$", self.production, re.MULTILINE).group(1)
        self.assertIn(rf"\CurrentVersion\Uninstall\{identifier}_is1'", self.script)

    def test_the_refused_directories_are_those_of_the_installer(self) -> None:
        program = re.search(r"^DefaultDirName=\{localappdata\}\\(.+)$", self.production, re.MULTILINE).group(1)
        data = re.search(r"\{localappdata\}\\([^']+)\\data'", self.installer).group(1)
        self.assertIn(f"@('{data}', '{program}')", self.script)

    def test_the_downloaded_name_is_the_one_the_installer_compiles(self) -> None:
        name = re.search(r"^OutputBaseFilename=(.+)$", self.production, re.MULTILINE).group(1)
        self.assertIn('"' + name.replace("{#MyAppVersion}", "$Version") + '.exe"', self.script)

    def test_the_sample_project_and_the_lifecycle_exist(self) -> None:
        for path in (SAMPLE, "scripts/verify-windows-setup-lifecycle.ps1"):
            self.assertIn(f"'{path}'", self.script)
            self.assertTrue((REPOSITORY / path).exists(), path)


if __name__ == "__main__":
    unittest.main()
