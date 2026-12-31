package com.morpheus.architecture.m20;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.WorkflowText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The command that decides a publication is the command the release rehearsal runs.
 *
 * <p>Intent: the release workflow runs the installer gate on a pushed tag, which is immutable; a refusal there costs a
 * version number. The rehearsal of {@code nightly.yml} therefore runs the same gate, by the same interpreter, with the
 * same arguments, the origin of the version excepted. The targets are {@code .yml} and {@code .md} files, which no
 * bytecode rule sees.</p>
 *
 * <p>Each rule is a function of the text it reads, and each planted violation below goes through that same function.</p>
 */
@CoherenceCheck
class ReleaseGateRehearsalContractTest {

    private static final String RELEASE = ".github/workflows/release.yml";
    private static final String REHEARSAL = ".github/workflows/nightly.yml";
    private static final String RELEASE_JOB = "windows-release";
    private static final String REHEARSAL_JOB = "release-rehearsal";
    private static final String GATE = "validate-m28.ps1";
    private static final String GATE_COMMAND = "& ./scripts/validate-m28.ps1 -Version $version -BaseRef origin/main";
    private static final String REHEARSAL_GROUP =
            "morpheus-nightly-${{ github.event_name == 'schedule' && 'schedule' || github.run_id }}";

    private static final String WORKFLOWS = ".github/workflows";
    private static final String CI = WORKFLOWS + "/ci.yml";
    private static final Pattern SWITCH = Pattern.compile("(?<![\\w-])-([A-Za-z]++)(?![\\w-])");
    private static final String REQUESTED_REFUSAL_SWITCH =
            " -RefuseForgottenFloor:($env:GITHUB_EVENT_NAME -eq 'workflow_dispatch')";
    private static final String REQUESTED_REFUSAL =
            ".\\scripts\\validate-m20.ps1 -Version $version -TestSigning" + REQUESTED_REFUSAL_SWITCH;

    private static final String RECORDS = "docs/project/validation";
    private static final Pattern RECORD = Pattern.compile("VALIDATION_RELEASE_(\\d+)\\.(\\d+)\\.(\\d+)\\.md");
    /** The last release qualified before a record had to name its rehearsal; a dated record is not rewritten. */
    private static final List<Integer> LAST_RELEASE_WITHOUT_THE_LINES = List.of(1, 2, 4);
    private static final Map<String, Pattern> REHEARSAL_LINES = new TreeMap<>(Map.of(
            "commit", Pattern.compile("(?m)^commit {2,}[0-9a-f]{40}\\b"),
            "commit répété", Pattern.compile("(?m)^commit répété {2,}[0-9a-f]{40}\\b"),
            "répétition", Pattern.compile("(?m)^répétition {2,}run \\d+\\b")));
    /** The last release qualified before a record had to name the trial of its published installer. */
    private static final List<Integer> LAST_RELEASE_WITHOUT_THE_TRIAL = List.of(1, 2, 5);
    private static final Map<String, Pattern> TRIAL_LINES = Map.of(
            "essai installeur", Pattern.compile("(?m)^essai installeur {2,}run \\d+\\b"));

    @Test
    void theRehearsalRunsTheInstallerGateExactlyAsTheReleaseDoes() throws IOException {
        assertEquals(List.of(), invocationViolations(read(RELEASE), read(REHEARSAL)));
    }

    @Test
    void anInvocationThatDivergesIsRefusedAndNamesBothWorkflows() throws IOException {
        String release = read(RELEASE);
        String rehearsal = read(REHEARSAL);
        String releaseCommand = "-Version $Matches.version -BaseRef origin/main";

        Map<String, String> releases = new TreeMap<>(Map.of(
                "-SkipInstaller", release.replace(releaseCommand, releaseCommand + " -SkipInstaller"),
                "origin/release", release.replace(releaseCommand, "-Version $Matches.version -BaseRef origin/release"),
                "states its version as '9.9.9'", release.replace(releaseCommand, "-Version 9.9.9 -BaseRef origin/main"),
                "0 steps", release.replace(GATE, "validate-m27.ps1")));
        Map<String, String> rehearsals = new TreeMap<>(Map.of(
                "'powershell'", inGateStep(rehearsal, "shell: powershell", "shell: pwsh"),
                "'pwsh'", inGateStep(rehearsal, "shell: powershell", "shell: pwsh"),
                "env", inGateStep(rehearsal, "shell: powershell", "shell: powershell\n        env:\n          MODE: test"),
                "-BaseRef", rehearsal.replace(GATE_COMMAND, "& ./scripts/validate-m28.ps1 -Version $version"),
                "Out-Null", rehearsal.replace(GATE_COMMAND, GATE_COMMAND + " | Out-Null"),
                "the exit code", rehearsal.replace("throw \"Full M28 gate failed", "Write-Host \"Full M28 gate failed"),
                "0 steps", rehearsal.replace(GATE_COMMAND, "# " + GATE_COMMAND)));

        releases.forEach((named, planted) -> assertRefused(named, release, planted, invocationViolations(planted, rehearsal)));
        rehearsals.forEach((named, planted) ->
                assertRefused(named, rehearsal, planted, invocationViolations(release, planted)));
    }

