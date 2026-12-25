package com.morpheus.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A gate the repository declares has to be reachable by an invocation the repository actually performs.
 *
 * <p>Four things made gates unreachable without anything failing: five performance tests whose class names match no
 * Surefire pattern and that no workflow ran, two Maven profiles no workflow named, four validators pinned to branches
 * that no longer exist and with no shell twin, and documentation that cites a wrapper script which was removed. Each
 * rule below reads text, because the targets are {@code .sh}, {@code .ps1}, {@code .yml}, {@code .xml} and {@code .md},
 * which a bytecode rule cannot see.</p>
 *
 * <p>Every rule reads <em>executable</em> text: YAML and shell comments are removed first, otherwise a header comment
 * that mentions a validator would satisfy "a workflow runs it". Every rule also asserts that the population it reads is
 * not empty, since a rule that matches nothing passes too ({@code archRule.failOnEmptyShould} does not apply to
 * filesystem rules).</p>
 */
@CoherenceCheck
class GateReachabilityArchitectureTest {
    private static final Pattern VALIDATOR_FILE = Pattern.compile("validate-(.+)\\.(ps1|sh)");
    private static final Pattern SUREFIRE_DEFAULT_NAME = Pattern.compile("Test.*|.*Test|.*Tests|.*TestCase");
    private static final Pattern TEST_METHOD = Pattern.compile("@(?:Test|ParameterizedTest|RepeatedTest)\\b");
    private static final Pattern PROFILE_ID = Pattern.compile("<profile>\\s*<id>([^<]+)</id>", Pattern.DOTALL);
    private static final Pattern PROFILE_ARGUMENT = Pattern.compile("(?:^|[\\s\"'])-P\\s*([A-Za-z0-9_.,!-]+)");
    private static final Pattern SUREFIRE_PLUGIN = Pattern.compile(
            "<artifactId>maven-surefire-plugin</artifactId>(.*?)</plugin>", Pattern.DOTALL);
    private static final Pattern SUREFIRE_INCLUDE = Pattern.compile("<include>([^<]+)</include>");
    private static final Pattern REMOVED_WRAPPER = Pattern.compile("validate-[a-z0-9]+\\.cmd");
    private static final Pattern CITED_WRAPPER = Pattern.compile("validate-([a-z0-9]+)[.]cmd");
    private static final Pattern DISPATCHER_TARGET = Pattern.compile("validate\\.cmd\\s+([a-z]\\d+)\\b");
    private static final Pattern FIRST_SECTION = Pattern.compile("(?m)^## ");
    private static final Pattern DATED_NOTE = Pattern.compile("^> Note du \\d{2}/\\d{2}/\\d{4} ");

    /**
     * Profiles that no workflow runs on purpose, each with the reason. Empty: both audit profiles are run by the
     * nightly workflow. An entry without a reason, or naming a profile the POM no longer declares, fails the suite.
     */
    private static final Map<String, String> MANUAL_ONLY_PROFILES = Map.of();

    private static final String REHEARSAL_JOB = "release-rehearsal";
    private static final String REHEARSAL_ASSETS_JOB = "release-rehearsal-assets";

    /** Each variant of the release rehearsal validator, and the {@code runner.os} whose step must run it. */
    private static final Map<String, String> RELEASE_REHEARSAL_VALIDATORS =
            Map.of("validate-m20.sh", "Linux", "validate-m20.ps1", "Windows");

    /** The installer gate the rehearsal runs as the release workflow does, and the validators it chains. */
    private static final List<String> REHEARSED_INSTALLER_GATE =
            List.of("validate-m28.ps1", "validate-r2.ps1", "validate-m27.ps1");

    /** The nightly job that hands each {@code .ps1} validator no other workflow launches to the dispatcher. */
    private static final String WINDOWS_VALIDATORS_JOB = "windows-validators";
    private static final Pattern WINDOWS_VALIDATOR_TARGETS = Pattern.compile("(?m)^\\s+target:\\s*\\[([^\\]]+)\\]");

    /** The job of the continuous-integration workflow that every pull request must pass, and its two legs. */
    private static final String CI_VERIFY_JOB = "verify";
    private static final List<String> CI_LEGS = List.of("Linux", "Windows");
    private static final Pattern SCRIPT_TESTS_COMMAND = Pattern.compile(
            "python3?\\s+(?:-\\S+\\s+)*-m\\s+unittest\\s+discover\\s+-s\\s+scripts/tests(?![A-Za-z0-9_/-])");

