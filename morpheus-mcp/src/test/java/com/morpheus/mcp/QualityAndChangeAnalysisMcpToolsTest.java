package com.morpheus.mcp;

import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.ProjectRegistration;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.mcp.server.MorpheusMcpServer;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an MCP client reads of the quality of a snapshot and of the impact of a change, and that neither writes. */
class QualityAndChangeAnalysisMcpToolsTest {
    @TempDir
    Path temporaryDirectory;

    private final ScriptedWorkspaceProvider provider = new ScriptedWorkspaceProvider();
    private Path database;
    private Path workspace;
    private String projectId;

    @BeforeEach
    void aSynchronizedProjectWithTwoRequirementsAndAChangeThatAddsAThird() throws IOException {
        database = temporaryDirectory.resolve("analysis.db").toAbsolutePath().normalize();
        workspace = temporaryDirectory.resolve("workspace").toAbsolutePath().normalize();
        ScriptedWorkspaceProvider.write(workspace, "expire", "refresh");
        ScriptedWorkspaceProvider.propose(workspace, "revoke");
        projectId = register(workspace).id().toString();
        answered("sync_project", Map.of("projectId", projectId));
    }

    // get_quality_report --------------------------------------------------------------------------

    @Test
    void theReportCarriesItsMetricsWholeAndItsFindingsByPage() throws IOException {
        Map<String, Object> whole = answered("get_quality_report", Map.of("projectId", projectId));

        assertEquals(Set.of("query", "snapshot", "metrics", "findings"), whole.keySet());
        assertEquals("get_quality_report", ((Map<?, ?>) whole.get("query")).get("operation"));
        assertEquals(2, ((Map<?, ?>) whole.get("metrics")).get("totalRequirements"));
        Map<?, ?> findings = (Map<?, ?>) whole.get("findings");
        int total = ((List<?>) findings.get("items")).size();
        assertTrue(total > 1, () -> "the fixture raises too few findings to page: " + whole);
        assertEquals(((Map<?, ?>) whole.get("metrics")).get("totalFindings"), findings.get("totalMatches"));
        assertEquals(false, findings.get("hasMore"));

        Map<?, ?> first = findings(Map.of("projectId", projectId, "limit", 1));
        Map<?, ?> rest = findings(Map.of("projectId", projectId, "offset", 1));

        assertEquals(true, first.get("hasMore"));
        assertEquals(total, first.get("totalMatches"));
        assertEquals(findings.get("items"), Stream.of(first, rest)
                .flatMap(page -> ((List<?>) page.get("items")).stream()).toList());
    }

    /** The scripted provider publishes no scenario, as a provider that does not read them would. */
    @Test
    void withoutAnObservedScenarioTheReportGivesNoCoverageAndBlamesNoRequirement() throws IOException {
        Map<?, ?> metrics = (Map<?, ?>) answered("get_quality_report", Map.of("projectId", projectId)).get("metrics");

        assertEquals(0, metrics.get("totalScenarios"));
        assertTrue(metrics.containsKey("scenarioCoverageRatio"), metrics.toString());
        assertNull(metrics.get("scenarioCoverageRatio"));
        assertEquals("NO_SCENARIO_OBSERVED", metrics.get("scenarioCoverageStatus"));
        assertFalse(((Map<?, ?>) metrics.get("findingsByCode")).containsKey("REQUIREMENT_WITHOUT_SCENARIO"),
                metrics.toString());
    }

    @Test
    void theReportIsReadFromTheSnapshotWithoutTheWorkspaceAndWritesNothing()throws IOException {
        Files.delete(workspace.resolve(ScriptedWorkspaceProvider.SOURCE));
        int reads = provider.reads;
        Path before = Files.copy(database, temporaryDirectory.resolve("before.db"));

        answered("get_quality_report", Map.of("projectId", projectId));

        assertEquals(reads, provider.reads);
        assertEquals(-1L, Files.mismatch(before, database), "the database file changed");
    }