    @Test
    void nothingSwitchesTheRehearsedGateOffOrHidesItsVerdict() throws IOException {
        assertEquals(List.of(), laneViolations(read(REHEARSAL)));
    }

    @Test
    void aRehearsalThatCanSkipOrMaskTheGateIsRefused() throws IOException {
        String workflow = read(REHEARSAL);
        String job = WorkflowText.jobs(workflow).get(REHEARSAL_JOB);
        String gate = step(job, GATE_COMMAND);
        String build = step(job, "validate-m20.ps1 ");

        Map<String, String> planted = new TreeMap<>(Map.of(
                "schedule", workflow.replace("  schedule:\n", "  push:\n"),
                "workflow_dispatch", workflow.replace("  workflow_dispatch:\n", ""),
                "windows-latest", workflow.replace(job, job.replace("windows-latest", "windows-2022")),
                "a job condition", workflow.replace(job, job.replace("    strategy:\n",
                        "    if: github.event_name == 'schedule'\n    strategy:\n")),
                "conditioned on runner.os", workflow.replace(gate, gate.replace("if: runner.os == 'Windows'",
                        "if: runner.os == 'Windows' && github.event_name == 'schedule'")),
                "continue-on-error", workflow.replace(gate, gate.replace("        shell:",
                        "        continue-on-error: true\n        shell:")),
                "before the release build", workflow.replace(job, job.replace(gate, "\u0000").replace(build, gate)
                        .replace("\u0000", build)),
                "fetch-depth", workflow.replace(job, job.replace("          fetch-depth: 0\n", "")),
                "the POM", workflow.replace(gate, gate.replaceFirst("\\$version = python [^\n]*", "\\$version = '1.0.0'")),
                "its record", workflow.replace(job, job.replace("        if: always()\n", ""))));
        planted.putAll(Map.of(
                "secrets", workflow.replace(gate, gate.replace("        shell:",
                        "        env:\n          TOKEN: ${{ secrets.TOKEN }}\n        shell:")),
                "validation-output/m28/validation-summary.txt",
                workflow.replace("            validation-output/m28/validation-summary.txt\n", "")));
        planted.forEach((named, text) -> assertRefused(named, workflow, text, laneViolations(text)));
    }

    /**
     * Intent: a forgotten presence floor is refused by the rehearsal requested before a tag, and by neither the
     * scheduled run nor the gate of a pushed tag, where the refusal would stay red between releases or cost a version.
     */
    @Test
    void theRequestedRehearsalAloneAsksTheReleaseBuildToRefuseAForgottenFloor() throws IOException {
        assertEquals(List.of(), floorRefusalViolations(workflows()));
    }