    /** What only a real release may do or say. */
    private static final List<String> REHEARSAL_MUST_NOT = List.of(
            "git push", "gh release", "actions/attest", "id-token: write", "attestations: write", "contents: write",
            "RELEASE QUALIFICATION PASS",
            // A rehearsal that trusted its own test identity would prove a "valid" signature nothing else trusts.
            "Import-Certificate", "certutil -addstore", "Cert:\\LocalMachine\\Root", "Cert:\\CurrentUser\\Root");

    /** Documentation that states what to run now. Dated records (validation proofs, execution plans, ADRs) are not here. */
    private static final List<String> CURRENT_DOCUMENT_FILES =
            List.of(
                    "README.md", "CONTRIBUTING.md", "scripts/README.md", "docs/README.md", "distribution/README.md");

    @Test
    void everyValidatorExistsOnBothPlatforms() throws IOException {
        Path scripts = RepositoryRoot.locate().resolve("scripts");
        Map<String, Set<String>> platformsByTarget = new TreeMap<>();
        for (Path file : list(scripts)) {
            Matcher matcher = VALIDATOR_FILE.matcher(file.getFileName().toString());
            if (matcher.matches()) {
                platformsByTarget.computeIfAbsent(matcher.group(1), key -> new TreeSet<>()).add(matcher.group(2));
            }
        }
        assertFalse(platformsByTarget.isEmpty(), "no validator found under scripts/: the rule would pass on nothing");

        List<String> lonely = new ArrayList<>();
        platformsByTarget.forEach((target, platforms) -> {
            if (!platforms.contains("ps1")) {
                lonely.add(target + " has no scripts/validate-" + target + ".ps1");
            }
            if (!platforms.contains("sh")) {
                lonely.add(target + " has no scripts/validate-" + target + ".sh");
            }
        });
        assertTrue(lonely.isEmpty(), () -> "a validator must exist on both platforms or on neither: " + lonely);
    }

    /**
     * Each variant of each validator is launched by a workflow: named by a step, reached through a validator a step
     * names, or, for a {@code .ps1}, given as a target to the dispatcher by the Windows lane of the nightly workflow.
     * A Linux lane alone left eight {@code .ps1} validators reachable only by hand, and the Windows half of a gate
     * whose Linux half is a required check ran nowhere. The platform is proven for the Windows lane, which must run on
     * {@code windows-latest}; for a validator a step names, it is the interpreter of that step, which this rule does
     * not read.
     */
    @Test
    void everyValidatorIsLaunchedByAWorkflow() throws IOException {
        Path root = RepositoryRoot.locate();
        String workflows = workflowsExecutableText(root);
        Set<String> dispatched = windowsLaneValidators(root);

        for (String extension : List.of("sh", "ps1")) {
            Map<String, String> texts = validatorTexts(root, extension);
            if (extension.equals("ps1")) {
                Set<String> unknown = new TreeSet<>(dispatched);
                unknown.removeAll(texts.keySet());
                assertTrue(unknown.isEmpty(),
                        () -> "the Windows validator lane names targets without a validator: " + unknown);
            }
            Set<String> launched = new TreeSet<>();
            for (String name : texts.keySet()) {
                if (fileNamePattern(name).matcher(workflows).find() || dispatched.contains(name)) {
                    launched.add(name);
                }
            }
            Set<String> unlaunched = new TreeSet<>(texts.keySet());
            unlaunched.removeAll(closedUnderNaming(launched, texts));
            assertTrue(unlaunched.isEmpty(),
                    () -> "no workflow launches these validators, directly, through another validator, or through "
                            + "the Windows lane of nightly.yml: " + unlaunched);
        }
    }

    /** The {@code .ps1} validators the Windows lane of the nightly workflow hands to the dispatcher. */
    private static Set<String> windowsLaneValidators(Path root) throws IOException {
        String lane = jobText(nightlyExecutableText(root), WINDOWS_VALIDATORS_JOB);
        assertTrue(lane.contains("runs-on: windows-latest"), "the Windows validator lane must run on windows-latest");
        assertTrue(lane.contains("\\scripts\\validate.cmd $env:TARGET"),
                "the Windows validator lane must hand its target to scripts\\validate.cmd");
        assertFalse(lane.contains("continue-on-error"), "a red Windows validator must make its leg red");
        Matcher matrix = WINDOWS_VALIDATOR_TARGETS.matcher(lane);
        assertTrue(matrix.find(), "the Windows validator lane must declare its targets as one matrix list");
        Set<String> dispatched = new TreeSet<>();
        for (String target : matrix.group(1).split(",")) {
            dispatched.add("validate-" + target.trim() + ".ps1");
        }
        return dispatched;
    }