    @Test
    void aProjectWithoutASnapshotIsToldSoByBothTools() throws IOException {
        Path empty = Files.createDirectory(temporaryDirectory.resolve("never-synchronized"));
        String unsynchronized = register(empty).id().toString();
        int reads = provider.reads;

        assertEquals("project has no ACTIVE snapshot: " + unsynchronized,
                refused("get_quality_report", Map.of("projectId", unsynchronized)));
        assertEquals("project has no ACTIVE snapshot: " + unsynchronized,
                refused("analyze_change", Map.of("projectId", unsynchronized, "changeId", McpToolCall.ABSENT_PROJECT_ID)));
        assertEquals(reads, provider.reads, "a workspace was read with no baseline to compare it with");

        Files.delete(empty);
        assertEquals("project has no ACTIVE snapshot: " + unsynchronized,
                refused("analyze_change", Map.of("projectId", unsynchronized, "changeId", McpToolCall.ABSENT_PROJECT_ID)),
                "the missing baseline is said before the missing directory, as the CLI does");
    }

    @Test
    void anUnknownProjectIsNamedByBothTools() {
        String absent = McpToolCall.ABSENT_PROJECT_ID;

        assertEquals("project not found: " + absent, refused("get_quality_report", Map.of("projectId", absent)));
        assertEquals("project not found: " + absent,
                refused("analyze_change", Map.of("projectId", absent, "changeId", absent)));
    }

    // analyze_change ------------------------------------------------------------------------------

    @Test
    void aRequirementTheDatabaseDoesNotKnowIsAnalyzedUnderItsKeyAndNothingIsWritten() throws IOException {
        ScriptedWorkspaceProvider.propose(workspace, "revoke", "audit");
        Path before = Files.copy(database, temporaryDirectory.resolve("before.db"));

        Map<String, Object> analysis = answered("analyze_change",
                Map.of("projectId", projectId, "changeId", changeId()));

        assertEquals("analyze_change", ((Map<?, ?>) analysis.get("metadata")).get("operation"));
        assertEquals(2, ((Map<?, ?>) analysis.get("summary")).get("addedRequirements"));
        assertEquals(Set.of("revoke", "audit"), Set.copyOf(((List<?>) analysis.get("requirementImpacts")).stream()
                .map(impact -> ((Map<?, ?>) impact).get("key")).toList()));
        assertEquals(-1L, Files.mismatch(before, database), "the database file changed");
    }

    @Test
    void aChangeTheWorkspaceDoesNotHoldIsNamed() {
        String absent = McpToolCall.ABSENT_PROJECT_ID;

        String refusal = refused("analyze_change", Map.of("projectId", projectId, "changeId", absent));

        assertTrue(refusal.contains(absent), refusal);
        assertTrue(refusal.contains("change"), refusal);
    }

    @Test
    void aChangeThatWritesOneRequirementUnderTwoSectionsIsRefusedByTheRequirementAndNothingIsWritten() throws IOException {
        String changeId = changeId();
        ScriptedWorkspaceProvider.propose(workspace, "revoke", ScriptedWorkspaceProvider.MODIFIED + "revoke");
        Path before = Files.copy(database, temporaryDirectory.resolve("before.db"));

        assertEquals("change " + changeId + " has more than one delta for the requirement revoke (ADDED, MODIFIED); write one",
                refused("analyze_change", Map.of("projectId", projectId, "changeId", changeId)));
        assertEquals(-1L, Files.mismatch(before, database), "the database file changed");
    }

    @Test
    void aDepthOrAPageOutOfBoundsIsRefusedBeforeTheDatabaseIsOpened() throws IOException {
        Files.delete(database);
        int reads = provider.reads;

        for (int depth : List.of(0, 21)) {
            assertEquals("depth must be an integer between 1 and 20 when present", refused("analyze_change",
                    Map.of("projectId", projectId, "changeId", McpToolCall.ABSENT_PROJECT_ID, "depth", depth)));
        }
        assertEquals("limit must be an integer between 1 and 100 when present",
                refused("get_quality_report", Map.of("projectId", projectId, "limit", 101)));
        assertFalse(Files.exists(database), "the database was opened to refuse an argument");
        assertEquals(reads, provider.reads);
    }

