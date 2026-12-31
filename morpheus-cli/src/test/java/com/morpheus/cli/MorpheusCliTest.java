package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.ProjectSyncState;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.command.CliLayout;
import com.morpheus.cli.launch.ApiLaunchOptions;
import com.morpheus.cli.launch.McpLaunchOptions;
import com.morpheus.cli.launch.RemoteApiLaunchOptions;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import com.morpheus.store.sqlite.adapter.SqliteTraceabilityStore;
import com.morpheus.store.sqlite.runtime.SqliteOperationRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusCliTest {
    /** The order of use: first steps, reading, analysis, governance, integrations, servers, then the process contract. */
    private static final List<String> HELP_SECTIONS = List.of(
            "Usage:",
            "Commands:",
            "Multi-provider composition:",
            "Acceptance criteria / verification:",
            "Constraint semantics / policy:",
            "Query DSL / saved views / reporting:",
            "Portfolio intelligence:",
            "Assisted reasoning (read-only):",
            "Policy packs / governance automation:",
            "Controlled lifecycle mutations (write, opt-in):",
            "JARVIS / orchestration contract (read-only):",
            "MINOS / external references:",
            "NEXUS / augmented context:",
            "Provider plugins (explicit only):",
            "Product integrity:",
            "MCP:",
            "API local:",
            "Team / remote server (opt-in):",
            "Environment overrides:",
            "Exit codes:");
    private static final Pattern MILESTONE = Pattern.compile("\\bM\\d+\\b");

    @TempDir
    Path tempDir;

    @Test
    void helpVersionPathsAndUsageHaveStableStreamsAndExitCodes() {
        Invocation help = invoke("help");
        assertEquals(0, help.exitCode());
        assertTrue(help.stdout().contains("Usage:"));
        assertTrue(help.stderr().isEmpty());

        Invocation version = invoke("--json", "version");
        assertEquals(0, version.exitCode());
        assertTrue(version.stdout().contains("\"version\""));
        assertTrue(version.stderr().isEmpty());

        Invocation paths = invoke("--data-dir", tempDir.resolve("data").toString(), "--json", "paths");
        assertEquals(0, paths.exitCode());
        assertTrue(paths.stdout().contains("morpheus.db"));
        assertTrue(paths.stdout().contains("\"configDirectory\""));

        Invocation invalid = invoke("--json", "does-not-exist");
        assertEquals(CliExitCode.USAGE.code(), invalid.exitCode());
        assertTrue(invalid.stdout().isEmpty());
        assertTrue(invalid.stderr().contains("\"exitCode\":2"));
        assertTrue(invalid.stderr().contains("USAGE"));
    }

    @Test
    void theHelpBranchWritesTheWholeHelpForEveryFormOfTheHelpRequest() {
        for (String[] args : new String[][] {{"help"}, {"--help"}, {"-h"}, {"--json", "help"}, {}}) {
            Invocation direct = invokeTheHelpBranch(args);
            Invocation launched = invoke(args);

            String label = String.join(" ", args);
            assertEquals(0, direct.exitCode(), label);
            assertTrue(direct.stderr().isEmpty(), label);
            for (String section : new String[] {
                    "Usage:", "\nMCP:\n", "\nAPI local:\n", "\nTeam / remote server (opt-in):\n",
                    "\nPolicy packs / governance automation:\n", "\nQuery DSL / saved views / reporting:\n",
                    "\nJARVIS / orchestration contract (read-only):\n"}) {
                assertTrue(direct.stdout().contains(section), label + " lacks " + section.strip());
            }
            assertEquals(launched.stdout(), direct.stdout(), label);
            assertEquals(0, launched.exitCode(), label);
        }
    }

    @Test
    void noLineOfTheHelpNamesAMilestoneOfTheProject() {
        List<String> lines = invoke("help").stdout().lines().toList();

        assertTrue(lines.size() > HELP_SECTIONS.size(), "the help yielded too few lines to be a guard: " + lines);
        assertEquals(List.of(), lines.stream().filter(line -> MILESTONE.matcher(line).find()).toList(),
                "the help speaks to a user, who does not know the milestones of the project");
        List<String> reasoning = invoke("reason", "help").stdout().lines().toList();
        assertTrue(reasoning.size() > 1, "the help of the reasoning family yielded too few lines: " + reasoning);
        assertEquals(List.of(), reasoning.stream().filter(line -> MILESTONE.matcher(line).find()).toList());
    }

    @Test
    void theSectionsOfTheHelpFollowTheOrderOfUse() {
        List<String> titles = invoke("help").stdout().lines()
                .filter(line -> !line.startsWith(" ") && line.endsWith(":"))
                .toList();

        assertIterableEquals(HELP_SECTIONS, titles);
    }

    @Test
    void everyLineOfTheHelpEndsWithTheSeparatorOfThePlatform() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            assertEquals(0, new MorpheusCli(OperationalRuntime.of(OperationalLogMode.OFF)).run(new String[] {"help"},
                    out, out, Map.of(), properties(System.getProperty("os.name"), tempDir.resolve("home"))));
        }
        String help = bytes.toString(StandardCharsets.UTF_8);

        assertEquals(String.join(System.lineSeparator(), help.lines().toList()) + System.lineSeparator(), help);
    }

    /** What a command prints as its help is an invocation: a variable or an exit code of the whole help never is. */
    @Test
    void theHelpOfACommandTakesNothingFromTheSectionsThatDocumentNoInvocation() {
        List<String> whole = invoke("help").stdout().lines().toList();
        List<String> closing = whole.subList(whole.indexOf("Environment overrides:"), whole.size()).stream()
                .filter(line -> !line.isBlank()).toList();
        assertTrue(closing.contains("  MORPHEUS_DB") && closing.contains("  0 success"), closing.toString());

        for (String path : CliCommandPaths.paths()) {
            List<String> help = invoke(prefixed("help", List.of(path.split(" ")))).stdout().lines().toList();
            assertEquals(List.of(), help.stream().filter(closing::contains).toList(), path);
        }
        for (String word : List.of("MORPHEUS_DB", "0", "success")) {
            assertEquals(CliExitCode.USAGE.code(), invoke("help", word).exitCode(), word);
        }
    }

    /** The words after {@code help} name a path or the beginning of one, compared by whole words. */
    @Test
    void theHelpOfACommandIsItsUsageLinesAloneInTheOrderOfTheWholeHelp() {
        List<String> whole = invoke("help").stdout().lines().toList();

        for (List<String> words : List.of(List.of("sync"), List.of("policy"), List.of("policy", "pack"),
                List.of("policy", "pack", "versions"), List.of("server"), List.of("views", "execute"),
                List.of("reason"), List.of("reason", "analyze"), List.of("api"), List.of("mcp"), List.of("help"))) {
            Invocation help = invoke(prefixed("help", words));
            List<String> lines = help.stdout().lines().toList();

            assertEquals(0, help.exitCode(), help.stderr());
            assertEquals("", help.stderr());
            assertFalse(lines.isEmpty(), words + " has no usage line");
            assertEquals(whole.stream().filter(lines::contains).toList(), lines, "the order of the whole help");
        }
        assertEquals(1, invoke("help", "sync").stdout().lines().count(), "sync-status is another command");
        assertTrue(invoke("help", "policy", "pack", "versions").stdout().contains("policy pack get|versions"));
        assertEquals(List.of(), CliCommandPaths.paths().stream()
                .filter(path -> invoke(prefixed("help", List.of(path.split(" ")))).stdout().isBlank())
                .toList(), "declared paths whose help is empty");
    }

    @Test
    void theHelpOfAnUnknownCommandIsRefusedNamingItsWordsWithoutTheWholeHelp() {
        for (List<String> words : List.of(List.of("frobnicate"), List.of("policy", "frobnicate"),
                List.of("sync", "extra"), List.of("poli"))) {
            Invocation refused = invoke(prefixed("help", words));

            assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.stderr());
            assertEquals("", refused.stdout());
            assertEquals("MORPHEUS error [2]: unknown command: " + String.join(" ", words) + "\n", refused.stderr());
        }
    }

    @Test
    void theHelpOfThePolicyAuditShowsItsPagination() {
        Invocation help = invoke("help", "policy", "audit");

        assertEquals(0, help.exitCode(), help.stderr());
        assertEquals("  morpheus [--json] policy audit --id ID [--offset N] [--limit N]\n", help.stdout());
    }

    @Test
    void aGlobalOptionIsReadAfterTheCommandAsBeforeIt() {
        String data = tempDir.resolve("data").toString();

        Invocation before = invoke("--json", "--data-dir", data, "paths");

        assertEquals(0, before.exitCode(), before.stderr());
        assertTrue(before.stdout().startsWith("{"), before.stdout());
        assertEquals(before, invoke("paths", "--data-dir", data, "--json"));
    }

    @Test
    void theHelpOfACommandIsTheSameTextUnderTheJsonOption() {
        assertEquals(invoke("help", "sync"), invoke("--json", "help", "sync"));
        assertEquals(invoke("help", "sync"), invoke("sync", "--help", "--json"));
    }

    /**
     * The help is asked by {@code --help} or {@code -h} after the words of any command: the answer is the one of
     * {@code help} followed by the words, the other options are neither read nor checked, and nothing is created.
     */
    @Test
    void aHelpOptionAfterACommandAnswersItsHelpAndRunsNothing() {
        Path data = tempDir.resolve("never-created");
        for (String path : CliCommandPaths.paths()) {
            if (path.equals("help")) {
                continue;
            }
            List<String> words = List.of(path.split(" "));
            Invocation expected = invoke(prefixed("help", words));
            for (List<String> options : List.of(List.of("--help"), List.of("-h"),
                    List.of("--project", "abc", "--help"), List.of("--bogus", "--help"), List.of("--force", "x", "-h"))) {
                List<String> args = new java.util.ArrayList<>(words);
                args.addAll(options);
                assertEquals(expected, invokeWithData(data, args.toArray(String[]::new)), String.join(" ", args));
            }
        }
        assertFalse(Files.exists(data), "the help of a command must create nothing");
        assertEquals(invoke("help", "policy", "pack"), invoke("policy", "pack", "--help"));
        assertEquals(invoke("help", "server", "backup"), invoke("--data-dir=" + data, "server", "backup", "--help"));
        assertEquals(invoke("help", "frobnicate"), invoke("frobnicate", "--help"));
    }

    /** {@code -h} right after an option is its value; {@code --help} never is one, since no value starts with two dashes. */
    @Test
    void aHelpOptionGivenAsAValueDoesNotAskForTheHelp() {
        Path data = tempDir.resolve("value-data");
        String project = "01920000-0000-7000-8000-0000000000ff";

        Invocation search = invokeWithData(data, "requirements", "find", "--project", project, "--query", "-h");
        Invocation layoutValue = invoke("sync", "--db", "--help");
        Invocation missingValue = invoke("--db");

        assertEquals(CliExitCode.NOT_FOUND.code(), search.exitCode(), search.stderr());
        for (Invocation refused : List.of(layoutValue, missingValue)) {
            assertEquals(CliExitCode.USAGE.code(), refused.exitCode());
            assertEquals("", refused.stdout());
            assertEquals("MORPHEUS error [2]: --db requires a value\n", refused.stderr());
        }
    }

    /** {@code reason} answers these two forms itself, with the grammar of its evidence. */
    @Test
    void theHelpOfTheReasoningFamilyKeepsItsOwnTextForItsOwnForms() {
        Invocation own = invoke("reason", "help");

        assertTrue(own.stdout().contains("evidence SPEC ="), own.stdout());
        assertEquals(own, invoke("reason", "--help"));
    }

    /** The launchers ask whether the arguments are theirs before the CLI is asked: a request for help never is. */
    @Test
    void aRequestForTheHelpOfALauncherStartsNoServer() {
        for (String[] args : new String[][] {{"api", "--help"}, {"api", "--remote", "--help"}, {"mcp", "-h"},
                {"mcp", "--stdio", "x", "-h"}, {"help", "api", "--remote"}, {"help", "mcp"}}) {
            String label = String.join(" ", args);
            assertFalse(ApiLaunchOptions.isApiCommand(args), label);
            assertFalse(RemoteApiLaunchOptions.isRemoteApiCommand(args), label);
            assertFalse(McpLaunchOptions.isMcpCommand(args), label);
        }
        assertTrue(ApiLaunchOptions.isApiCommand(new String[] {"api"}));
        assertTrue(RemoteApiLaunchOptions.isRemoteApiCommand(new String[] {"api", "--remote"}));
        assertTrue(McpLaunchOptions.isMcpCommand(new String[] {"mcp", "--stdio"}));
    }

    private static String[] prefixed(String first, List<String> words) {
        List<String> args = new java.util.ArrayList<>(List.of(first));
        args.addAll(words);
        return args.toArray(String[]::new);
    }

    @Test
    void explicitDataAndConfigDirectoriesAreBothConsumedBeforeCommandDispatch() {
        Invocation invocation = invoke(
                "--data-dir", tempDir.resolve("data").toString(),
                "--config-dir", tempDir.resolve("config").toString(),
                "--db", tempDir.resolve("morpheus.db").toString(),
                "does-not-exist");

        assertEquals(CliExitCode.USAGE.code(), invocation.exitCode());
        assertTrue(invocation.stderr().contains("unknown command: does-not-exist"), invocation.stderr());
    }

    @Test
    void layoutUsesProductionDefaultsAndExplicitDataKeepsPortableStateTogether() {
        Path home = tempDir.resolve("home");
        Properties linux = properties("Linux", home);
        CliLayout defaultLinux = CliLayout.resolve(
                java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty(), Map.of(), linux);
        assertTrue(defaultLinux.dataDirectory().endsWith(Path.of(".local", "share", "morpheus")));
        assertTrue(defaultLinux.configDirectory().endsWith(Path.of(".config", "morpheus")));
        assertTrue(defaultLinux.logsDirectory().endsWith(Path.of(".local", "state", "morpheus", "logs")));
        assertTrue(defaultLinux.backupsDirectory().endsWith(Path.of(".local", "state", "morpheus", "backups")));

        Path localAppData = tempDir.resolve("LocalAppData");
        Properties windows = properties("Windows 10", home);
        CliLayout defaultWindows = CliLayout.resolve(
                java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty(),
                Map.of("LOCALAPPDATA", localAppData.toString()), windows);
        Path productRoot = localAppData.resolve("MORPHEUS").toAbsolutePath().normalize();
        assertEquals(productRoot.resolve("data"), defaultWindows.dataDirectory());
        assertEquals(productRoot.resolve("config"), defaultWindows.configDirectory());
        assertEquals(productRoot.resolve("logs"), defaultWindows.logsDirectory());
        assertEquals(productRoot.resolve("backups"), defaultWindows.backupsDirectory());
        assertEquals(productRoot.resolve("data").resolve("morpheus.db"), defaultWindows.databasePath());

        Path portable = tempDir.resolve("portable-data");
        CliLayout explicit = CliLayout.resolve(
                java.util.Optional.of(portable), java.util.Optional.empty(), java.util.Optional.empty(), Map.of(), linux);
        assertEquals(portable.toAbsolutePath().normalize(), explicit.dataDirectory());
        assertEquals(portable.resolve("config").toAbsolutePath().normalize(), explicit.configDirectory());
        assertEquals(portable.resolve("logs").toAbsolutePath().normalize(), explicit.logsDirectory());
        assertEquals(portable.resolve("backups").toAbsolutePath().normalize(), explicit.backupsDirectory());
        assertEquals(portable.resolve("morpheus.db").toAbsolutePath().normalize(), explicit.databasePath());
    }

    @Test
    void layoutHonorsXdgAndExplicitEnvironmentOverrides() {
        Path home = tempDir.resolve("xdg-home");
        Properties linux = properties("Linux", home);
        Map<String, String> environment = Map.of(
                "XDG_DATA_HOME", tempDir.resolve("xdg-data").toString(),
                "XDG_CONFIG_HOME", tempDir.resolve("xdg-config").toString(),
                "XDG_STATE_HOME", tempDir.resolve("xdg-state").toString());
        CliLayout layout = CliLayout.resolve(
                java.util.Optional.empty(), java.util.Optional.empty(), java.util.Optional.empty(), environment, linux);
        assertEquals(tempDir.resolve("xdg-data/morpheus").toAbsolutePath().normalize(), layout.dataDirectory());
        assertEquals(tempDir.resolve("xdg-config/morpheus").toAbsolutePath().normalize(), layout.configDirectory());
        assertEquals(tempDir.resolve("xdg-state/morpheus/logs").toAbsolutePath().normalize(), layout.logsDirectory());
        assertEquals(tempDir.resolve("xdg-state/morpheus/backups").toAbsolutePath().normalize(), layout.backupsDirectory());
    }

    @Test
    void aRequirementSearchBeyondTheTermBoundIsRefusedByNameBeforeAnyRead() {
        Path data = tempDir.resolve("data");
        String project = "01920000-0000-7000-8000-0000000000ff";
        String atTheBound = distinctTerms(RequirementSearchQuery.MAX_TERMS);

        Invocation beyond = invokeWithData(data, "requirements", "find", "--project", project,
                "--query", distinctTerms(RequirementSearchQuery.MAX_TERMS + 1));
        Invocation within = invokeWithData(data, "requirements", "find", "--project", project, "--query", atTheBound);

        assertEquals(CliExitCode.USAGE.code(), beyond.exitCode(), beyond.stderr());
        assertTrue(beyond.stderr().contains("at most " + RequirementSearchQuery.MAX_TERMS + " distinct terms"),
                beyond.stderr());
        assertTrue(within.exitCode() != CliExitCode.USAGE.code(),
                "a search at the bound reaches the store, which finds no such project: " + within.stderr());
    }

    private static String distinctTerms(int count) {
        return java.util.stream.IntStream.range(0, count).mapToObj(index -> "term" + index)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    @Test
    void registersOpenSpecWorkspaceSyncsAndQueriesThroughPersistentSqliteState() {
        Path data = tempDir.resolve("data");
        Path fixture = RepositoryRoot.fixture("openspec-basic");

        Invocation add = invokeWithData(data, "projects", "add", "--workspace", fixture.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");
        assertFalse(projectId.isBlank());

        Invocation sync = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, sync.exitCode(), sync.stderr());
        assertTrue(sync.stdout().contains("published=true"));
        assertTrue(sync.stdout().contains("requirements=2"));
        assertTrue(sync.stdout().contains("mode=FULL_REBUILD"));

        Invocation status = invokeWithData(data, "--json", "sync-status", "--project", projectId);
        assertEquals(0, status.exitCode(), status.stderr());
        assertTrue(status.stdout().contains("\"state\":\"FRESH\""));
        assertTrue(status.stdout().contains("\"currentSourceCount\""));
        assertTrue(status.stdout().contains("\"lastSuccessfulMode\":\"FULL_REBUILD\""));

        Invocation requirements = invokeWithData(
                data, "--json", "requirements", "find", "--project", projectId, "--query", "session");
        assertEquals(0, requirements.exitCode(), requirements.stderr());
        assertTrue(requirements.stdout().contains("session-expiration"));
        assertTrue(requirements.stdout().contains("totalMatches"));

        Invocation changes = invokeWithData(data, "changes", "list", "--project", projectId);
        assertEquals(0, changes.exitCode(), changes.stderr());
        String changeId = firstIdLine(changes.stdout());
        assertFalse(changeId.isBlank());

        Invocation context = invokeWithData(
                data, "--json", "change-context", "--project", projectId, "--change", changeId, "--depth", "2");
        assertEquals(0, context.exitCode(), context.stderr());
        assertTrue(context.stdout().contains("get_change_context"));

        Invocation analysis = invokeWithData(
                data, "--json", "analyze-change", "--project", projectId, "--change", changeId, "--depth", "2");
        assertEquals(0, analysis.exitCode(), analysis.stderr());
        assertTrue(analysis.stdout().contains("analyze_change"));
        assertTrue(analysis.stdout().contains("UNAVAILABLE_IN_NORMALIZED_MODEL"));

        Invocation quality = invokeWithData(data, "--json", "quality", "--project", projectId);
        assertEquals(0, quality.exitCode(), quality.stderr());
        assertTrue(quality.stdout().contains("get_quality_report"));

        Invocation listAfterReopen = invokeWithData(data, "--json", "projects", "list");
        assertEquals(0, listAfterReopen.exitCode());
        assertTrue(listAfterReopen.stdout().contains(projectId));
        assertTrue(Files.exists(data.resolve("morpheus.db")));
    }

    /** A ratio over an empty population is 1.0 by convention; the quality output used to publish it as a coverage. */
    @Test
    void aProjectWithoutRequirementsOrTasksHasNoCoverageMeasurement() throws Exception {
        Path workspace = tempDir.resolve("empty-workspace");
        Files.createDirectories(workspace.resolve("openspec/specs"));
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("openspec/config.yaml"), workspace.resolve("openspec/config.yaml"));
        Files.createDirectories(workspace.resolve("openspec/changes/describe-only"));
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("openspec/changes/add-remember-me/proposal.md"),
                workspace.resolve("openspec/changes/describe-only/proposal.md"));
        Path data = tempDir.resolve("empty-quality-data");
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");
        Invocation sync = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, sync.exitCode(), sync.stderr());
        assertTrue(sync.stdout().contains("requirements=0"), sync.stdout());

        Invocation text = invokeWithData(data, "quality", "--project", projectId);
        Invocation json = invokeWithData(data, "--json", "quality", "--project", projectId);

        assertEquals(0, text.exitCode(), text.stderr());
        assertTrue(text.stdout().contains(" requirementCoverage=UNDEFINED_EMPTY_POPULATION "), text.stdout());
        assertTrue(text.stdout().contains(" taskCoverage=UNDEFINED_EMPTY_POPULATION "), text.stdout());
        assertTrue(text.stdout().contains(" scenarioCoverage=UNDEFINED_EMPTY_POPULATION"), text.stdout());
        assertFalse(text.stdout().contains("Coverage=1.0"), text.stdout());
        assertEquals(0, json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains(
                "\"scenarioCoverageRatio\":null,\"scenarioCoverageStatus\":\"UNDEFINED_EMPTY_POPULATION\""), json.stdout());
        assertTrue(json.stdout().contains("\"requirementCoverageStatus\":\"UNDEFINED_EMPTY_POPULATION\""), json.stdout());
        assertTrue(json.stdout().contains("\"taskCoverageStatus\":\"UNDEFINED_EMPTY_POPULATION\""), json.stdout());
        assertTrue(json.stdout().contains("\"requirementCoverageRatio\":1.0"),
                "the ratio keeps its wire type and value; the status says it is not a measurement: " + json.stdout());
    }

    /**
     * For a project that has requirements, the quality JSON keeps every field it had, with the same type; the
     * statuses and the scenario coverage are the only additions.
     */
    @Test
    void aProjectWithRequirementsKeepsItsQualityFieldsAndGainsOnlyTheStatusesAndTheScenarioCoverage() {
        Path data = tempDir.resolve("measured-quality-data");
        String projectId = value(invokeWithData(
                data, "projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString()).stdout(), "projectId");
        assertEquals(0, invokeWithData(data, "sync", "--project", projectId).exitCode());

        Invocation json = invokeWithData(data, "--json", "quality", "--project", projectId);
        Invocation text = invokeWithData(data, "quality", "--project", projectId);

        assertEquals(0, json.exitCode(), json.stderr());
        java.util.regex.Matcher metrics = java.util.regex.Pattern.compile("\"metrics\":\\{(.*?)\\},\"findings\"")
                .matcher(json.stdout());
        assertTrue(metrics.find(), json.stdout());
        java.util.Set<String> keys = new java.util.TreeSet<>();
        java.util.regex.Matcher key = java.util.regex.Pattern.compile("\"(\\w+)\":").matcher(
                metrics.group(1).replaceAll("\"findingsBy\\w+\":\\{[^}]*\\}", "\"findingsBy\":0"));
        while (key.find()) {
            keys.add(key.group(1));
        }
        assertEquals(new java.util.TreeSet<>(List.of("acceptanceCoverageStatus", "coveredTasks", "findingsBy",
                        "lifecycleAggregationStatus", "linkedRequirements", "orphanRequirements", "requirementCoverageRatio",
                        "requirementCoverageStatus", "requirementsWithScenario", "scenarioCoverageRatio",
                        "scenarioCoverageStatus", "taskCoverageRatio", "taskCoverageStatus", "totalChanges",
                        "totalDesignDecisions", "totalExternalReferences", "totalFindings", "totalRequirements",
                        "totalScenarios", "totalTasks", "uncoveredTasks")), keys);
        assertTrue(json.stdout().matches("(?s).*\"requirementCoverageRatio\":[0-9.]+,.*"), json.stdout());
        assertTrue(json.stdout().contains("\"requirementCoverageStatus\":\"MEASURED\""), json.stdout());
        assertTrue(json.stdout().matches("(?s).*\"taskCoverageRatio\":[0-9.]+,\"taskCoverageStatus\":\"MEASURED\".*"),
                json.stdout());
        assertTrue(text.stdout().matches("(?s).* requirementCoverage=[0-9.]+ .*"), text.stdout());
    }

    @Test
    void theOneRequirementOfThreeWithoutAScenarioIsNamedAndTheShareOfTheOthersIsPrinted() throws Exception {
        String specification = """
                # Session Specification

                ## Requirements

                ### Requirement: Expiration
                The system SHALL expire a session.

                #### Scenario: Expire
                - **WHEN** the user is inactive
                - **THEN** the session expires

                ### Requirement: Revocation
                The system SHALL revoke a session.

                ### Requirement: Refresh
                The system SHALL refresh a session.

                #### Scenario: Refresh
                - **WHEN** the user acts
                - **THEN** the timer restarts
                """;
        Path data = tempDir.resolve("scenario-data");
        String projectId = synchronizedSpecification("scenario-workspace", data, specification);

        Invocation text = invokeWithData(data, "quality", "--project", projectId);
        Invocation json = invokeWithData(data, "--json", "quality", "--project", projectId);

        assertEquals(0, text.exitCode(), text.stderr());
        assertTrue(text.stdout().contains(" scenarioCoverage=0.666"), text.stdout());
        assertEquals(0, json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains("\"totalScenarios\":2,\"requirementsWithScenario\":2,"), json.stdout());
        assertTrue(json.stdout().contains("\"REQUIREMENT_WITHOUT_SCENARIO\":1"), json.stdout());
        assertTrue(json.stdout().contains("\"requirementTitle\":\"Revocation\""), json.stdout());
        assertFalse(json.stdout().contains("\"requirementTitle\":\"Refresh\""), json.stdout());
    }

    @Test
    void aProjectWhoseSourceHasNoScenarioPrintsAStatusAndNoShare() throws Exception {
        Path data = tempDir.resolve("no-scenario-data");
        String projectId = synchronizedSpecification("no-scenario-workspace", data, """
                # Session Specification

                ## Requirements

                ### Requirement: Expiration
                The system SHALL expire a session.
                """);

        Invocation text = invokeWithData(data, "quality", "--project", projectId);
        Invocation json = invokeWithData(data, "--json", "quality", "--project", projectId);

        assertTrue(text.stdout().contains(" scenarioCoverage=NO_SCENARIO_OBSERVED"), text.stdout());
        assertTrue(json.stdout().contains(
                "\"scenarioCoverageRatio\":null,\"scenarioCoverageStatus\":\"NO_SCENARIO_OBSERVED\""), json.stdout());
        assertFalse(json.stdout().contains("REQUIREMENT_WITHOUT_SCENARIO"), json.stdout());
    }

    private String synchronizedSpecification(String workspaceName, Path data, String specification) throws Exception {
        Path workspace = tempDir.resolve(workspaceName);
        Files.createDirectories(workspace.resolve("openspec/specs/session"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(workspace.resolve("openspec/specs/session/spec.md"), specification);
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");
        Invocation sync = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, sync.exitCode(), sync.stderr());
        return projectId;
    }

    /**
     * No provider derives DEPENDS_ON links, so the test writes a two-requirement cycle into the published snapshot:
     * at depth 1 the link back from the frontier is never recorded, and the traversal reports its depth budget.
     */
    @Test
    void aTruncatedAnalysisNamesItsTruncationInTextAsInJsonAndStillSucceeds() {
        Path data = tempDir.resolve("truncation-data");
        String projectId = value(invokeWithData(
                data, "projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString()).stdout(), "projectId");
        assertEquals(0, invokeWithData(data, "sync", "--project", projectId).exitCode());
        Invocation requirements = invokeWithData(data, "requirements", "find", "--project", projectId);
        String snapshotId = value(requirements.stdout(), "snapshotId").split(" ")[0];
        List<String> requirementIds = requirements.stdout().lines()
                .filter(line -> !line.startsWith("snapshotId=") && !line.isBlank())
                .map(line -> line.split("\\t", 2)[0])
                .toList();
        assertEquals(2, requirementIds.size(), requirements.stdout());
        try (SqliteTraceabilityStore store = new SqliteTraceabilityStore(data.resolve("morpheus.db"))) {
            store.putLinks(KnowledgeSnapshotId.parse(snapshotId), List.of(
                    dependsOn(requirementIds.get(0), requirementIds.get(1)),
                    dependsOn(requirementIds.get(1), requirementIds.get(0))));
        }
        String changeId = firstIdLine(invokeWithData(data, "changes", "list", "--project", projectId).stdout());

        Invocation text = invokeWithData(
                data, "analyze-change", "--project", projectId, "--change", changeId, "--depth", "1");
        Invocation json = invokeWithData(
                data, "--json", "analyze-change", "--project", projectId, "--change", changeId, "--depth", "1");

        assertEquals(0, text.exitCode(), "a truncated traversal is a partial observation, not a refusal: " + text.stderr());
        assertEquals(0, json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains("\"truncationReason\":\"DEPTH_BUDGET_REACHED:1\""), json.stdout());
        assertEquals(List.of("DEPTH_BUDGET_REACHED:1"), text.stdout().lines()
                .filter(line -> line.startsWith("truncationReason="))
                .map(line -> line.substring("truncationReason=".length()))
                .toList(), text.stdout());
        assertTrue(value(text.stdout(), "warningCodes").contains("TRACEABILITY_TRAVERSAL_TRUNCATED"), text.stdout());
    }

    @Test
    void aCompleteAnalysisNamesItsWarningsAndPrintsNoTruncation() {
        Path data = tempDir.resolve("complete-analysis-data");
        String projectId = value(invokeWithData(
                data, "projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString()).stdout(), "projectId");
        assertEquals(0, invokeWithData(data, "sync", "--project", projectId).exitCode());
        String changeId = firstIdLine(invokeWithData(data, "changes", "list", "--project", projectId).stdout());

        Invocation text = invokeWithData(
                data, "analyze-change", "--project", projectId, "--change", changeId, "--depth", "2");

        assertEquals(0, text.exitCode(), text.stderr());
        assertFalse(text.stdout().contains("truncationReason="), text.stdout());
        String codes = value(text.stdout(), "warningCodes");
        assertTrue(codes.contains("ACCEPTANCE_CRITERIA_UNAVAILABLE"), text.stdout());
        assertFalse(codes.contains("TRACEABILITY_TRAVERSAL_TRUNCATED"), text.stdout());
        String count = text.stdout().lines().filter(line -> line.startsWith("dependencies=")).findFirst().orElseThrow();
        assertEquals(count.substring(count.indexOf("warnings=") + "warnings=".length()),
                Integer.toString(codes.split(",").length), "one code per counted warning: " + text.stdout());
    }

    private static TraceabilityLink dependsOn(String source, String target) {
        return new TraceabilityLink(
                TraceabilityLinkId.generate(),
                new TraceabilityEntityRef(TraceabilityEntityKind.REQUIREMENT, DomainIdentity.parse(source)),
                TraceabilityRelationType.DEPENDS_ON,
                new TraceabilityEntityRef(TraceabilityEntityKind.REQUIREMENT, DomainIdentity.parse(target)),
                TraceabilityLinkOrigin.EXPLICIT, TraceabilityResolutionState.RESOLVED, Optional.empty(),
                Set.of(EvidenceId.generate()), Instant.parse("2026-09-26T00:00:00Z"));
    }

    @Test
    void missingEntitiesAndInvalidOptionsRemainDistinct() {
        Path data = tempDir.resolve("errors-data");
        Invocation missing = invokeWithData(
                data, "changes", "list", "--project", "01900000-0000-7000-8000-000000000001");
        assertEquals(CliExitCode.NOT_FOUND.code(), missing.exitCode());
        assertTrue(missing.stderr().contains(
                "project not found: 01900000-0000-7000-8000-000000000001"), missing.stderr());

        Invocation badDepth = invokeWithData(
                data, "trace-requirement", "--project", "x", "--requirement", "y", "--depth", "0");
        assertEquals(CliExitCode.USAGE.code(), badDepth.exitCode());
    }

    @Test
    void firstSyncBootstrapsThenRepeatedSyncsStayIncrementalUntilForceIsRequested() {
        Path data = tempDir.resolve("data");
        Path fixture = RepositoryRoot.fixture("openspec-basic");

        Invocation add = invokeWithData(data, "projects", "add", "--workspace", fixture.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");

        Invocation first = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, first.exitCode(), first.stderr());
        assertTrue(first.stdout().contains("mode=FULL_REBUILD"), first.stdout());
        assertTrue(first.stdout().contains("published=true"), first.stdout());
        String bootstrapSnapshot = value(first.stdout(), "snapshotId");

        Invocation unchanged = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, unchanged.exitCode(), unchanged.stderr());
        assertTrue(unchanged.stdout().contains("mode=INCREMENTAL"), unchanged.stdout());
        assertTrue(unchanged.stdout().contains("fullRebuildReason=none"), unchanged.stdout());
        assertTrue(unchanged.stdout().contains("published=false"), unchanged.stdout());
        assertEquals(value(first.stdout(), "requirements"), value(unchanged.stdout(), "requirements"), unchanged.stdout());
        assertEquals(bootstrapSnapshot, value(unchanged.stdout(), "snapshotId"));

        Invocation forced = invokeWithData(data, "sync", "--project", projectId, "--force");
        assertEquals(0, forced.exitCode(), forced.stderr());
        assertTrue(forced.stdout().contains("mode=FULL_REBUILD"), forced.stdout());
        assertTrue(forced.stdout().contains("fullRebuildReason=FORCED"), forced.stdout());
        assertTrue(forced.stdout().contains("published=true"), forced.stdout());

        Invocation status = invokeWithData(data, "--json", "sync-status", "--project", projectId);
        assertEquals(0, status.exitCode(), status.stderr());
        assertTrue(status.stdout().contains("\"state\":\"FRESH\""), status.stdout());
        assertTrue(status.stdout().contains("\"lastSuccessfulMode\":\"FULL_REBUILD\""), status.stdout());
    }

    @Test
    void aSyncOfModifiedSourcesPublishesInFullAndSaysSo() throws Exception {
        Path data = tempDir.resolve("data");
        Path workspace = copyOfFixture("openspec-basic");

        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");
        Invocation first = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, first.exitCode(), first.stderr());
        String firstSnapshot = value(first.stdout(), "snapshotId");

        Invocation unchanged = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, unchanged.exitCode(), unchanged.stderr());
        assertTrue(unchanged.stdout().contains("mode=INCREMENTAL"), unchanged.stdout());
        assertTrue(unchanged.stdout().contains("published=false"), unchanged.stdout());
        Invocation statusBefore = invokeWithData(data, "--json", "sync-status", "--project", projectId);
        assertTrue(statusBefore.stdout().contains("\"lastSuccessfulMode\":\"INCREMENTAL\""), statusBefore.stdout());

        Path spec;
        try (var files = Files.walk(workspace.resolve("openspec"))) {
            spec = files.filter(path -> path.getFileName().toString().equals("spec.md")).findFirst().orElseThrow();
        }
        Files.writeString(spec, Files.readString(spec) + "\nA line added after the first sync.\n");

        Invocation changed = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, changed.exitCode(), changed.stderr());
        assertTrue(changed.stdout().contains("mode=FULL_REBUILD"), changed.stdout());
        assertTrue(changed.stdout().contains("fullRebuildReason=INCREMENTAL_EXECUTOR_UNAVAILABLE"), changed.stdout());
        assertTrue(changed.stdout().contains("published=true"), changed.stdout());
        assertNotEquals(firstSnapshot, value(changed.stdout(), "snapshotId"));

        Invocation statusAfter = invokeWithData(data, "--json", "sync-status", "--project", projectId);
        assertEquals(0, statusAfter.exitCode(), statusAfter.stderr());
        assertTrue(statusAfter.stdout().contains("\"lastSuccessfulMode\":\"FULL_REBUILD\""), statusAfter.stdout());
    }

    @Test
    void aSyncWithoutChangeReportsTheCountsOfTheActiveSnapshotInTextAndInJson() {
        Path data = tempDir.resolve("unchanged-counts-data");
        String projectId = value(invokeWithData(data, "projects", "add", "--workspace",
                RepositoryRoot.fixture("openspec-basic").toString()).stdout(), "projectId");
        Invocation first = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, first.exitCode(), first.stderr());
        assertNotEquals("0", value(first.stdout(), "requirements"), first.stdout());
        assertNotEquals("0", value(first.stdout(), "traceLinks"), first.stdout());

        Invocation text = invokeWithData(data, "sync", "--project", projectId);
        Invocation json = invokeWithData(data, "--json", "sync", "--project", projectId);

        assertEquals(0, text.exitCode(), text.stderr());
        assertEquals("false", value(text.stdout(), "published"), text.stdout());
        for (String described : List.of("snapshotId", "sources", "requirements", "traceLinks")) {
            assertEquals(value(first.stdout(), described), value(text.stdout(), described), text.stdout());
        }
        assertEquals(0, json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains("\"requirementCount\":" + value(first.stdout(), "requirements")
                + ",\"traceabilityLinkCount\":" + value(first.stdout(), "traceLinks")
                + ",\"archivedChangesLeftOut\":0,\"diagnosticCount\":0,\"published\":false"),
                json.stdout());
    }

    /** The plan of the refused sync is closed: its attempt is recorded once when it is planned, once when it fails. */
    @Test
    void aSyncWhoseScanIsIncompleteClosesItsPlanInFailureAndLeavesTheActiveSnapshot() throws Exception {
        Path data = tempDir.resolve("incomplete-scan-data");
        Path workspace = copyOfFixture("openspec-basic");
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(value(invokeWithData(
                data, "projects", "add", "--workspace", workspace.toString()).stdout(), "projectId"));
        Invocation published = invokeWithData(data, "sync", "--project", projectId.toString());
        assertEquals(0, published.exitCode(), published.stderr());
        ProjectSyncState before = syncState(data, projectId);

        Files.move(workspace.resolve("openspec"), workspace.resolve("moved-away"));
        Invocation refused = invokeWithData(data, "sync", "--project", projectId.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("source scan is incomplete: "), refused.stderr());
        assertTrue(refused.stderr().contains("SOURCE_ROOT_MISSING"), refused.stderr());
        assertEquals("", refused.stdout());
        ProjectSyncState after = syncState(data, projectId);
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.SCAN_INCOMPLETE), after.pendingFullRebuildReason());
        assertEquals(before.lastSuccessfulSyncAt(), after.lastSuccessfulSyncAt());
        assertEquals(before.revision() + 2, after.revision(), "the plan of a refused sync is closed in failure");
        Invocation changes = invokeWithData(data, "changes", "list", "--project", projectId.toString());
        assertTrue(changes.stdout().contains("snapshotId=" + value(published.stdout(), "snapshotId")), changes.stdout());
    }

    @Test
    void aProjectWhoseDirectoryIsGoneIsAStateErrorThatNamesTheProjectAndItsPathAndChangesNothing() throws Exception {
        Path data = tempDir.resolve("gone-directory-data");
        Path workspace = copyOfFixture("openspec-basic");
        Invocation added = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        String projectId = value(added.stdout(), "projectId");
        assertEquals(0, invokeWithData(data, "sync", "--project", projectId).exitCode());
        Invocation changes = invokeWithData(data, "changes", "list", "--project", projectId);
        ProjectSyncState before = syncState(data, ProjectSpecificationId.parse(projectId));

        Files.move(workspace, tempDir.resolve("moved-directory"));
        Map<String, Invocation> refusals = Map.of(
                "sync", invokeWithData(data, "sync", "--project", projectId),
                "analyze-change", invokeWithData(data, "analyze-change", "--project", projectId,
                        "--change", firstIdLine(changes.stdout())));

        refusals.forEach((command, refused) -> {
            assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), command + ": " + refused.stderr());
            assertEquals("", refused.stdout(), command);
            assertTrue(refused.stderr().contains("project workspace is no longer a directory: " + projectId),
                    command + ": " + refused.stderr());
            assertTrue(refused.stderr().contains(value(added.stdout(), "workspace")), command + ": " + refused.stderr());
        });
        assertEquals(before, syncState(data, ProjectSpecificationId.parse(projectId)));
        assertEquals(changes, invokeWithData(data, "changes", "list", "--project", projectId));
    }

    @Test
    void aProjectWhoseRootIsNotLocalIsAStateErrorThatNamesItsScheme() throws Exception {
        Path data = Files.createDirectory(tempDir.resolve("remote-root-data"));
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteOperationRuntime runtime =
                     SqliteOperationRuntime.open(data.resolve("morpheus.db"), OperationalRecorder.noop())) {
            runtime.snapshots().putProject(new ProjectStoreEntry(
                    projectId, new SourceLocator("git", "somewhere/specs"), new ProviderId("openspec")));
        }

        Invocation refused = invokeWithData(data, "sync", "--project", projectId.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("project workspace is not a local directory: " + projectId
                + " is registered with the scheme git"), refused.stderr());
        assertTrue(refused.stderr().contains("somewhere/specs"), refused.stderr());
    }

    /** The caller gave this path: the call is what is wrong, not the state of a project. */
    @Test
    void aRegistrationOfADirectoryThatDoesNotExistIsAUsageErrorAndRegistersNothing() {
        Path data = tempDir.resolve("absent-workspace-data");
        Path absent = tempDir.resolve("never-created-workspace");

        Invocation refused = invokeWithData(data, "projects", "add", "--workspace", absent.toString());

        assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("workspace is not a directory: " + absent.toAbsolutePath().normalize()),
                refused.stderr());
        assertTrue(invokeWithData(data, "projects", "list").stdout().contains("No projects registered."));
    }

    /** Windows raises an {@link java.io.IOError} when it resolves a path relative to a drive that is not mounted. */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "drive-relative paths exist only on Windows")
    void aRegistrationRelativeToADriveThatIsNotMountedIsAUsageErrorLikeAnAbsentDirectory() {
        String workspace = unmountedDrive() + "x";

        Invocation refused = invokeWithData(
                tempDir.resolve("unmounted-drive-data"), "projects", "add", "--workspace", workspace);

        assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("workspace is not a directory: " + workspace), refused.stderr());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "drive-relative paths exist only on Windows")
    void aRegistrationRelativeToTheCurrentDriveIsTheDirectoryItLeadsTo() {
        Path data = tempDir.resolve("current-drive-data");
        Path directory = RepositoryRoot.fixture("openspec-basic");
        Invocation registered = invokeWithData(data, "projects", "add", "--workspace", directory.toString());
        assertEquals(0, registered.exitCode(), registered.stderr());

        for (String workspace : relativeToTheCurrentDrive(directory)) {
            Invocation again = invokeWithData(data, "projects", "add", "--workspace", workspace);

            assertEquals(0, again.exitCode(), again.stderr());
            assertEquals(value(registered.stdout(), "projectId"), value(again.stdout(), "projectId"), workspace);
        }
    }

    /** The same directory, given relative to the current directory of the current drive, then to the root of that drive. */
    private static List<String> relativeToTheCurrentDrive(Path directory) {
        Path current = Path.of("").toAbsolutePath();
        String drive = current.toString().substring(0, 2);
        return List.of(drive + current.relativize(directory), directory.toString().substring(drive.length()));
    }

    /** A drive no volume is mounted on, whatever this machine has. */
    private static String unmountedDrive() {
        List<String> mounted = new ArrayList<>();
        FileSystems.getDefault().getRootDirectories().forEach(root -> mounted.add(root.toString().substring(0, 1)));
        return "ZYXWVUTSRQPONMLKJIHGFED".chars().mapToObj(Character::toString)
                .filter(letter -> !mounted.contains(letter))
                .findFirst().orElseThrow() + ":";
    }

    private static ProjectSyncState syncState(Path data, ProjectSpecificationId projectId) {
        try (SqliteOperationRuntime runtime =
                     SqliteOperationRuntime.open(data.resolve("morpheus.db"), OperationalRecorder.noop())) {
            return runtime.syncState().findSyncState(projectId).orElseThrow();
        }
    }

    private Path copyOfFixture(String name) throws IOException {
        Path source = RepositoryRoot.fixture(name);
        Path copy = tempDir.resolve("workspace-" + name);
        try (var files = Files.walk(source)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Path target = copy.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
        return copy;
    }

    /**
     * An empty --revision used to be read as no revision and published a snapshot without one; an empty --data-dir
     * was {@code Path.of("")}, the working directory. Each ran with exit code 0.
     */
    @Test
    void anEmptyValueIsRefusedBeforeASyncPublishesAndBeforeTheLayoutResolves() {
        Path data = tempDir.resolve("blank-data");
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");

        Invocation refused = invokeWithData(data, "sync", "--project", projectId, "--revision", "");
        Invocation status = invokeWithData(data, "--json", "sync-status", "--project", projectId);
        Invocation layout = invoke("--data-dir", "", "paths");

        assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("--revision requires a non-blank value"), refused.stderr());
        assertEquals(0, status.exitCode(), status.stderr());
        assertTrue(status.stdout().contains("\"lastSuccessfulSyncAt\":null"), "a refused sync must publish nothing: "
                + status.stdout());
        assertEquals(CliExitCode.USAGE.code(), layout.exitCode(), layout.stderr());
        assertTrue(layout.stderr().contains("--data-dir requires a non-blank value"), layout.stderr());
        Invocation omitted = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, omitted.exitCode(), omitted.stderr());
        assertTrue(omitted.stdout().contains("published=true"), omitted.stdout());
    }

    /**
     * A query made of an em space passed a {@code trim()} test and was then stripped to nothing by the search, which
     * ran without text as if the option had been omitted, exit code 0 -- the CLI-7 defect, spelled differently.
     */
    @Test
    void aQueryMadeOfAUnicodeSpaceIsRefusedInsteadOfSearchingWithoutText() {
        Path data = tempDir.resolve("unicode-space-query");
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");
        assertEquals(0, invokeWithData(data, "sync", "--project", projectId).exitCode());

        Invocation refused = invokeWithData(data, "requirements", "find", "--project", projectId, "--query", "\u2003");
        Invocation omitted = invokeWithData(data, "requirements", "find", "--project", projectId);

        assertEquals(CliExitCode.USAGE.code(), refused.exitCode(), refused.stdout());
        assertTrue(refused.stderr().contains("--query requires a non-blank value"), refused.stderr());
        assertEquals("", refused.stdout());
        assertEquals(0, omitted.exitCode(), omitted.stderr());
        assertFalse(omitted.stdout().isBlank(), omitted.stdout());
    }

    @Test
    void aSyncWhoseChangesCannotBeReadIsRefusedByNameAndLeavesTheActiveSnapshot() throws Exception {
        Path data = tempDir.resolve("unreadable-changes-data");
        Path workspace = tempDir.resolve("unreadable-changes");
        Path source = RepositoryRoot.fixture("openspec-basic");
        try (var paths = Files.walk(source)) {
            for (Path path : paths.filter(file -> !source.relativize(file).startsWith("openspec/changes/archive")).toList()) {
                Path target = workspace.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target);
                }
            }
        }
        String projectId = value(invokeWithData(
                data, "projects", "add", "--workspace", workspace.toString()).stdout(), "projectId");
        Invocation published = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, published.exitCode(), published.stderr());
        String activeSnapshotId = value(published.stdout(), "snapshotId");

        Files.delete(workspace.resolve("openspec/changes/add-remember-me/proposal.md"));
        Invocation refused = invokeWithData(data, "sync", "--project", projectId, "--force");

        assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
        assertTrue(refused.stderr().contains("project read is incomplete, nothing was published: provider openspec "
                + "did not read CHANGES=FAILED, REQUIREMENT_DELTAS=FAILED, CONSTRAINTS=FAILED, "
                + "DESIGN_DECISIONS=FAILED, IMPLEMENTATION_TASKS=FAILED"), refused.stderr());
        Invocation changes = invokeWithData(data, "changes", "list", "--project", projectId);
        assertEquals(0, changes.exitCode(), changes.stderr());
        assertTrue(changes.stdout().contains("snapshotId=" + activeSnapshotId), changes.stdout());
    }

    @Test
    void aSyncRefusedForInvalidContentIsAStateErrorThatNamesTheFileRelativeToTheWorkspace() throws Exception {
        Path data = tempDir.resolve("invalid-content-data");
        Path workspace = Files.createDirectories(tempDir.resolve("untitled-openspec"));
        Files.createDirectories(workspace.resolve("openspec/specs/broken"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(
                workspace.resolve("openspec/specs/broken/spec.md"),
                "## Requirements\n\n### Requirement: Untitled\nThe system SHALL reject an untitled specification.\n");
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        assertEquals(0, add.exitCode(), add.stderr());

        Invocation sync = invokeWithData(data, "sync", "--project", value(add.stdout(), "projectId"));

        assertEquals(CliExitCode.STATE_ERROR.code(), sync.exitCode(), sync.stderr());
        assertTrue(sync.stderr().contains("project read is incomplete, nothing was published: provider openspec did not "
                + "read CURRENT_SPECIFICATIONS=FAILED, REQUIREMENTS=FAILED, SCENARIOS=FAILED"), sync.stderr());
        assertTrue(sync.stderr().contains("openspec/specs/broken/spec.md: OpenSpec specification has no title"),
                sync.stderr());
        assertFalse(sync.stderr().contains(workspace.toString()), sync.stderr());
    }

    /**
     * The requirement a delta file could not normalize is named by the sync itself, in text and in JSON, not only
     * counted: the count said that something was skipped, never what. The CLI is where the operator fixes the files, so
     * it relays each diagnostic as produced, including a title the remote projection withholds ({@code Support TCP / UDP}).
     */
    @Test
    void aSyncNamesTheRequirementItSkippedAndTheFenceThatWasNeverClosed() throws Exception {
        Path data = tempDir.resolve("skipped-requirement-data");
        Path workspace = Files.createDirectories(tempDir.resolve("unclosed-openspec"));
        Files.createDirectories(workspace.resolve("openspec/specs/auth-session"));
        Files.createDirectories(workspace.resolve("openspec/changes/unclosed/specs/auth-session"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(workspace.resolve("openspec/specs/auth-session/spec.md"), """
                # Authentication Session Specification

                ## Purpose

                Describe the authenticated session.

                ## Requirements

                ### Requirement: Session expiration

                The system SHALL expire an authenticated session after 30 minutes of inactivity.

                #### Scenario: Expire an inactive session

                - **WHEN** no activity has occurred for 30 minutes
                - **THEN** the system SHALL require authentication again
                """);
        Files.writeString(workspace.resolve("openspec/changes/unclosed/proposal.md"), """
                # Proposal: Unclosed example

                ## Intent

                Show that a requirement after a fence that is never closed is named.
                """);
        Files.writeString(workspace.resolve("openspec/changes/unclosed/specs/auth-session/spec.md"), """
                # Delta

                ## REMOVED Requirements

                ### Requirement: Legacy session warning

                ```inline``` markers are gone

                ## Notes

                ### Requirement: Keep the audit trail
                The system SHALL keep the audit trail.

                ### Requirement: Support TCP / UDP
                The system SHALL support both transports.
                """);
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");

        Invocation text = invokeWithData(data, "sync", "--project", projectId);

        assertEquals(0, text.exitCode(), text.stderr());
        String source = "openspec/changes/unclosed/specs/auth-session/spec.md";
        assertTrue(text.stdout().contains("diagnostic=WARNING PARTIAL_INGESTION " + source
                + " {change=unclosed, line=11, provider=openspec, requirement=Keep the audit trail}"), text.stdout());
        assertTrue(text.stdout().contains("diagnostic=WARNING UNCLOSED_CODE_FENCE " + source
                + " {change=unclosed, fence=```, line=7, provider=openspec}"), text.stdout());
        assertTrue(text.stdout().contains("requirement=Support TCP / UDP}"),
                "the CLI relays what the remote projection withholds: " + text.stdout());
        assertFalse(text.stdout().contains("truncationReason="), text.stdout());

        Invocation json = invokeWithData(data, "--json", "sync", "--project", projectId, "--force");

        assertEquals(0, json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains("\"requirement\":\"Keep the audit trail\""), json.stdout());
        assertTrue(json.stdout().contains("\"code\":\"UNCLOSED_CODE_FENCE\""), json.stdout());
        assertTrue(json.stdout().contains("\"truncated\":false,\"truncationReason\":null"), json.stdout());
    }

    /**
     * A schema one line away from being read: the refusal names the schema, the file and the declaration in its
     * message, and the details of its diagnostic reach the error stream in both output modes, as they reach the output
     * of a sync that published.
     */
    @Test
    void aSyncRefusedForAnUnsupportedSchemaRelaysTheDetailsOfItsDiagnostic() throws Exception {
        Path data = tempDir.resolve("undeclared-parent-data");
        Path workspace = Files.createDirectories(tempDir.resolve("undeclared-parent"));
        Files.createDirectories(workspace.resolve("openspec/schemas/detailed-uml"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());
        assertEquals(0, add.exitCode(), add.stderr());
        String projectId = value(add.stdout(), "projectId");
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: detailed-uml\n");
        Files.writeString(workspace.resolve("openspec/schemas/detailed-uml/schema.yaml"), "name: detailed-uml\n");
        String sentence = "OpenSpec schema 'detailed-uml' is not supported: openspec/schemas/detailed-uml/schema.yaml "
                + "must declare 'derives: spec-driven'.";

        Invocation text = invokeWithData(data, "sync", "--project", projectId);

        assertEquals(CliExitCode.STATE_ERROR.code(), text.exitCode(), text.stderr());
        List<String> lines = text.stderr().lines().toList();
        assertEquals(2, lines.size(), text.stderr());
        assertTrue(lines.get(0).startsWith("MORPHEUS error [4]: project read is incomplete, nothing was published: "
                + "provider openspec returned no content; unread categories "), lines.get(0));
        assertTrue(lines.get(0).endsWith("; errors: " + sentence), lines.get(0));
        assertEquals("diagnostic=ERROR UNSUPPORTED_PROVIDER_SCHEMA - {provider=openspec, reason=no-declared-parent, "
                + "schema=detailed-uml, supportedSchema=spec-driven} " + sentence, lines.get(1));

        Invocation json = invokeWithData(data, "--json", "sync", "--project", projectId, "--force");

        assertEquals(CliExitCode.STATE_ERROR.code(), json.exitCode(), json.stderr());
        assertEquals(1, json.stderr().lines().count(), json.stderr());
        assertTrue(json.stderr().startsWith("{\"exitCode\":4,\"code\":\"STATE_ERROR\",\"message\":"), json.stderr());
        assertTrue(json.stderr().contains("\"diagnostics\":{\"items\":[{\"code\":\"UNSUPPORTED_PROVIDER_SCHEMA\""),
                json.stderr());
        assertTrue(json.stderr().contains("\"reason\":\"no-declared-parent\""), json.stderr());
        assertTrue(json.stderr().contains("\"schema\":\"detailed-uml\""), json.stderr());
        assertTrue(json.stderr().contains("\"supportedSchema\":\"spec-driven\""), json.stderr());
        assertTrue(json.stderr().contains("must declare 'derives: spec-driven'."), json.stderr());
    }

    /**
     * A directory that no packaged provider supports is not registered: the refusal carries its code, says why the
     * provider that recognized the sources refused them, and persists nothing.
     */
    @Test
    void aRegistrationRefusedForAnUnsupportedWorkspaceNamesTheCodeAndWhyAndPersistsNothing() throws Exception {
        Path data = tempDir.resolve("refused-registration-data");
        Path workspace = Files.createDirectories(tempDir.resolve("refused-registration"));
        Invocation empty = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), empty.exitCode(), empty.stderr());
        assertTrue(empty.stderr().contains("NO_PROVIDER_FOUND: no packaged provider supports this workspace"),
                empty.stderr());

        Files.createDirectories(workspace.resolve("openspec/schemas/detailed-uml"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: detailed-uml\n");
        Files.writeString(workspace.resolve("openspec/schemas/detailed-uml/schema.yaml"), "name: detailed-uml\n");
        Invocation unsupported = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());

        assertEquals(CliExitCode.STATE_ERROR.code(), unsupported.exitCode(), unsupported.stderr());
        assertTrue(unsupported.stderr().contains("OpenSpec schema 'detailed-uml' is not supported: "
                + "openspec/schemas/detailed-uml/schema.yaml must declare 'derives: spec-driven'."),
                unsupported.stderr());
        assertTrue(invokeWithData(data, "projects", "list").stdout().contains("No projects registered."));
    }

    /**
     * A Structured Markdown workspace is registered with that provider, and its sync publishes through it: the
     * requirements of the Markdown source are read, where the OpenSpec reader would find none.
     */
    @Test
    void aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider() throws Exception {
        Path data = tempDir.resolve("markdown-data");
        Path workspace = Files.createDirectories(tempDir.resolve("markdown-workspace/morpheus")).getParent();
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("morpheus/specification.md"),
                workspace.resolve("morpheus/specification.md"));

        Invocation add = invokeWithData(data, "projects", "add", "--workspace", workspace.toString());

        assertEquals(0, add.exitCode(), add.stderr());
        assertEquals("structured-markdown", value(add.stdout(), "provider"));
        assertEquals("", value(add.stdout(), "otherProviders"));
        String projectId = value(add.stdout(), "projectId");

        Invocation sync = invokeWithData(data, "sync", "--project", projectId);

        assertEquals(0, sync.exitCode(), sync.stderr());
        assertEquals("true", value(sync.stdout(), "published"));
        assertTrue(Integer.parseInt(value(sync.stdout(), "requirements")) > 0, sync.stdout());
        assertTrue(invokeWithData(data, "projects", "list").stdout().contains("structured-markdown"));

        Invocation unchanged = invokeWithData(data, "sync", "--project", projectId);
        assertEquals(0, unchanged.exitCode(), unchanged.stderr());
        assertEquals("false", value(unchanged.stdout(), "published"));

        Path source = workspace.resolve("morpheus/specification.md");
        Files.writeString(source, Files.readString(source) + "\nA sentence added after the first sync.\n");
        Invocation changed = invokeWithData(data, "sync", "--project", projectId);

        assertEquals(0, changed.exitCode(), changed.stderr());
        assertEquals("true", value(changed.stdout(), "published"),
                "the source of a Structured Markdown project is scanned under the directory its provider states");
    }

    @Test
    void aProjectWhoseProviderTheLauncherDoesNotPackageIsRefusedWithTheProvidersItPackages() throws Exception {
        Path data = Files.createDirectory(tempDir.resolve("retired-data"));
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteOperationRuntime runtime =
                     SqliteOperationRuntime.open(data.resolve("morpheus.db"), OperationalRecorder.noop())) {
            runtime.snapshots().putProject(new ProjectStoreEntry(projectId,
                    SourceLocator.file(tempDir.resolve("retired-workspace").toString()), new ProviderId("retired")));
        }

        for (Invocation refused : List.of(
                invokeWithData(data, "sync", "--project", projectId.toString()),
                invokeWithData(data, "analyze-change", "--project", projectId.toString(),
                        "--change", DomainIdentity.generate().toString()))) {
            assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), refused.stderr());
            assertTrue(refused.stderr().contains("the provider of this project is not packaged by this launcher: retired"
                    + "; packaged providers: openspec, structured-markdown"), refused.stderr());
            assertFalse(refused.stderr().contains("retired-workspace"), refused.stderr());
        }
    }

    private Invocation invokeWithData(Path data, String... command) {
        String[] args = new String[command.length + 2];
        args[0] = "--data-dir";
        args[1] = data.toString();
        System.arraycopy(command, 0, args, 2, command.length);
        return invoke(args);
    }

    private Invocation invoke(String... args) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            int exitCode = MorpheusMain.run(
                    OperationalRuntime.of(OperationalLogMode.OFF),
                    args,
                    out,
                    err,
                    Map.of(),
                    properties(System.getProperty("os.name"), tempDir.resolve("home")));
            return new Invocation(
                    exitCode,
                    outBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                    errBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"));
        }
    }

    private Invocation invokeTheHelpBranch(String... args) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            int exitCode = new MorpheusCli(OperationalRuntime.of(OperationalLogMode.OFF)).run(
                    args,
                    out,
                    err,
                    Map.of(),
                    properties(System.getProperty("os.name"), tempDir.resolve("home")));
            return new Invocation(
                    exitCode,
                    outBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                    errBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"));
        }
    }

    private Properties properties(String osName, Path home) {
        Properties properties = new Properties();
        properties.setProperty("os.name", osName);
        properties.setProperty("user.home", home.toString());
        return properties;
    }

    private String value(String output, String key) {
        String prefix = key + "=";
        return output.lines().filter(line -> line.startsWith(prefix)).findFirst()
                .map(line -> line.substring(prefix.length()).trim())
                .orElseThrow(() -> new AssertionError("missing " + key + " in output: " + output));
    }

    private String firstIdLine(String output) {
        return output.lines()
                .filter(line -> !line.startsWith("snapshotId="))
                .filter(line -> !line.isBlank())
                .findFirst()
                .map(line -> line.split("\\t", 2)[0])
                .orElseThrow(() -> new AssertionError("missing item line in output: " + output));
    }

    private record Invocation(int exitCode, String stdout, String stderr) {}
}