    @Test
    void aFloorRefusalThatIsNoLongerAskedOrIsAskedElsewhereIsRefused() throws IOException {
        Map<String, String> workflows = workflows();
        String rehearsal = workflows.get(REHEARSAL);
        String step = step(WorkflowText.jobs(rehearsal).get(REHEARSAL_JOB), "validate-m20.ps1 ");

        Map<String, String> rehearsals = new TreeMap<>(Map.of(
                "got '.\\scripts\\validate-m20.ps1 -Version $version -TestSigning'",
                rehearsal.replace(REQUESTED_REFUSAL_SWITCH, ""),
                "-TestSigning -RefuseForgottenFloor'",
                rehearsal.replace(REQUESTED_REFUSAL_SWITCH, " -RefuseForgottenFloor"),
                "-eq 'schedule'", rehearsal.replace(REQUESTED_REFUSAL, REQUESTED_REFUSAL.replace("workflow_dispatch", "schedule")),
                "0 steps", rehearsal.replace(REQUESTED_REFUSAL, "# " + REQUESTED_REFUSAL),
                "conditioned on runner.os", rehearsal.replace(step, step.replace("if: runner.os == 'Windows'",
                        "if: runner.os == 'Windows' && github.event_name == 'schedule'"))));
        rehearsals.forEach((named, planted) -> assertRefused(named, rehearsal, planted,
                floorRefusalViolations(with(workflows, REHEARSAL, planted))));

        String release = workflows.get(RELEASE);
        String tagged = release.replace(GATE + " ", GATE + " -RefuseForgottenFloor ");
        assertRefused(RELEASE, release, tagged, floorRefusalViolations(with(workflows, RELEASE, tagged)));

        String ci = workflows.get(CI);
        for (String invocation : List.of(".\\scripts\\validate-m20.ps1 -RefuseForgottenFloor",
                ".\\scripts\\validate-m20.ps1 -Version 1.0.0 -refuse", ".\\scripts\\validate-m20.ps1 -R",
                ".\\scripts\\validate.cmd m20 -Re", ".\\scripts\\validate-m20.ps1 `\n          -Ref:$true",
                "$arguments += '-RefuseForgotten'", "$options = @{ RefuseForgottenFloor = $true }")) {
            String planted = ci + "\n      - run: |\n          " + invocation + "\n";
            assertRefused(CI, ci, planted, floorRefusalViolations(with(workflows, CI, planted)));
        }
        String anotherJob = rehearsal.replace("          bash \"./scripts/${VALIDATOR}\" \"${version}\"",
                "          bash \"./scripts/${VALIDATOR}\" \"${version}\" -RefuseForgottenFloor");
        assertRefused("-RefuseForgottenFloor outside", rehearsal, anotherJob,
                floorRefusalViolations(with(workflows, REHEARSAL, anotherJob)));
    }

    /**
     * Intent: a rehearsal requested for the commit to tag keeps its verdict whatever runs beside it. GitHub Actions keeps
     * one waiting run per concurrency group and cancels it when another run of the group arrives.
     */
    @Test
    void aRequestedRehearsalOwnsItsConcurrencyGroupAndScheduledRunsShareOne() throws IOException {
        assertEquals(List.of(), concurrencyViolations(read(REHEARSAL)));
    }

    @Test
    void aConcurrencyThatCanCancelARequestedRehearsalIsRefused() throws IOException {
        String workflow = read(REHEARSAL);
        for (String group : List.of("morpheus-nightly-${{ github.workflow }}", "morpheus-nightly-${{ github.sha }}",
                "morpheus-nightly-${{ github.run_id }}")) {
            String planted = workflow.replace("  group: " + REHEARSAL_GROUP + "\n", "  group: " + group + "\n");
            for (String named : List.of(REHEARSAL, "'" + group + "'", "schedule", "workflow_dispatch")) {
                assertRefused(named, workflow, planted, concurrencyViolations(planted));
            }
        }

        Map<String, String> planted = new TreeMap<>(Map.of(
                "cancel-in-progress 'true'", workflow.replace("  cancel-in-progress: false\n", "  cancel-in-progress: true\n"),
                "no top-level concurrency block", workflow.replace(WorkflowText.concurrencyBlock(workflow), ""),
                "the job " + REHEARSAL_JOB + " declares", workflow.replace("\n  " + REHEARSAL_JOB + ":\n",
                        "\n  " + REHEARSAL_JOB + ":\n    concurrency: rehearsal\n")));
        planted.forEach((named, text) -> assertRefused(named, workflow, text, concurrencyViolations(text)));
        String quotedKey = workflow.replace("\n  " + REHEARSAL_JOB + ":\n",
                "\n  " + REHEARSAL_JOB + ":\n    \"concurrency\": rehearsal\n");
        assertRefused(REHEARSAL_JOB, workflow, quotedKey, concurrencyViolations(quotedKey));
    }

