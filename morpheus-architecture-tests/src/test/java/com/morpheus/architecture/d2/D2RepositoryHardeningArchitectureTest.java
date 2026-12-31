package com.morpheus.architecture.d2;

import com.morpheus.architecture.ProductionSources;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.RepositoryTree;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class D2RepositoryHardeningArchitectureTest {

    private static final Pattern CHECKOUT_NODE24 = Pattern.compile(
            "(?m)^\\s*(?:-\\s*)?uses: actions/checkout@[0-9a-f]{40} # v(?:[6-9]|[1-9][0-9])(?:\\.[0-9]+){0,2}\\s*$");
    private static final Pattern SETUP_JAVA_NODE24 = Pattern.compile(
            "(?m)^\\s*(?:-\\s*)?uses: actions/setup-java@[0-9a-f]{40} # v(?:[5-9]|[1-9][0-9])(?:\\.[0-9]+){0,2}\\s*$");
    private static final Pattern UPLOAD_ARTIFACT_NODE24 = Pattern.compile(
            "(?m)^\\s*(?:-\\s*)?uses: actions/upload-artifact@[0-9a-f]{40} # v(?:[6-9]|[1-9][0-9])(?:\\.[0-9]+){0,2}\\s*$");
    private static final Pattern CACHE_NODE24 = Pattern.compile(
            "(?m)^\\s*(?:-\\s*)?uses: actions/cache/(?:restore|save)@[0-9a-f]{40} # v(?:[6-9]|[1-9][0-9])(?:\\.[0-9]+){0,2}\\s*$");
    /**
     * Matches a {@code pull_request} trigger key, not the words. A workflow explains in prose why it has no such
     * trigger, so a substring search finds its own documentation and reports a violation that is not there.
     */
    private static final Pattern WORKFLOW_PULL_REQUEST_TRIGGER =
            Pattern.compile("(?m)^\\s*pull_request(?:_target)?:\\s*$");
    private static final Pattern DEVELOP_BRANCH_WORD = Pattern.compile("\\bdevelop\\b");
    private static final Pattern VALIDATOR_SCRIPT = Pattern.compile("validate-[a-z0-9-]+\\.(?:ps1|sh)");
    private static final Pattern CODEQL_V4 = Pattern.compile(
            "(?m)^\\s*(?:-\\s*)?uses: github/codeql-action/(?:init|analyze)@[0-9a-f]{40} # v4(?:\\.[0-9]+){1,2}\\s*$");
    private static final Pattern WORKFLOW_FILE = Pattern.compile(".+\\.ya?ml");
    private static final Pattern HISTORICAL_PREFLIGHT =
            Pattern.compile("m(?:9|1[0-2])-(?:validation|preflight)\\.ya?ml");
    private static final String DEPRECATED_SETUP_JAVA_V4 = "cf277c60eb25467037889841efdb72551f06f6c3";

    @Test
    void dependencyAndQualityBaselineIsPinned() throws IOException {
        String pom = Files.readString(RepositoryRoot.locate().resolve("pom.xml"));
        assertTrue(pom.contains("<jackson.version>3.3.1</jackson.version>"));
        assertTrue(pom.contains("<sqlite-jdbc.version>3.55.0.0</sqlite-jdbc.version>"));
        assertTrue(pom.contains("<mcp-sdk.version>2.2.1</mcp-sdk.version>"));
        assertTrue(pom.contains("<dependency-check.maven.plugin.version>13.1.0</dependency-check.maven.plugin.version>"));
        assertTrue(pom.contains("<failOnWarning>true</failOnWarning>"));
        assertTrue(pom.contains("<id>d2-security</id>"));
        assertTrue(pom.contains("<failBuildOnCVSS>7.0</failBuildOnCVSS>"));
    }

    /**
     * A version written in a module POM wins over the root {@code <dependencyManagement>} and
     * {@code <pluginManagement>} without a word. The only versions a module states are its parent's, which is the
     * product version, and {@code ${project.version}} for a sibling module of the reactor.
     */
    @Test
    void noModulePomStatesAVersionTheRootPomShouldDecide() throws IOException {
        List<String> modules = new ArrayList<>();
        Matcher module = Pattern.compile("<module>([^<]+)</module>")
                .matcher(Files.readString(RepositoryRoot.locate().resolve("pom.xml")));
        while (module.find()) {
            modules.add(module.group(1).trim());
        }
        assertFalse(modules.isEmpty(), "the root POM declares no module: the rule would pass on nothing");

        List<String> offenders = new ArrayList<>();
        for (String name : modules) {
            offenders.addAll(versionsStatedBy(name + "/pom.xml",
                    Files.readString(RepositoryRoot.locate().resolve(name).resolve("pom.xml"))));
        }
        assertTrue(offenders.isEmpty(),
                () -> "a module POM must leave every dependency and plugin version to the root POM "
                        + "(the <parent> version and ${project.version} are the two accepted forms): " + offenders);
    }

    @Test
    void theModuleVersionRuleSeesALiteralAndAPropertyButNeitherACommentNorTheParent() {
        String pom = """
                <project>
                    <parent>
                        <artifactId>morpheus-engine</artifactId>
                        <version>1.0.0</version>
                    </parent>
                    <dependencies>
                        <dependency><artifactId>sibling</artifactId><version>${project.version}</version></dependency>
                        <!-- <version>9.9.9</version> -->
                        <dependency>
                            <artifactId>literal</artifactId>
                            <version>1.0.4</version>
                        </dependency>
                        <dependency><artifactId>property</artifactId><version>${some.version}</version></dependency>
                    </dependencies>
                </project>
                """;
        assertEquals(
                List.of("module/pom.xml:11 <version>1.0.4</version>",
                        "module/pom.xml:13 <version>${some.version}</version>"),
                versionsStatedBy("module/pom.xml", pom));
    }

    private static List<String> versionsStatedBy(String file, String pom) {
        StringBuilder blanked = new StringBuilder(pom);
        for (Pattern ignored : List.of(
                Pattern.compile("<!--.*?-->", Pattern.DOTALL),
                Pattern.compile("<parent>.*?</parent>", Pattern.DOTALL))) {
            Matcher matcher = ignored.matcher(blanked);
            while (matcher.find()) {
                for (int index = matcher.start(); index < matcher.end(); index++) {
                    if (blanked.charAt(index) != '\n' && blanked.charAt(index) != '\r') {
                        blanked.setCharAt(index, ' ');
                    }
                }
            }
        }
        List<String> stated = new ArrayList<>();
        String[] lines = blanked.toString().split("\\R", -1);
        Pattern version = Pattern.compile("<version>\\s*([^<]*?)\\s*</version>");
        for (int index = 0; index < lines.length; index++) {
            Matcher matcher = version.matcher(lines[index]);
            while (matcher.find()) {
                if (!matcher.group(1).equals("${project.version}")) {
                    stated.add(file + ":" + (index + 1) + " " + matcher.group());
                }
            }
        }
        return stated;
    }

    @Test
    void activeMcpDocumentationMatchesPinnedSdkVersion() throws IOException {
        String mcp = Files.readString(RepositoryRoot.locate().resolve("docs/developer/MCP.md"));
        assertTrue(mcp.contains("Java MCP SDK 2.2.1"));
        assertFalse(mcp.contains("Java MCP SDK 2.0.0"));
    }

    @Test
    void coverageRatchetCannotSilentlyReturnToTheD2Floor() throws IOException {
        Path root = RepositoryRoot.locate();
        Properties ratchets = m21Ratchets(root);
        // Both scales, because a floor that only one of them respects leaves the other free to return to it.
        for (String key : List.of("perModuleLineCoverageMinimum", "aggregateLineCoverageMinimum")) {
            assertTrue(Double.parseDouble(ratchets.getProperty(key)) > 0.40d,
                    () -> "M21 line ratchet " + key + " must remain stricter than the D2 floor");
        }
        for (String key : List.of("perModuleBranchCoverageMinimum", "aggregateBranchCoverageMinimum")) {
            assertTrue(Double.parseDouble(ratchets.getProperty(key)) > 0.35d,
                    () -> "M21 branch ratchet " + key + " must remain stricter than the D2 floor");
        }

        String coverage = Files.readString(root.resolve(
                "morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/CoverageQualityGateTest.java"));
        String aggregate = Files.readString(root.resolve(
                "morpheus-coverage-report/src/test/java/com/morpheus/coverage/AggregateCoverageGateTest.java"));
        for (String gate : List.of(coverage, aggregate)) {
            assertTrue(gate.contains("config/m21-quality-ratchets.properties"),
                    "each M21 coverage gate must consume the centralized ratchet configuration");
            assertFalse(gate.contains("LINE_RATCHET = 0.40d"));
            assertFalse(gate.contains("BRANCH_RATCHET = 0.35d"));
        }
    }

    @Test
    void durableM21ScriptsKeepQualifiedPresenceAndCoverageRatchets() throws IOException {
        Path root = RepositoryRoot.locate();
        Properties ratchets = m21Ratchets(root);
        assertTrue(Integer.parseInt(ratchets.getProperty("testsMinimum")) >= 860);
        assertTrue(Integer.parseInt(ratchets.getProperty("generatedTestsMinimum")) >= 1);
        assertTrue(Integer.parseInt(ratchets.getProperty("architectureTestsMinimum")) >= 265);
        assertTrue(Double.parseDouble(ratchets.getProperty("perModuleLineCoverageMinimum")) >= 0.510d);
        assertTrue(Double.parseDouble(ratchets.getProperty("perModuleBranchCoverageMinimum")) >= 0.435d);
        assertTrue(Double.parseDouble(ratchets.getProperty("aggregateLineCoverageMinimum")) >= 0.510d);
        assertTrue(Double.parseDouble(ratchets.getProperty("aggregateBranchCoverageMinimum")) >= 0.435d);

        String linux = Files.readString(root.resolve("scripts/validate-m21.sh"));
        String windows = Files.readString(root.resolve("scripts/validate-m21.ps1"));
        assertTrue(linux.contains("config/m21-quality-ratchets.properties"));
        assertTrue(windows.contains("config\\m21-quality-ratchets.properties"));
        assertTrue(linux.contains("1.2.6"));
        assertTrue(windows.contains("1.2.6"));
    }

    /**
     * D2 reads its presence minimums from the living ratchet file; it keeps no copy of them.
     *
     * <p>It used to compare the Surefire totals with literals of its own, so it passed a repository that had lost
     * most of its tests, and the test that pinned those literals asserted {@code script.contains("820")} -- which
     * {@code "3820"} also satisfies, so it distinguished neither the stale script nor a correct update. The rule is
     * stated on the operation instead of on a value: no comparison of an observed count has an integer literal for its
     * right operand, whatever digits it ends with. It also requires that such a comparison exists at all (a rule that
     * matches nothing passes too), that the properties path and both keys are named in the script, and it keeps the
     * assertion the replaced method also carried, the product version, since no other test pins it in these scripts.
     * The two absolute coverage floors are not covered here: they are floors by decision, named as such.</p>
     */
    @Test
    void d2ScriptsReadThePresenceMinimumsFromTheLivingRatchetsAndKeepTheProductVersion() throws IOException {
        Path root = RepositoryRoot.locate();
        Pattern shellComparison = Pattern.compile("\\(\\(\\s*(ARCH_TESTS|WRITTEN|GENERATED)\\s*<\\s*([^\\s)]+)\\s*\\)\\)");
        Pattern windowsComparison = Pattern.compile(
                "\\$(architectureTests|writtenTests|generatedTests)\\s+-lt\\s+([^\\s)]+)");
        Map<String, String> scripts = Map.of(
                "scripts/validate-d2.sh", "config/m21-quality-ratchets.properties",
                "scripts/validate-d2.ps1", "config\\m21-quality-ratchets.properties");
        for (Map.Entry<String, String> entry : scripts.entrySet()) {
            String script = Files.readString(root.resolve(entry.getKey()));
            Pattern comparison = entry.getKey().endsWith(".sh") ? shellComparison : windowsComparison;
            Matcher matcher = comparison.matcher(script);
            List<String> operands = new ArrayList<>();
            while (matcher.find()) {
                operands.add(matcher.group(2));
            }
            assertEquals(3, operands.size(), () -> entry.getKey()
                    + " must compare the written count, the generated count and the architecture count, once each");
            for (String operand : operands) {
                assertFalse(operand.matches("[0-9][0-9._]*"),
                        () -> entry.getKey() + " compares an observed count with the literal " + operand
                                + "; the minimum must be read from the ratchet file");
            }
            assertTrue(script.contains(entry.getValue()), () -> entry.getKey() + " must name " + entry.getValue());
            assertTrue(Pattern.compile("\\btestsMinimum\\b").matcher(script).find(),
                    () -> entry.getKey() + " must read the testsMinimum key");
            assertTrue(Pattern.compile("\\bgeneratedTestsMinimum\\b").matcher(script).find(),
                    () -> entry.getKey() + " must read the generatedTestsMinimum key");
            assertTrue(Pattern.compile("\\barchitectureTestsMinimum\\b").matcher(script).find(),
                    () -> entry.getKey() + " must read the architectureTestsMinimum key");
            assertTrue(script.contains("1.2.6"), () -> entry.getKey() + " must still name the product version");
        }
    }

    @Test
    void activeWorkflowsUsePinnedNode24GenerationActions() throws IOException {
        Path root = RepositoryRoot.locate();
        for (String workflow : List.of("ci.yml", "security.yml", "codeql.yml", "nightly.yml", "nightly-retry.yml",
                "published-installer-trial.yml")) {
            String text = Files.readString(root.resolve(".github/workflows").resolve(workflow));
            assertPinnedNode24(text, CHECKOUT_NODE24, "checkout", workflow);
        }
        // The two others set up no Java; the guard on every workflow, below, would hold the pin of one they gained.
        for (String workflow : List.of("ci.yml", "security.yml", "codeql.yml", "nightly.yml")) {
            String text = Files.readString(root.resolve(".github/workflows").resolve(workflow));
            assertPinnedNode24(text, SETUP_JAVA_NODE24, "setup-java", workflow);
        }
        for (String workflow : List.of("ci.yml", "security.yml", "nightly.yml", "published-installer-trial.yml")) {
            String text = Files.readString(root.resolve(".github/workflows").resolve(workflow));
            assertPinnedNode24(text, UPLOAD_ARTIFACT_NODE24, "upload-artifact", workflow);
        }
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));
        assertTrue(CACHE_NODE24.matcher(security).results().count() >= 2,
                "security.yml must pin Node 24 cache restore/save actions by immutable SHA");
        assertFalse(security.contains("uses: actions/cache/restore@v"));
        assertFalse(security.contains("uses: actions/cache/save@v"));

        String codeql = Files.readString(root.resolve(".github/workflows/codeql.yml"));
        assertTrue(CODEQL_V4.matcher(codeql).results().count() >= 2,
                "codeql.yml must pin CodeQL init/analyze actions by immutable SHA");
        assertFalse(codeql.contains("uses: github/codeql-action/init@v"));
        assertFalse(codeql.contains("uses: github/codeql-action/analyze@v"));
        // CodeQL refuses an analyze step running another version than init ("Loaded a configuration file for
        // version '4.38.0', but running version '4.37.9'"), so the two pins move together or the job fails.
        assertEquals(1L, Pattern.compile("uses: github/codeql-action/(?:init|analyze)@([0-9a-f]{40}) # (v[0-9.]+)")
                        .matcher(codeql).results()
                        .map(pin -> pin.group(1) + " " + pin.group(2))
                        .distinct()
                        .count(),
                "codeql.yml must pin init and analyze to the same CodeQL action commit");
        assertTrue(Files.readString(root.resolve(".github/dependabot.yml")).contains("- \"github/codeql-action*\""),
                "dependabot must bump the CodeQL action components in one group, or each bump fails on its own");
    }

    /**
     * The macOS lane is observed, never claimed as supported, and now runs on a bounded cadence.
     *
     * <p>This contract used to read {@code ci.yml}, because that is where the lane lived. It moved to
     * {@code nightly.yml} and this test moved with it: the finding it reports is a property of the platform and
     * of the MORPHEUS symlink invariant, not of the change under review, so RT-08 reported the same result on
     * every pull request and reproducing it several hundred times a month bought no information. Every guarantee
     * the previous version asserted is asserted here unchanged -- advisory, no distribution artifacts, the
     * reactor outcome published rather than swallowed, RT-08 named, and the documentation still refusing to call
     * macOS supported. Only the cadence changed, so this test additionally pins the cadence itself: the lane must
     * be reachable from a bounded schedule and must not be reachable from a pull request, which is the property
     * that would silently regress if someone later "restored" the lane to ci.yml.</p>
     */
    @Test
    void theMacosLaneStaysAdvisoryAndClaimsNoSupport() throws IOException {
        Path root = RepositoryRoot.locate();
        String nightly = Files.readString(root.resolve(".github/workflows/nightly.yml"));

        assertTrue(nightly.contains("runs-on: macos-latest"),
                "the nightly workflow must observe macOS at least at smoke level");
        assertTrue(nightly.contains("continue-on-error: true"),
                "an unqualified platform must not gate anything");
        assertFalse(nightly.contains("jpackage") && nightly.contains("macos"),
                "the macOS lane must not produce distribution artifacts");
        assertTrue(nightly.contains("id: reactor"), "the macOS reactor step must be identifiable");
        assertTrue(nightly.contains("Reactor outcome on macOS: ${{ steps.reactor.outcome }}"),
                "the macOS lane must publish the reactor outcome rather than swallow it");
        assertTrue(nightly.contains("RT-08 open, no support claimed"),
                "a failing macOS reactor must be surfaced as a warning naming the open risk");

        assertTrue(nightly.contains("schedule:") && nightly.contains("- cron: "),
                "the macOS observation must run on a bounded cadence rather than on demand only, or nobody "
                        + "will ever see it");
        assertFalse(WORKFLOW_PULL_REQUEST_TRIGGER.matcher(nightly).find(),
                "the macOS lane must not be reachable from a pull request: its finding does not change between "
                        + "one pull request and the next, and a permanently failing advisory lane in the checks "
                        + "list teaches people to ignore CI");

        String ci = Files.readString(root.resolve(".github/workflows/ci.yml"));
        assertFalse(ci.contains("macos"),
                "the macOS lane must not come back to the per-pull-request workflow");

        String qualityScenarios = Files.readString(root.resolve("docs/architecture/quality/scenarios.md"));
        String architecture = Files.readString(root.resolve("docs/architecture/arc42/10-exigences-qualite.md"));
        assertTrue(qualityScenarios.contains("non supporté"),
                "the quality scenario must keep saying macOS is not supported");
        assertTrue(qualityScenarios.contains("RT-08 ouvert"),
                "observing macOS does not close RT-08");
        assertTrue(architecture.contains("Observation n'est pas qualification"),
                "arc42 must keep separating observation from qualification");
    }

    /**
     * No workflow may pin a pre-Node 24 checkout or setup-java, and the four historical preflights stay removed.
     *
     * <p>This replaces a test that read m10, m11 and m12 by name to keep a deprecated setup-java out of workflows
     * nobody ran. Those three and m9-validation.yml were removed on 11/09/2026 (DT-14): they ran
     * {@code mvnw clean test}, which does not package the reference plugin JAR ProviderPluginPlatformContractTest
     * loads from {@code target/}, so they could no longer pass on the current tree, and no M9-M12 tag exists to
     * replay them on the tree they were written for. The intention outlives the files and is widened rather than
     * dropped: every workflow in the directory is held to it, including one added tomorrow that nobody remembers
     * to list, and the historical names are refused so that a restored copy cannot come back unnoticed.</p>
     */
    @Test
    void everyWorkflowAvoidsDeprecatedActionGenerationsAndTheHistoricalPreflightsStayRemoved() throws IOException {
        Path root = RepositoryRoot.locate().resolve(".github/workflows");
        assertFalse(workflowFiles(root).isEmpty(), "no workflow found under .github/workflows");
        List<String> violations = deprecatedWorkflowViolations(root);
        assertTrue(violations.isEmpty(), () -> "workflows must pin every checkout and setup-java to the Node 24 "
                + "generation, and the historical preflights removed with DT-14 cannot pass on the current tree while "
                + "ci.yml already runs clean verify exact-head on Linux and Windows:" + System.lineSeparator()
                + String.join(System.lineSeparator(), violations));
    }

    /**
     * The guard above was broken on the real tree before it was accepted, four times (commit {@code 12142aee},
     * 11/09/2026), and that proof lived in a commit message. This replays the refusal on every build, through the same
     * method, over a directory built to violate it.
     *
     * <p>The partial pin is the case the guard exists for: {@code partial.yml} carries one conforming setup-java, so a
     * single match -- what the replaced test asked for -- accepted it.</p>
     */
    @Test
    void theWorkflowGuardRefusesARestoredPreflightADeprecatedPinAndAPartialPin(@TempDir Path workflows)
            throws IOException {
        String current = "      - uses: actions/setup-java@" + "b".repeat(40) + " # v5.0.0\n";
        String deprecated = "      - uses: actions/setup-java@" + DEPRECATED_SETUP_JAVA_V4 + " # v4.7.1\n";
        Files.writeString(workflows.resolve("m11-preflight.yml"), "jobs:\n  build:\n    steps:\n" + current);
        Files.writeString(workflows.resolve("deprecated.yml"), "jobs:\n  build:\n    steps:\n" + deprecated);
        Files.writeString(workflows.resolve("partial.yml"),
                "jobs:\n  linux:\n    steps:\n" + current + "  windows:\n    steps:\n" + deprecated.replace(
                        DEPRECATED_SETUP_JAVA_V4, "c".repeat(40)));
        Files.writeString(workflows.resolve("conforming.yml"), """
                jobs:
                  build:
                    steps:
                      - uses: actions/checkout@%s # v6.0.1
                """.formatted("a".repeat(40)) + current);
        Files.writeString(workflows.resolve("notes.txt"), deprecated);

        assertTrue(SETUP_JAVA_NODE24.matcher(Files.readString(workflows.resolve("partial.yml"))).find(),
                "partial.yml must hold one conforming pin, or it does not exercise the partial case");
        assertEquals(List.of(
                        "deprecated.yml: 1 of 1 actions/setup-java use(s) not pinned to the Node 24 generation",
                        "deprecated.yml: pins the deprecated setup-java v4 commit",
                        "m11-preflight.yml: historical preflight removed with DT-14",
                        "partial.yml: 1 of 2 actions/setup-java use(s) not pinned to the Node 24 generation"),
                deprecatedWorkflowViolations(workflows),
                "each violation must be named by its workflow; conforming.yml and a non-workflow file pass");
    }

    private static List<String> deprecatedWorkflowViolations(Path workflowsDirectory) throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path workflow : workflowFiles(workflowsDirectory)) {
            String name = workflow.getFileName().toString();
            if (HISTORICAL_PREFLIGHT.matcher(name).matches()) {
                violations.add(name + ": historical preflight removed with DT-14");
            }
            String text = Files.readString(workflow);
            unpinnedUses(text, CHECKOUT_NODE24, "checkout", name).ifPresent(violations::add);
            unpinnedUses(text, SETUP_JAVA_NODE24, "setup-java", name).ifPresent(violations::add);
            if (text.contains(DEPRECATED_SETUP_JAVA_V4)) {
                violations.add(name + ": pins the deprecated setup-java v4 commit");
            }
        }
        return violations;
    }

    private static List<Path> workflowFiles(Path workflowsDirectory) throws IOException {
        try (var files = Files.list(workflowsDirectory)) {
            return files.filter(path -> WORKFLOW_FILE.matcher(path.getFileName().toString()).matches())
                    .sorted()
                    .toList();
        }
    }

    /**
     * Every use, not one: a workflow that pins a current setup-java in one job and a deprecated one in another
     * satisfies a single match, which is all {@link #assertPinnedNode24} asks for.
     */
    private static Optional<String> unpinnedUses(String workflow, Pattern pattern, String action, String file) {
        long uses = workflow.lines().filter(line -> line.contains("uses: actions/" + action + "@")).count();
        long pinned = pattern.matcher(workflow).results().count();
        return uses == pinned
                ? Optional.empty()
                : Optional.of(file + ": " + (uses - pinned) + " of " + uses + " actions/" + action
                        + " use(s) not pinned to the Node 24 generation");
    }

    @Test
    void dependencySecurityGateCoversMainAndDependabotUpdatesWithoutPrUpdatesOrCacheWrites() throws IOException {
        Path root = RepositoryRoot.locate();
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));
        String dependabot = Files.readString(root.resolve(".github/dependabot.yml"));

        assertTrue(security.contains("branches: [main]"),
                "main is the only long-lived branch: the security scan filters it alone");
        assertTrue(security.contains("timeout-minutes: 90"));
        assertTrue(security.contains("dependency-check-maven:13.1.0:update-only"));
        assertTrue(security.contains("dependency-check-maven:13.1.0:aggregate"));
        assertTrue(security.contains("-DautoUpdate=false"));
        assertTrue(security.contains("target/dependency-check-data"));
        // Same intention as the v13/v12 namespace assertions this replaces -- a trusted cache must never be
        // reused by an analyzer that cannot read it -- retargeted onto the property that actually decides it.
        // The plugin version never did: 12.2.2 and 13.0.0 both declare data.version 5.6 with byte-identical
        // DDL, so the namespace was strict where it did not need to be, and the v12 restore-key added for the
        // rollout would have been permissive where it must not be. The schema version decides it exactly, and
        // leaves nothing to fall back to. DependencyCheckWorkflowContractTest carries the full argument.
        assertTrue(security.contains("dependency-check-schema${{ env.DEPENDENCY_CHECK_SCHEMA_VERSION }}-trusted-"
                        + "${{ runner.os }}-"),
                "the trusted cache must be namespaced by the H2 schema version, so it is reused exactly when "
                        + "the running analyzer can read it");
        assertFalse(security.contains("dependency-check-v12-trusted-${{ runner.os }}-"),
                "the v13 rollout migration is over: a restore-key that crosses schema namespaces must not "
                        + "outlive it");
        assertFalse(security.contains("dependency-check-v12-${{ runner.os }}-32587778460"));
        assertFalse(security.contains("dependency-check-v12-${{ runner.os }}-32690353897"));
        assertTrue(security.contains("Verify restored Dependency-Check database freshness"));
        assertTrue(security.contains("if: github.event_name == 'pull_request'"));
        assertTrue(security.contains("DEPENDENCY_CHECK_MAX_CACHE_AGE_HOURS: '72'"));
        assertTrue(security.contains("max_age_seconds=\"$((DEPENDENCY_CHECK_MAX_CACHE_AGE_HOURS * 60 * 60))\""));
        assertTrue(security.contains("- cron: '17 4 * * *'"));
        assertFalse(security.contains("- cron: '17 4 * * 1'"));
        assertTrue(security.contains("No trusted Dependency-Check refresh could be established"),
                "a pull request handed a cache it cannot date must still refuse: freshness is now established "
                        + "from the sentinel a refresh wrote, so the refusal names the missing refresh rather "
                        + "than a missing file");
        assertTrue(security.contains("if: github.event_name != 'pull_request'"));
        assertTrue(security.contains("NVD_API_KEY: ${{ secrets.NVD_API_KEY }}"));
        assertTrue(security.contains("-DnvdApiKeyEnvironmentVariable=NVD_API_KEY"));
        assertFalse(security.contains("-DnvdApiKey=${NVD_API_KEY}"));
        assertFalse(security.contains("Update Dependency-Check vulnerability database (pull request, no secrets)"));
        assertFalse(security.contains("pull request, no secrets"));
        assertTrue(security.contains("Remove stale Dependency-Check update lock"));
        assertTrue(security.contains("odc.update.lock"));
        assertTrue(security.contains("rm -f -- \"${lock_file}\""));

        int restoreIndex = security.indexOf("- name: Restore Dependency-Check database");
        int freshnessIndex = security.indexOf("- name: Verify restored Dependency-Check database freshness");
        int staleLockIndex = security.indexOf("- name: Remove stale Dependency-Check update lock");
        int trustedUpdateIndex = security.indexOf("- name: Update Dependency-Check vulnerability database (trusted events)");
        int saveIndex = security.indexOf("- name: Save trusted Dependency-Check database");
        int scanIndex = security.indexOf("- name: Run OWASP Dependency-Check scan");
        assertTrue(restoreIndex >= 0 && freshnessIndex > restoreIndex && staleLockIndex > freshnessIndex
                        && trustedUpdateIndex > staleLockIndex,
                "trusted Dependency-Check preparation must verify freshness before scanning or updating");
        assertTrue(saveIndex > trustedUpdateIndex,
                "trusted cache save must follow the trusted Dependency-Check update");
        assertTrue(scanIndex > saveIndex, "aggregate scan must run after cache/update preparation");

        String trustedUpdateStep = security.substring(trustedUpdateIndex, saveIndex);
        assertTrue(trustedUpdateStep.contains("if: github.event_name != 'pull_request'"),
                "Dependency-Check database updates must be restricted to trusted events");
        assertTrue(trustedUpdateStep.contains("${{ secrets.NVD_API_KEY }}"),
                "trusted Dependency-Check updates must use the configured NVD API key when available");
        assertEveryUpdateOnlyIsInside(security, trustedUpdateIndex, saveIndex);

        String saveStep = security.substring(saveIndex, scanIndex);
        assertTrue(saveStep.contains("if: github.event_name != 'pull_request'"),
                "Dependency-Check cache writes must be restricted to trusted events");
        assertTrue(saveStep.contains("dependency-check-schema${{ env.DEPENDENCY_CHECK_SCHEMA_VERSION }}"
                        + "-trusted-${{ runner.os }}-${{ github.run_id }}"),
                "trusted events must publish the cache under the schema namespace the restore reads, so a save "
                        + "and a restore can never disagree about which databases are interchangeable");

        assertTrue(dependabot.contains("package-ecosystem: maven"));
        assertTrue(dependabot.contains("package-ecosystem: github-actions"));
        assertFalse(dependabot.contains("target-branch:"),
                "Dependabot opens its pull requests against the default branch, main");
    }

    /**
     * Every Dependency-Check update-only -- the API-key refresh and the data-feed refresh -- lies inside the
     * trusted-event update step: pull requests consume the trusted cache and never refresh it.
     */
    private static void assertEveryUpdateOnlyIsInside(String security, int stepStart, int stepEnd) {
        String goal = "dependency-check-maven:13.1.0:update-only";
        int count = 0;
        for (int at = security.indexOf(goal); at >= 0; at = security.indexOf(goal, at + 1)) {
            count++;
            assertTrue(at >= stepStart && at < stepEnd,
                    "every Dependency-Check update-only must remain inside the trusted-event update step: pull "
                            + "requests consume the trusted cache and never refresh it");
        }
        assertTrue(count >= 1, "the trusted-event update step must refresh the Dependency-Check database");
    }

    /**
     * What the build executes is scanned even though it is not what the build ships.
     *
     * <p>The product SBOM and the product scan exclude test scope deliberately: a JUnit artifact is never
     * installed on an operator's machine, and listing it as a product component would misdescribe the product.
     * That exclusion becomes a blind spot the moment it is the only view, because those artifacts still execute
     * on every machine that builds MORPHEUS. The second scan closes it, on the same CVSS threshold, reusing the
     * database the product scan already prepared so the coverage costs no extra NVD traffic.</p>
     */
    @Test
    void buildAndTestDependenciesAreScannedSeparatelyFromTheDistributedProduct() throws IOException {
        Path root = RepositoryRoot.locate();
        String pom = Files.readString(root.resolve("pom.xml"));
        String security = Files.readString(root.resolve(".github/workflows/security.yml"));

        assertTrue(pom.contains("<includeTestScope>false</includeTestScope>"),
                "the product SBOM must keep describing only what is distributed");
        assertTrue(pom.contains("<id>d2-security-tests</id>"));
        assertTrue(pom.contains("<skipTestScope>false</skipTestScope>"),
                "the build-time scan must look at exactly what the product scan skips");
        assertTrue(pom.contains("<outputDirectory>${project.build.directory}/d2-security-tests</outputDirectory>"));
        assertEquals(2, countOccurrences(pom, "<failBuildOnCVSS>7.0</failBuildOnCVSS>"),
                "both scans must fail closed on the same severity threshold");

        int productScan = security.indexOf("- name: Run OWASP Dependency-Check scan");
        int buildScan = security.indexOf("- name: Run OWASP Dependency-Check scan over build and test dependencies");
        assertTrue(productScan >= 0 && buildScan > productScan,
                "the build-time scan must reuse the database the product scan already prepared");

        String buildScanStep = security.substring(buildScan);
        assertTrue(buildScanStep.contains("-Pd2-security-tests"));
        assertTrue(buildScanStep.contains("-DautoUpdate=false"),
                "the second scan must not trigger a second NVD download");
        assertFalse(buildScanStep.contains("continue-on-error"),
                "a scan that cannot fail the build is not a gate");
        assertTrue(security.contains("target/d2-security-tests/**"),
                "the build-time scan must publish its evidence");
    }

    /**
     * {@code main} is the only long-lived branch, so no configuration that drives a pipeline or a validator names
     * another. The word boundary leaves {@code developer} and {@code docs/developer/} alone; dated records are not
     * read, since they describe what was true at their date.
     */
    @Test
    void noVersionedConfigurationNamesAnIntegrationBranchOtherThanMain() throws IOException {
        Path root = RepositoryRoot.locate();
        List<Path> configuration = new ArrayList<>(workflowFiles(root.resolve(".github/workflows")));
        configuration.add(root.resolve(".github/dependabot.yml"));
        configuration.add(root.resolve(".archgate/config.json"));
        try (var scripts = Files.list(root.resolve("scripts"))) {
            scripts.filter(path -> VALIDATOR_SCRIPT.matcher(path.getFileName().toString()).matches())
                    .sorted()
                    .forEach(configuration::add);
        }

        List<String> offenders = new ArrayList<>();
        for (Path file : configuration) {
            if (DEVELOP_BRANCH_WORD.matcher(Files.readString(file)).find()) {
                offenders.add(root.relativize(file).toString().replace('\\', '/'));
            }
        }
        assertTrue(offenders.isEmpty(),
                "main is the only long-lived branch; these files still name develop: " + offenders);
        assertFalse(Files.readString(root.resolve(".github/dependabot.yml")).contains("target-branch:"),
                "Dependabot targets the default branch, so no entry names a target branch");
    }

    private static int countOccurrences(String text, String needle) {
        return text.split(Pattern.quote(needle), -1).length - 1;
    }

    @Test
    void codeQlSastIsVersionedAndUsesExtendedJavaSecurityQueries() throws IOException {
        String codeql = Files.readString(RepositoryRoot.locate().resolve(".github/workflows/codeql.yml"));
        assertTrue(codeql.contains("branches: [main]"),
                "main is the only long-lived branch: CodeQL filters it alone");
        assertTrue(codeql.contains("security-events: write"));
        assertTrue(codeql.contains("languages: java-kotlin"));
        assertTrue(codeql.contains("build-mode: manual"));
        assertTrue(codeql.contains("queries: security-extended"));
        assertTrue(codeql.contains("./mvnw -DskipTests -Djacoco.skip=true clean package"));
    }

    @Test
    void untrustedJsonRemainsStrictAndDefaultTypingIsNotActivated() throws IOException {
        Path root = RepositoryRoot.locate();
        String server = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusHttpServer"));
        String requestDecoder = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusHttpRequestDecoder"));
        assertTrue(server.contains("MAX_REQUEST_BODY_BYTES = 65_536"));
        assertTrue(server.contains("private final MorpheusHttpRequestDecoder requestDecoder;"));
        assertTrue(requestDecoder.contains("FAIL_ON_UNKNOWN_PROPERTIES"));
        assertTrue(requestDecoder.contains("FAIL_ON_TRAILING_TOKENS"));
        assertTrue(requestDecoder.contains("HttpRequestBodyReader.read("),
                "the request decoder must read bodies through the shared bounded reader");
        assertTrue(Files.readString(ProductionSources.mainSource("morpheus-api", "HttpRequestBodyReader"))
                        .contains("TimedBoundedInputReader.read("),
                "the shared bounded reader must delegate to the deadline-aware primitive");
        assertTrue(Files.isRegularFile(ProductionSources.testSource("morpheus-api", "JacksonSecurityRegressionTest")));

        for (Path source : RepositoryTree.files(root).stream()
                .filter(path -> path.toString().endsWith(".java"))
                .filter(path -> path.toString().contains(
                        "src" + java.io.File.separator + "main" + java.io.File.separator + "java"))
                .toList()) {
            String text = Files.readString(source);
            assertFalse(text.contains("activateDefaultTyping("), "default typing activation forbidden: " + source);
            assertFalse(text.contains("enableDefaultTyping("), "default typing activation forbidden: " + source);
        }
    }

    @Test
    void requestBodyBoundariesAdmitJsonByExactMediaTypeNotByPrefix() throws IOException {
        Path api = RepositoryRoot.locate().resolve("morpheus-api/src/main/java");
        assertTrue(Files.isRegularFile(ProductionSources.mainSource("morpheus-api", "JsonMediaType")),
                "the shared exact JSON media-type parser must exist");

        assertTrue(ProductionSources.readMain("morpheus-api", "MorpheusHttpRequestDecoder").contains("JsonMediaType.isJson("),
                "the request decoder must admit JSON through the shared exact media-type parser");
        List<Path> routers;
        try (var files = Files.walk(api)) {
            routers = files.filter(path -> path.getFileName().toString().endsWith("HttpRoutes.java")).toList();
        }
        assertFalse(routers.isEmpty(), "no *HttpRoutes.java found under " + api);
        for (Path router : routers) {
            String content = Files.readString(router);
            assertFalse(content.contains("getRequestHeaders()") || content.contains("JsonMediaType"),
                    () -> router.getFileName() + " must leave Content-Type admission to MorpheusHttpRequestDecoder");
        }

        try (var files = Files.walk(api)) {
            for (Path source : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String text = Files.readString(source);
                assertFalse(text.contains("startsWith(\"application/json\")"),
                        () -> "Content-Type must not be admitted by prefix: " + source.getFileName());
            }
        }
    }

    @Test
    void governanceSurfacesDocumentACveCommandThatActuallyInvokesTheScan() throws IOException {
        Path root = RepositoryRoot.locate();
        String pom = Files.readString(root.resolve("pom.xml"));
        assertTrue(pom.contains("<id>d2-security</id>"), "the security profile must exist");

        List<String> surfaces = List.of(
                ".claude/commands/security-audit.md",
                ".claude/agents/security-reviewer.md",
                ".claude/rules/build.md");
        for (String surface : surfaces) {
            String content = Files.readString(root.resolve(surface));
            assertTrue(content.contains("org.owasp:dependency-check-maven:aggregate"),
                    () -> surface + " must document the goal invocation that actually runs the CVE scan");
            assertFalse(content.contains("verify -P d2-security"),
                    () -> surface + " documents a command that activates the profile without running the scan");
            assertFalse(content.contains("verify -Pd2-security"),
                    () -> surface + " documents a command that activates the profile without running the scan");
        }

        String security = Files.readString(root.resolve(".github/workflows/security.yml"));
        assertTrue(security.contains("dependency-check-maven:13.1.0:aggregate"),
                "CI must invoke the pinned aggregate goal explicitly");
    }

    @Test
    void d2IsLocalOnlyAndHasDualPlatformValidationArtifacts() {
        Path root = RepositoryRoot.locate();
        assertTrue(Files.isRegularFile(root.resolve("scripts/validate-d2.ps1")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/validate-d2.sh")));
        assertTrue(Files.isRegularFile(root.resolve("docs/project/roadmap/D2_EXECUTION.md")));
        assertTrue(Files.isRegularFile(root.resolve("docs/project/validation/VALIDATION_D2.md")));
    }

    private Properties m21Ratchets(Path root) throws IOException {
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(root.resolve("config/m21-quality-ratchets.properties"))) {
            properties.load(reader);
        }
        return properties;
    }

    private void assertPinnedNode24(String workflow, Pattern pattern, String action, String file) {
        assertTrue(pattern.matcher(workflow).find(),
                () -> file + " must pin actions/" + action + " to a 40-char SHA from the Node 24 generation or newer");
        assertFalse(workflow.contains("uses: actions/" + action + "@v"),
                () -> file + " must not use a mutable tag for actions/" + action);
    }
}