    /** The executable text of every validator of one extension, by file name. */
    private static Map<String, String> validatorTexts(Path root, String extension) throws IOException {
        Map<String, String> texts = new TreeMap<>();
        for (Path validator : validators(root, extension)) {
            texts.put(validator.getFileName().toString(), executableText(validator));
        }
        assertTrue(texts.size() > 5, "too few ." + extension + " validators: the rule would pass on nothing");
        return texts;
    }

    /** The launched validators plus every validator a launched one names, until nothing more is named. */
    private static Set<String> closedUnderNaming(Set<String> launched, Map<String, String> texts) {
        Set<String> reached = new TreeSet<>(launched);
        List<String> pending = new ArrayList<>(launched);
        while (!pending.isEmpty()) {
            String launcher = pending.remove(pending.size() - 1);
            for (String name : texts.keySet()) {
                if (!reached.contains(name) && fileNamePattern(name).matcher(texts.get(launcher)).find()) {
                    reached.add(name);
                    pending.add(name);
                }
            }
        }
        return reached;
    }

    @Test
    void noValidatorSwitchesToANamedBranch() throws IOException {
        Path scripts = RepositoryRoot.locate().resolve("scripts");
        Pattern movesTheCheckout = Pattern.compile("\\bgit\\s+(?:switch|checkout)\\b");
        List<String> offenders = new ArrayList<>();
        int validators = 0;
        for (Path file : list(scripts)) {
            if (!VALIDATOR_FILE.matcher(file.getFileName().toString()).matches()) {
                continue;
            }
            validators++;
            String[] lines = executableText(file).split("\\R");
            for (int index = 0; index < lines.length; index++) {
                if (movesTheCheckout.matcher(lines[index]).find()) {
                    offenders.add(file.getFileName() + ":" + (index + 1));
                }
            }
        }
        assertTrue(validators > 0, "no validator found: the rule would pass on nothing");
        assertTrue(offenders.isEmpty(),
                () -> "a validator qualifies the checkout it runs from and must not move it to a branch: " + offenders);
    }

    @Test
    void everyTestClassOutsideSurefireSelectionIsNamedByAValidatorAWorkflowRuns() throws IOException {
        Path root = RepositoryRoot.locate();
        List<String> unselected = new ArrayList<>();
        int scanned = 0;
        for (String module : declaredModules(root)) {
            Path tests = root.resolve(module).resolve("src/test/java");
            if (!Files.isDirectory(tests)) {
                continue;
            }
            List<Pattern> moduleIncludes = surefireIncludes(root.resolve(module).resolve("pom.xml"));
            try (Stream<Path> files = Files.walk(tests)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                    scanned++;
                    String simpleName = file.getFileName().toString().replaceFirst("\\.java$", "");
                    if (isSelected(simpleName, moduleIncludes)
                            || !TEST_METHOD.matcher(Files.readString(file)).find()) {
                        continue;
                    }
                    unselected.add(simpleName);
                }
            }
        }
        assertTrue(scanned > 100, "too few test sources scanned (" + scanned + "): the rule would pass on nothing");

        List<Path> shellValidators = validators(root, "sh");
        List<Path> powerShellValidators = validators(root, "ps1");
        String workflows = workflowsExecutableText(root);
        assertFalse(workflows.isBlank(), "no workflow text read: the rule would pass on nothing");