    @Test
    void aQualificationRecordNamesTheRehearsalOfTheTaggedCommit() throws IOException {
        Path root = RepositoryRoot.locate();
        String procedure = read(RECORDS + "/RELEASE_QUALIFICATION.md");
        for (String line : REHEARSAL_LINES.keySet()) {
            assertTrue(Pattern.compile("(?m)^" + line + " {2,}\\S").matcher(procedure).find(),
                    () -> "the procedure must show the line '" + line + "' a qualification record carries");
        }

        int records = 0;
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.list(root.resolve(RECORDS))) {
            for (Path file : files.sorted().toList()) {
                Matcher name = RECORD.matcher(file.getFileName().toString());
                if (name.matches()) {
                    records++;
                    if (follows(name, LAST_RELEASE_WITHOUT_THE_LINES)) {
                        missingLines(Files.readString(file), REHEARSAL_LINES)
                                .forEach(line -> violations.add(file.getFileName() + " lacks the line '" + line + "'"));
                    }
                }
            }
        }
        assertTrue(records > 0, "no release record was read: the rule would pass on nothing");
        assertEquals(List.of(), violations, "a tag follows a green rehearsal of the same commit, and the record says so");
    }

    @Test
    void aRecordThatDoesNotNameItsRehearsalIsRefused() {
        String sha = "a".repeat(40);
        String complete = "commit              " + sha + "\nrépétition          run 123\ncommit répété       " + sha + "\n";
        assertEquals(List.of(), missingLines(complete, REHEARSAL_LINES));
        assertEquals(List.of("commit répété"),
                missingLines(complete.replace("commit répété", "commit relu"), REHEARSAL_LINES));
        assertEquals(List.of("répétition"), missingLines(complete.replace("run 123", "verte"), REHEARSAL_LINES));

        for (Map.Entry<String, Boolean> record : Map.of("1.2.1", false, "1.2.4", false, "1.2.5", true, "1.10.0", true,
                "2.0.0", true).entrySet()) {
            Matcher name = RECORD.matcher("VALIDATION_RELEASE_" + record.getKey() + ".md");
            assertTrue(name.matches());
            assertEquals(record.getValue(), follows(name, LAST_RELEASE_WITHOUT_THE_LINES), record.getKey());
        }
    }

    /**
     * Intent: the installer a user downloads is not the one the gate installs, so a release is qualified by a run that
     * installed the published one, and the record names that run. The verdict and the tag of the run are read by the review.
     */
    @Test
    void aQualificationRecordNamesTheTrialOfThePublishedInstaller() throws IOException {
        assertTrue(Pattern.compile("(?m)^essai installeur {2,}run ").matcher(read(RECORDS + "/RELEASE_QUALIFICATION.md")).find(),
                "the procedure must show the line 'essai installeur' a qualification record carries");

        Map<String, String> records = new TreeMap<>();
        try (Stream<Path> files = Files.list(RepositoryRoot.locate().resolve(RECORDS))) {
            for (Path file : files.toList()) {
                records.put(file.getFileName().toString(), Files.readString(file));
            }
        }
        assertTrue(records.containsKey("VALIDATION_RELEASE_1.2.5.md"), "the last record without the line was not read");
        assertEquals(List.of(), recordsWithoutATrial(records));
    }

    @Test
    void aRecordThatDoesNotNameItsTrialIsRefusedAndNamed() {
        String without = "tag                 v1.2.6\nrépétition          run 123\n";
        String complete = without + "essai installeur    run 456\n";
        String unfinished = without + "essai installeur    à faire\n";
        assertEquals(List.of(), recordsWithoutATrial(Map.of("VALIDATION_RELEASE_1.2.6.md", complete,
                "VALIDATION_RELEASE_1.2.5.md", without, "VALIDATION_M28.md", without)));
        assertEquals(List.of("VALIDATION_RELEASE_1.10.0.md lacks the line 'essai installeur'",
                        "VALIDATION_RELEASE_1.2.6.md lacks the line 'essai installeur'"),
                recordsWithoutATrial(new TreeMap<>(Map.of("VALIDATION_RELEASE_1.2.6.md", without,
                        "VALIDATION_RELEASE_1.10.0.md", unfinished))));
    }

    private static List<String> recordsWithoutATrial(Map<String, String> records) {
        List<String> violations = new ArrayList<>();
        records.forEach((file, record) -> {
            Matcher name = RECORD.matcher(file);
            if (name.matches() && follows(name, LAST_RELEASE_WITHOUT_THE_TRIAL)) {
                missingLines(record, TRIAL_LINES).forEach(line -> violations.add(file + " lacks the line '" + line + "'"));
            }
        });
        return violations;
    }

    /** The refusal of a forgotten floor is asked by the release build of a requested rehearsal, and nowhere else. */
    private static List<String> floorRefusalViolations(Map<String, String> workflows) {
        List<String> violations = new ArrayList<>();
        workflows.forEach((file, workflow) -> {
            String text = WorkflowText.executableText(workflow);
            if (REHEARSAL.equals(file)) {
                text = text.replaceFirst(Pattern.quote(REQUESTED_REFUSAL), "");
            }
            List<String> asked = refusalSwitches(text);
            if (asked.isEmpty() && text.contains("RefuseForgottenFloor")) {
                // A splatted option binds the switch without its dash.
                asked = List.of("RefuseForgottenFloor");
            }
            asked.forEach(word -> violations.add(file + " asks " + word + " outside the release build "
                    + "of a requested rehearsal: elsewhere the refusal stays red or costs a version number"));
        });
        String rehearsal = workflows.get(REHEARSAL);
        String job = WorkflowText.jobs(WorkflowText.executableText(rehearsal)).getOrDefault(REHEARSAL_JOB, "");
        List<String> steps = Stream.of(job.split("\n      - "))
                .filter(step -> settings(step).getOrDefault("run", "").contains("validate-m20.ps1 ")).toList();
        if (steps.size() != 1) {
            violations.add(steps.size() + " steps of the job " + REHEARSAL_JOB + " of " + REHEARSAL
                    + " run validate-m20.ps1 instead of one");
            return violations;
        }
        String invocation = settings(steps.get(0)).get("run").lines().map(String::strip)
                .filter(line -> line.contains("validate-m20.ps1 ")).findFirst().orElseThrow();
        if (!REQUESTED_REFUSAL.equals(invocation)) {
            violations.add(REHEARSAL + " must pass -RefuseForgottenFloor to validate-m20.ps1 on workflow_dispatch and on "
                    + "nothing else, as '" + REQUESTED_REFUSAL + "', and got '" + invocation + "'");
        }
        if (!"runner.os == 'Windows'".equals(settings(steps.get(0)).get("if"))) {
            violations.add("the release build of " + REHEARSAL + " must be conditioned on runner.os == 'Windows' and on "
                    + "nothing else");
        }
        return violations;
    }

    /**
     * The words PowerShell would bind to {@code -RefuseForgottenFloor}: it accepts any unambiguous prefix. On a line that
     * runs m20 every prefix counts; elsewhere, where {@code -R} belongs to other commands, three letters or more.
     */
    private static List<String> refusalSwitches(String text) {
        List<String> found = new ArrayList<>();
        text.replaceAll("`[ \\t]*\n[ \\t]*", " ").lines().forEach(line -> {
            int shortest = line.contains("validate") && line.contains("m20") ? 1 : 3;
            SWITCH.matcher(line).results()
                    .filter(word -> word.group(1).length() >= shortest
                            && "refuseforgottenfloor".startsWith(word.group(1).toLowerCase(Locale.ROOT)))
                    .forEach(word -> found.add(word.group()));
        });
        return found;
    }

    private static Map<String, String> workflows() throws IOException {
        Map<String, String> workflows = new TreeMap<>();
        try (Stream<Path> files = Files.list(RepositoryRoot.locate().resolve(WORKFLOWS))) {
            for (Path file : files.filter(path -> path.toString().matches(".*\\.ya?ml")).toList()) {
                workflows.put(WORKFLOWS + "/" + file.getFileName(), read(WORKFLOWS + "/" + file.getFileName()));
            }
        }
        assertTrue(workflows.keySet().containsAll(List.of(CI, RELEASE, REHEARSAL)), "the workflows were not all read");
        return workflows;
    }

    private static Map<String, String> with(Map<String, String> workflows, String file, String text) {
        Map<String, String> planted = new TreeMap<>(workflows);
        planted.put(file, text);
        return planted;
    }

    /** The gate as one workflow runs it: the keys of its step, its arguments with the version neutralised. */
    private record Invocation(Map<String, String> settings, List<String> arguments) {
    }

    private static List<String> invocationViolations(String release, String rehearsal) {
        List<String> violations = new ArrayList<>();
        Invocation tagged = invocation(RELEASE, release, RELEASE_JOB, violations);
        Invocation rehearsed = invocation(REHEARSAL, rehearsal, REHEARSAL_JOB, violations);
        if (tagged == null || rehearsed == null) {
            return violations;
        }
        TreeSet<String> keys = new TreeSet<>(tagged.settings().keySet());
        keys.addAll(rehearsed.settings().keySet());
        for (String key : keys) {
            String inRelease = tagged.settings().get(key);
            String inRehearsal = rehearsed.settings().get(key);
            if (inRelease == null || !inRelease.equals(inRehearsal)) {
                violations.add("the step of the gate declares " + key + " '" + inRelease + "' in " + RELEASE + " and '"
                        + inRehearsal + "' in " + REHEARSAL);
            }
        }
        if (!tagged.arguments().equals(rehearsed.arguments())) {
            violations.add("the gate is run as " + tagged.arguments() + " by " + RELEASE + " and as "
                    + rehearsed.arguments() + " by " + REHEARSAL);
        }
        return violations;
    }

    private static Invocation invocation(String file, String workflow, String job, List<String> violations) {
        List<String> steps = gateSteps(WorkflowText.jobs(WorkflowText.executableText(workflow)).getOrDefault(job, ""));
        if (steps.size() != 1) {
            violations.add(steps.size() + " steps of the job " + job + " of " + file + " run " + GATE + " instead of one");
            return null;
        }
        Map<String, String> settings = settings(steps.get(0));
        String run = settings.remove("run").replaceAll("`\\s*\n\\s*", " ");
        settings.remove("name");
        settings.remove("if");
        if (!settings.containsKey("shell")) {
            violations.add("the step of the gate in " + file + " must name its shell");
        }
        List<String> lines = run.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
        int index = 0;
        while (!lines.get(index).contains(GATE)) {
            index++;
        }
        if (index + 1 == lines.size() || !lines.get(index + 1).startsWith("if ($LASTEXITCODE -ne 0) { throw ")) {
            violations.add("the step of the gate in " + file + " must throw on the exit code of the gate, on the next line");
        }
        List<String> arguments = new ArrayList<>(List.of(lines.get(index).split("\\s+")));
        int version = arguments.indexOf("-Version") + 1;
        if (version == 0 || version == arguments.size() || !arguments.get(version).startsWith("$")) {
            violations.add(file + " states its version as '" + (version == 0 || version == arguments.size() ? ""
                    : arguments.get(version)) + "': it must come from the tag or from the POM, through a variable");
        } else {
            arguments.set(version, "<version>");
        }
        return new Invocation(settings, arguments);
    }

    /** What could keep the gate from running in the rehearsal, or its refusal from failing it. */
    private static List<String> laneViolations(String workflow) {
        String text = WorkflowText.executableText(workflow);
        String triggers = text.substring(0, Math.max(0, text.indexOf("\njobs:")));
        String job = WorkflowText.jobs(text).getOrDefault(REHEARSAL_JOB, "");
        List<String> violations = new ArrayList<>();
        for (String trigger : List.of("schedule", "workflow_dispatch")) {
            if (!triggers.contains("\n  " + trigger + ":")) {
                violations.add("the rehearsal must run every night and on demand: no " + trigger + " trigger");
            }
        }
        if (!job.contains("\n        os: [ubuntu-latest, windows-latest]\n")) {
            violations.add("the rehearsal must run on windows-latest, the runner of the release");
        }
        if (Pattern.compile("(?m)^ {4}if:").matcher(job).find()) {
            violations.add("a job condition can switch the rehearsal off");
        }
        if (job.contains("continue-on-error")) {
            violations.add("continue-on-error would hide the refusal of the gate");
        }
        if (job.contains("secrets.")) {
            violations.add("a rehearsal holds no secrets");
        }
        List<String> steps = List.of(job.split("\n      - "));
        List<String> gates = gateSteps(job);
        if (gates.size() != 1) {
            violations.add(gates.size() + " steps of the job " + REHEARSAL_JOB + " run " + GATE + " instead of one");
            return violations;
        }
        String gate = gates.get(0);
        if (!"runner.os == 'Windows'".equals(settings(gate).get("if"))) {
            violations.add("the gate must be conditioned on runner.os == 'Windows' and on nothing else");
        }
        if (!gate.contains("$version = python scripts/check-release-rehearsal-assets.py version pom.xml\n")) {
            violations.add("the rehearsal must read the version from the POM");
        }
        int position = steps.indexOf(gate);
        if (steps.subList(0, position).stream().anyMatch(step -> step.contains("validate-m20.ps1 "))) {
            violations.add("the gate must run before the release build, whose failure would skip it");
        }
        if (steps.subList(0, position).stream().noneMatch(step -> step.contains("uses: actions/checkout@")
                && step.contains("\n          fetch-depth: 0"))) {
            violations.add("the checkout before the gate must declare fetch-depth: 0, or origin/main is missing");
        }
        if (steps.stream().noneMatch(step -> step.contains("uses: actions/upload-artifact@")
                && "always()".equals(settings(step).get("if"))
                && step.contains("\n            validation-output/m28/validation-summary.txt"))) {
            violations.add("the rehearsal must upload its record, validation-output/m28/validation-summary.txt, "
                    + "on failure too");
        }
        return violations;
    }

    /** What could let one run of the workflow cancel, or replace in the queue, a rehearsal requested by hand. */
    private static List<String> concurrencyViolations(String workflow) {
        String text = WorkflowText.executableText(workflow);
        List<String> violations = new ArrayList<>();
        WorkflowText.jobs(text).forEach((name, job) -> {
            if (Pattern.compile("(?m)^ {4}[\"']?concurrency[\"']?\\s*:").matcher(job).find()) {
                violations.add("the job " + name + " declares a concurrency group of its own in " + REHEARSAL
                        + ": it escapes the group of its run");
            }
        });
        String block = WorkflowText.concurrencyBlock(text);
        if (block.isEmpty()) {
            violations.add(REHEARSAL + " has no top-level concurrency block: two schedule runs would overlap");
            return violations;
        }
        String group = concurrencyValue(block, "group");
        if (!REHEARSAL_GROUP.equals(group)) {
            violations.add(REHEARSAL + " declares the concurrency group '" + group + "' instead of '" + REHEARSAL_GROUP
                    + "': schedule runs must share one group, and each workflow_dispatch run must own its group, or "
                    + "another run cancels the rehearsal that waits");
        }
        String cancel = concurrencyValue(block, "cancel-in-progress");
        if (!"false".equals(cancel)) {
            violations.add(REHEARSAL + " declares cancel-in-progress '" + cancel + "' instead of 'false': a run in "
                    + "progress must reach its verdict");
        }
        return violations;
    }

    private static String concurrencyValue(String block, String key) {
        Matcher value = Pattern.compile("(?m)^ {2}" + key + ":(.*)$").matcher(block);
        return value.find() ? value.group(1).strip() : "";
    }

    private static boolean follows(Matcher record, List<Integer> release) {
        for (int part = 0; part < 3; part++) {
            int difference = Integer.parseInt(record.group(part + 1)) - release.get(part);
            if (difference != 0) {
                return difference > 0;
            }
        }
        return false;
    }

    private static List<String> missingLines(String record, Map<String, Pattern> lines) {
        return lines.entrySet().stream().filter(line -> !line.getValue().matcher(record).find())
                .map(Map.Entry::getKey).toList();
    }

    private static List<String> gateSteps(String job) {
        return Stream.of(job.split("\n      - ")).filter(step -> settings(step).getOrDefault("run", "").contains(GATE))
                .toList();
    }

    /** The keys of a step, each with its value; the first key follows the dash, the others are indented by eight. */
    private static Map<String, String> settings(String step) {
        Map<String, String> settings = new LinkedHashMap<>();
        Pattern key = Pattern.compile("(?: {8})?([a-z][a-z-]*):(.*)");
        String current = null;
        for (String line : step.lines().toList()) {
            Matcher matcher = key.matcher(line);
            if (matcher.matches()) {
                current = matcher.group(1);
                settings.put(current, matcher.group(2).strip());
            } else if (current != null && !line.isBlank()) {
                settings.merge(current, line.strip(), (value, next) -> value + "\n" + next);
            }
        }
        return settings;
    }

    private static String inGateStep(String workflow, String text, String replacement) {
        String gate = step(workflow, GATE_COMMAND);
        return workflow.replace(gate, gate.replace(text, replacement));
    }

    private static String step(String text, String command) {
        List<String> steps = Stream.of(text.split("(?=\n      - )")).filter(step -> step.contains(command)).toList();
        assertEquals(1, steps.size(), () -> "one step must contain " + command);
        return steps.get(0);
    }

    private static void assertRefused(String named, String text, String planted, List<String> violations) {
        assertFalse(planted.equals(text), () -> "the violation was not planted: " + named);
        assertTrue(violations.stream().anyMatch(violation -> violation.contains(named)),
                () -> "the workflow must be refused for '" + named + "', and gave " + violations);
    }

    private static String read(String relative) throws IOException {
        return Files.readString(RepositoryRoot.locate().resolve(relative)).replace("\r\n", "\n");
    }
}