    @Test
    void aReadTheProviderRefusesCarriesItsErrorsWithoutAPathOfTheServer() throws IOException {
        String changeId = changeId();
        provider.refusal = List.of(new Diagnostic(DiagnosticCode.INVALID_SOURCE, DiagnosticSeverity.ERROR,
                "change.txt is not readable", Map.of("line", "3"),
                Optional.of(workspace.resolve(ScriptedWorkspaceProvider.CHANGE).toString())));

        String refusal = refused("analyze_change", Map.of("projectId", projectId, "changeId", changeId));

        assertTrue(refusal.contains("change.txt is not readable"), refusal);
        assertTrue(refusal.contains("INVALID_SOURCE"), refusal);
        assertNamesNoServerPath(refusal);

        provider.refusal = List.of();
        provider.failure = new IllegalStateException("cannot read " + workspace);
        assertEquals("IllegalStateException",
                refused("analyze_change", Map.of("projectId", projectId, "changeId", changeId)));
    }

    /**
     * The tool answers the whole family of a refused state. A collision stands for it here because a provider made for
     * the test raises it: the identities of an analysis are read without being recorded, and that never raises one.
     */
    @Test
    void anIdentityCollisionDuringTheAnalysisIsAToolResult() throws IOException {
        String changeId = changeId();
        provider.failure = new IdentityCollisionException("one key, two identities");

        assertEquals("one key, two identities",
                refused("analyze_change", Map.of("projectId", projectId, "changeId", changeId)));
    }

    @Test
    void aWorkspaceThatCannotBeReadIsRefusedByTheProjectItBelongsTo() throws IOException {
        String changeId = changeId();
        Files.delete(workspace.resolve(ScriptedWorkspaceProvider.SOURCE));
        Files.delete(workspace.resolve(ScriptedWorkspaceProvider.CHANGE));
        Files.delete(workspace.resolve("sources"));
        Files.delete(workspace);

        assertEquals("project workspace is no longer a directory: " + projectId
                + "; list_projects gives the path it was registered with",
                refused("analyze_change", Map.of("projectId", projectId, "changeId", changeId)));
    }

    @Test
    void aProviderTheLauncherDoesNotPackageIsNamedWithThePackagedOnes() {
        ProjectSpecificationId foreign = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore snapshots = new SqliteSpecificationKnowledgeStore(database)) {
            snapshots.putProject(new ProjectStoreEntry(foreign,
                    SourceLocator.file(temporaryDirectory.resolve("other").toString()), new ProviderId("absent-provider")));
        }

        String refusal = refused("analyze_change",
                Map.of("projectId", foreign.toString(), "changeId", McpToolCall.ABSENT_PROJECT_ID));

        assertEquals("the provider of this project is not packaged by this launcher: absent-provider"
                + "; packaged providers: scripted", refusal);
    }

    // ---------------------------------------------------------------------------------------------

    private String changeId() throws IOException {
        List<?> changes = (List<?>) answered("list_changes", Map.of("projectId", projectId)).get("items");
        return (String) ((Map<?, ?>) changes.getFirst()).get("id");
    }

    private Map<?, ?> findings(Map<String, Object> arguments) throws IOException {
        return (Map<?, ?>) answered("get_quality_report", arguments).get("findings");
    }

    private List<McpServerFeatures.SyncToolSpecification> served() {
        return MorpheusMcpServer.toolSpecifications(database, new ExternalReferenceResolverRegistry(List.of()),
                McpServerTestDefaults.unconfiguredTechnicalContext(), McpServerTestDefaults.deniedWriteCapability(),
                OperationalRecorder.noop(), provider.catalog());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> answered(String tool, Map<String, Object> arguments) throws IOException {
        McpSchema.CallToolResult result = McpToolCall.call(served(), tool, arguments);
        String text = McpToolCall.text(result);
        assertEquals(false, result.isError(), text);
        return McpJsonDefaults.getMapper().readValue(text, Map.class);
    }

    private String refused(String tool, Map<String, Object> arguments) {
        McpSchema.CallToolResult result = McpToolCall.call(served(), tool, arguments);
        String text = McpToolCall.text(result);
        assertEquals(true, result.isError(), text);
        return text;
    }

    private void assertNamesNoServerPath(String text) {
        String decoded = text.replace("\\\\", "\\");
        assertFalse(decoded.contains(temporaryDirectory.toString()), text);
        assertFalse(decoded.contains(temporaryDirectory.toString().replace('\\', '/')), text);
    }

    private ProjectStoreEntry register(Path directory) {
        try (SqliteSpecificationKnowledgeStore snapshots = new SqliteSpecificationKnowledgeStore(database)) {
            return new ProjectRegistration(snapshots, provider.catalog()).register(directory).project();
        }
    }
}