        List<String> unreachable = new ArrayList<>();
        for (String gate : unselected) {
            Pattern name = Pattern.compile("\\b" + Pattern.quote(gate) + "\\b");
            List<Path> shellNamers = namingValidators(shellValidators, name);
            List<Path> powerShellNamers = namingValidators(powerShellValidators, name);
            if (shellNamers.isEmpty() || powerShellNamers.isEmpty()) {
                unreachable.add(gate + " is not named by a validator on "
                        + (shellNamers.isEmpty() ? "Linux (.sh)" : "Windows (.ps1)"));
                continue;
            }
            boolean run = Stream.concat(shellNamers.stream(), powerShellNamers.stream())
                    .map(path -> path.getFileName().toString().replaceFirst("\\.(?:ps1|sh)$", ""))
                    .anyMatch(validator -> Pattern.compile(
                            "(?<![A-Za-z0-9-])" + Pattern.quote(validator) + "(?![A-Za-z0-9-])")
                            .matcher(workflows).find());
            if (!run) {
                unreachable.add(gate + " is named by a validator that no workflow runs");
            }
        }
        assertTrue(unreachable.isEmpty(),
                () -> "Surefire does not select these test classes, so only a validator a workflow runs can: "
                        + unreachable);
    }

    /**
     * The release workflow runs on a pushed tag only, so the build half of a release -- and the Linux packaging, which
     * no other workflow reaches -- was exercised on the day of a release and never before. The M20 validator rehearses
     * it on a tag that never leaves the checkout; this holds the lane that runs it, on each platform by name: the
     * extension is part of the match because a lane that kept one variant only would still name the validator.
     */
    @Test
    void theReleaseRehearsalValidatorIsLaunchedByAWorkflowOnEachPlatform() throws IOException {
        String lane = jobText(nightlyExecutableText(RepositoryRoot.locate()), REHEARSAL_JOB);
        assertTrue(lane.contains("ubuntu-latest") && lane.contains("windows-latest"),
                "the release rehearsal must run on both platforms");

        RELEASE_REHEARSAL_VALIDATORS.forEach((variant, platform) -> {
            Pattern invocation = Pattern.compile("(?<![A-Za-z0-9-])" + Pattern.quote(variant) + "(?![A-Za-z0-9])");
            List<String> launching = new ArrayList<>();
            for (String step : lane.split("\n      - ")) {
                int run = step.indexOf("\n        run:");
                if (run >= 0 && invocation.matcher(step.substring(run)).find()) {
                    launching.add(step);
                }
            }
            assertEquals(1, launching.size(),
                    () -> "exactly one step of the release rehearsal must run " + variant + "; a mention outside a "
                            + "run: block launches nothing, and a regression in the release build would wait for the "
                            + "day of the tag");
            assertTrue(launching.get(0).contains("\n        if: runner.os == '" + platform + "'\n"),
                    () -> "the step that runs " + variant + " must be conditioned on runner.os == '" + platform
                            + "' and on nothing else: any other condition can switch the rehearsal off on that "
                            + "platform");
        });
    }

    /**
     * The scripts of {@code scripts/} are what the gates are held by, and half of them are {@code .ps1}. Their tests
     * ran on the Linux leg only, so no machine ever ran a case against a PowerShell script. The tests of
     * {@code scripts/tests} hold the validators and the inventory of the scripts; this holds the two steps that run
     * them, by leg: a workflow that kept one step would still name the command.
     */
    @Test
    void theScriptTestsRunOnEachLegOfTheContinuousIntegrationWorkflow() throws IOException {
        String job = jobText(executableText(RepositoryRoot.locate().resolve(".github/workflows/ci.yml")), CI_VERIFY_JOB);
        assertTrue(job.contains("ubuntu-latest") && job.contains("windows-latest"),
                "the verify job of ci.yml must run on both platforms");

        for (String leg : CI_LEGS) {
            List<String> running = new ArrayList<>();
            for (String step : job.split("\n      - ")) {
                int run = step.indexOf("\n        run:");
                if (run >= 0 && SCRIPT_TESTS_COMMAND.matcher(step.substring(run)).find()
                        && step.contains("\n        if: runner.os == '" + leg + "'\n")) {
                    running.add(step);
                }
            }
            assertEquals(1, running.size(),
                    () -> "exactly one step of the verify job of ci.yml must run the tests of scripts/tests on the "
                            + leg + " leg, conditioned on runner.os == '" + leg + "' and on nothing else: without it "
                            + "no machine runs the cases of that leg's interpreter");
            assertFalse(running.get(0).contains("continue-on-error"),
                    () -> "the step that runs the script tests on the " + leg + " leg must fail the job when they fail");
        }
    }

    /** A rehearsal that could publish would be a release nobody decided, and evidence nobody should trust. */
    @Test
    void aReleaseRehearsalCannotPublishAttestOrPassForAQualification() throws IOException {
        Path root = RepositoryRoot.locate();
        String nightly = nightlyExecutableText(root);
        int jobs = nightly.indexOf("\njobs:");
        assertTrue(jobs > 0, "the nightly workflow must declare its jobs");

        Map<String, String> rehearsal = new TreeMap<>();
        // The rehearsal jobs declare no permissions of their own and inherit the workflow's: both are read.
        rehearsal.put("nightly.yml, before its jobs", nightly.substring(0, jobs));
        rehearsal.put("nightly.yml job " + REHEARSAL_JOB, jobText(nightly, REHEARSAL_JOB));
        rehearsal.put("nightly.yml job " + REHEARSAL_ASSETS_JOB, jobText(nightly, REHEARSAL_ASSETS_JOB));
        for (String variant : Stream.concat(RELEASE_REHEARSAL_VALIDATORS.keySet().stream(),
                REHEARSED_INSTALLER_GATE.stream()).toList()) {
            rehearsal.put(variant, executableText(root.resolve("scripts").resolve(variant)));
        }
        rehearsal.put("check-release-rehearsal-assets.py",
                Files.readString(root.resolve("scripts/check-release-rehearsal-assets.py")));
        // The validators only start the build; the scripts that do it are what a rehearsal really runs.
        int buildScripts = 0;
        for (String directory : List.of("distribution", "distribution/windows")) {
            for (Path script : list(root.resolve(directory))) {
                String name = script.getFileName().toString();
                if (name.endsWith(".sh") || name.endsWith(".ps1")) {
                    rehearsal.put(directory + "/" + name, executableText(script));
                    buildScripts++;
                }
            }
        }
        assertTrue(buildScripts >= 4, "too few release build scripts read (" + buildScripts
                + "): the rule would pass on nothing");

        rehearsal.forEach((name, text) -> {
            for (String forbidden : REHEARSAL_MUST_NOT) {
                assertFalse(text.contains(forbidden),
                        () -> name + " contains '" + forbidden + "': a rehearsal builds, it does not publish, attest, "
                                + "claim a qualification or trust the identity it test-signs with");
            }
        });
    }

    @Test
    void everyRootPomProfileIsNamedByAWorkflowOrExcusedWithAReason() throws IOException {
        Path root = RepositoryRoot.locate();
        String pom = Files.readString(root.resolve("pom.xml"));
        Set<String> declared = new TreeSet<>();
        Matcher profiles = PROFILE_ID.matcher(pom);
        while (profiles.find()) {
            declared.add(profiles.group(1).trim());
        }
        assertFalse(declared.isEmpty(), "no profile found in the root POM: the rule would pass on nothing");

        Set<String> named = new TreeSet<>();
        Matcher arguments = PROFILE_ARGUMENT.matcher(workflowsExecutableText(root));
        while (arguments.find()) {
            for (String profile : arguments.group(1).split(",")) {
                named.add(profile.startsWith("!") ? profile.substring(1) : profile);
            }
        }

        MANUAL_ONLY_PROFILES.forEach((profile, reason) -> {
            assertTrue(declared.contains(profile), "an excuse names a profile the root POM no longer declares: " + profile);
            assertFalse(reason.isBlank(), "a manual-only profile needs the reason it is manual: " + profile);
        });
        Set<String> unreached = new TreeSet<>(declared);
        unreached.removeAll(named);
        unreached.removeAll(MANUAL_ONLY_PROFILES.keySet());
        assertTrue(unreached.isEmpty(),
                () -> "these Maven profiles are run by no workflow and are not listed as manual-only: " + unreached);
    }

    @Test
    void currentDocumentationNamesOnlyResolvingCommands() throws IOException {
        Path root = RepositoryRoot.locate();
        List<Path> documents = new ArrayList<>();
        for (String file : CURRENT_DOCUMENT_FILES) {
            if (Files.isRegularFile(root.resolve(file))) {
                documents.add(root.resolve(file));
            }
        }
        Path developerGuides = root.resolve("docs/developer");
        for (Path guide : list(developerGuides)) {
            if (guide.getFileName().toString().endsWith(".md")) {
                documents.add(guide);
            }
        }
        assertTrue(documents.size() > 5, "too few current documents scanned: the rule would pass on nothing");

        Set<String> targets = new TreeSet<>();
        for (Path file : list(root.resolve("scripts"))) {
            Matcher matcher = VALIDATOR_FILE.matcher(file.getFileName().toString());
            if (matcher.matches()) {
                targets.add(matcher.group(1));
            }
        }

        List<String> offenders = new ArrayList<>();
        for (Path document : documents) {
            String[] lines = Files.readString(document).split("\\R");
            for (int index = 0; index < lines.length; index++) {
                String where = root.relativize(document).toString().replace('\\', '/') + ":" + (index + 1);
                if (REMOVED_WRAPPER.matcher(lines[index]).find()) {
                    offenders.add(where + " names a validate-<target>.cmd wrapper, which does not exist");
                }
                Matcher dispatched = DISPATCHER_TARGET.matcher(lines[index]);
                while (dispatched.find()) {
                    if (!targets.contains(dispatched.group(1))) {
                        offenders.add(where + " runs scripts\\validate.cmd " + dispatched.group(1)
                                + ", which is not a target");
                    }
                }
            }
        }
        assertTrue(offenders.isEmpty(),
                () -> "current documentation must name a command that resolves: " + offenders);
    }

    /**
     * A dated record keeps the command of its date, so it may go on citing a root wrapper that was removed. What it may
     * not do is leave the reader with nothing else: the record itself says which command replaced the wrapper, or, when
     * the validator is gone too, where its code can still be read. That answer sits in a note dated the day it was
     * written, before the first section of the record, so that the reader meets it before the obsolete command and knows
     * when it was true; a note further down, or one without a date, does not count. The ADRs are dated records too.
     */
    @Test
    void everyDatedRecordCitingARemovedWrapperSaysWhatReplacedIt() throws IOException {
        Path root = RepositoryRoot.locate();
        Set<String> targets = new TreeSet<>();
        for (Path file : list(root.resolve("scripts"))) {
            Matcher matcher = VALIDATOR_FILE.matcher(file.getFileName().toString());
            if (matcher.matches()) {
                targets.add(matcher.group(1));
            }
        }

        List<String> offenders = new ArrayList<>();
        int citingRecords = 0;
        for (String folder : List.of("docs/project/roadmap", "docs/project/validation", "docs/architecture/adr")) {
            for (Path record : list(root.resolve(folder))) {
                if (!record.getFileName().toString().endsWith(".md")) {
                    continue;
                }
                String text = Files.readString(record);
                Set<String> cited = new TreeSet<>();
                Matcher wrapper = CITED_WRAPPER.matcher(text);
                while (wrapper.find()) {
                    cited.add(wrapper.group(1));
                }
                if (cited.isEmpty()) {
                    continue;
                }
                citingRecords++;
                String where = root.relativize(record).toString().replace('\\', '/');
                String note = datedHeadNote(text);
                if (note.isEmpty()) {
                    offenders.add(where + " cites a removed wrapper without a dated note (> Note du JJ/MM/AAAA) before its"
                            + " first section");
                    continue;
                }
                for (String target : cited) {
                    if (targets.contains(target)) {
                        if (!note.contains("scripts\\validate.cmd " + target)) {
                            offenders.add(where + " cites validate-" + target
                                    + ".cmd without naming scripts\\validate.cmd " + target);
                        }
                    } else if (!Pattern.compile("git show [0-9a-f]{7,40}:scripts/validate-" + target + "[.]ps1")
                            .matcher(note).find()) {
                        offenders.add(where + " cites validate-" + target
                                + ".cmd, whose validator was removed, without the git show command that recovers it");
                    }
                }
            }
        }
        assertTrue(citingRecords > 0, "no dated record cites a removed wrapper: the rule would pass on nothing");
        assertTrue(offenders.isEmpty(),
                () -> "a dated record that cites a removed wrapper must say what replaced it: " + offenders);
    }

    /**
     * The dated notes that open a record: every blockquote paragraph that starts with {@code > Note du JJ/MM/AAAA} and
     * stands before the first {@code ## } section, joined. Empty when there is none.
     */
    private static String datedHeadNote(String text) {
        Matcher section = FIRST_SECTION.matcher(text);
        String head = section.find() ? text.substring(0, section.start()) : text;
        StringBuilder note = new StringBuilder();
        boolean inNote = false;
        for (String line : head.split("\\R")) {
            if (DATED_NOTE.matcher(line).find()) {
                inNote = true;
            } else if (!line.startsWith(">")) {
                inNote = false;
            }
            if (inNote) {
                note.append(line).append('\n');
            }
        }
        return note.toString();
    }

    private static boolean isSelected(String simpleName, List<Pattern> moduleIncludes) {
        if (!moduleIncludes.isEmpty()) {
            return moduleIncludes.stream().anyMatch(include -> include.matcher(simpleName).matches());
        }
        return SUREFIRE_DEFAULT_NAME.matcher(simpleName).matches();
    }

    /** The class-name patterns of the {@code <include>} entries of a module POM, which replace Surefire's defaults. */
    private static List<Pattern> surefireIncludes(Path pom) throws IOException {
        List<Pattern> includes = new ArrayList<>();
        if (!Files.isRegularFile(pom)) {
            return includes;
        }
        Matcher plugin = SUREFIRE_PLUGIN.matcher(Files.readString(pom));
        while (plugin.find()) {
            Matcher matcher = SUREFIRE_INCLUDE.matcher(plugin.group(1));
            while (matcher.find()) {
                String glob = matcher.group(1).trim();
                String lastSegment = glob.substring(glob.lastIndexOf('/') + 1).replaceFirst("\\.java$", "");
                includes.add(Pattern.compile(Pattern.quote(lastSegment).replace("*", "\\E.*\\Q")));
            }
        }
        return includes;
    }

    private static List<Path> validators(Path root, String extension) throws IOException {
        List<Path> result = new ArrayList<>();
        for (Path file : list(root.resolve("scripts"))) {
            Matcher matcher = VALIDATOR_FILE.matcher(file.getFileName().toString());
            if (matcher.matches() && matcher.group(2).equals(extension)) {
                result.add(file);
            }
        }
        return result;
    }

    private static List<Path> namingValidators(List<Path> validators, Pattern name) throws IOException {
        List<Path> result = new ArrayList<>();
        for (Path validator : validators) {
            if (name.matcher(executableText(validator)).find()) {
                result.add(validator);
            }
        }
        return result;
    }

    /** A validator named as a file, so that {@code validate-m2.ps1} is not found inside {@code validate-m28.ps1}. */
    private static Pattern fileNamePattern(String fileName) {
        return Pattern.compile("(?<![A-Za-z0-9_-])" + Pattern.quote(fileName) + "(?![A-Za-z0-9_-])");
    }

    private static String workflowsExecutableText(Path root) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Path workflow : list(root.resolve(".github/workflows"))) {
            if (workflow.getFileName().toString().endsWith(".yml")) {
                text.append(executableText(workflow)).append('\n');
            }
        }
        return text.toString();
    }

    private static String nightlyExecutableText(Path root) throws IOException {
        return executableText(root.resolve(".github/workflows/nightly.yml"));
    }

    /**
     * One job of a workflow, from its key to the next key at the same indentation. Found by name, so that neither the
     * order of the jobs nor the name of a neighbour decides what is read.
     */
    private static String jobText(String workflow, String job) {
        Matcher start = Pattern.compile("(?m)^  " + Pattern.quote(job) + ":\\s*$").matcher(workflow);
        assertTrue(start.find(), () -> "the workflow must declare the job " + job);
        Matcher next = Pattern.compile("(?m)^  [A-Za-z0-9_-]+:\\s*$").matcher(workflow);
        int end = next.find(start.end()) ? next.start() : workflow.length();
        return workflow.substring(start.start(), end);
    }

    /** The file without its comments: whole-line {@code #} comments and trailing ones preceded by whitespace. */
    private static String executableText(Path file) throws IOException {
        StringBuilder text = new StringBuilder();
        for (String line : Files.readString(file).split("\\R", -1)) {
            if (line.stripLeading().startsWith("#")) {
                continue;
            }
            text.append(line.replaceFirst("\\s#.*$", "")).append('\n');
        }
        return text.toString();
    }

    private static List<String> declaredModules(Path root) throws IOException {
        String pom = Files.readString(root.resolve("pom.xml"));
        Matcher block = Pattern.compile("<modules>(.*?)</modules>", Pattern.DOTALL).matcher(pom);
        assertTrue(block.find(), "root POM declares no modules");
        List<String> modules = new ArrayList<>();
        Matcher module = Pattern.compile("<module>([^<]+)</module>").matcher(block.group(1));
        while (module.find()) {
            modules.add(module.group(1).trim());
        }
        assertEquals(modules.size(), new TreeSet<>(modules).size(), "a module is declared twice");
        return modules;
    }

    private static List<Path> list(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.sorted().toList();
        }
    }
}
