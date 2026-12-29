package com.morpheus.mcp;

import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.identity.IdentityContinuityException;
import com.morpheus.application.operability.OperationalEventSink;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.ProjectRegistration;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.snapshot.SnapshotValidationException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.SyncStateConflictException;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an MCP client discovers and refreshes by itself: the registered projects, and the snapshot of one of them. */
class MorpheusProjectMcpToolsTest {
    @TempDir
    Path temporaryDirectory;

    private final ScriptedWorkspaceProvider provider = new ScriptedWorkspaceProvider();
    private final OperationalMetrics metrics = new OperationalMetrics();
    private Path database;
    private Path workspace;

    @BeforeEach
    void aWorkspaceWithTwoRequirements() throws IOException {
        database = temporaryDirectory.resolve("projects.db").toAbsolutePath().normalize();
        workspace = temporaryDirectory.resolve("workspace").toAbsolutePath().normalize();
        ScriptedWorkspaceProvider.write(workspace, "expire", "refresh");
    }

    // list_projects -------------------------------------------------------------------------------

    @Test
    void theRegisteredProjectsAreListedInTheOrderOfTheStoreWithTheirWorkspaceAndProvider() throws IOException {
        ProjectStoreEntry first = register(workspace);
        ProjectStoreEntry second = register(Files.createDirectory(temporaryDirectory.resolve("second")));

        Map<String, Object> page = answered("list_projects", Map.of());

        assertEquals(Stream.of(first, second).sorted((left, right) -> left.id().compareTo(right.id()))
                .map(MorpheusProjectMcpToolsTest::shown).toList(), page.get("items"));
        assertEquals(2, page.get("totalMatches"));
        assertEquals(false, page.get("hasMore"));
        assertEquals(java.util.Set.of("offset", "limit", "totalMatches", "hasMore", "items"), page.keySet());
    }

    @Test
    void aDatabaseWithoutAProjectAnswersAnEmptyPage() throws IOException {
        Map<String, Object> page = answered("list_projects", Map.of());

        assertEquals(List.of(), page.get("items"));
        assertEquals(0, page.get("totalMatches"));
    }

    @Test
    void twoPagesOfThreeProjectsNameEachProjectOnce() throws IOException {
        List<Object> registered = new ArrayList<>();
        for (String name : List.of("one", "two", "three")) {
            registered.add(register(Files.createDirectory(temporaryDirectory.resolve(name))).id().toString());
        }

        Map<String, Object> first = answered("list_projects", Map.of("limit", 2));
        Map<String, Object> second = answered("list_projects", Map.of("limit", 2, "offset", 2));

        assertEquals(true, first.get("hasMore"));
        assertEquals(false, second.get("hasMore"));
        assertEquals(3, first.get("totalMatches"));
        assertEquals(registered.stream().map(Object::toString).sorted().toList(),
                Stream.of(first, second).flatMap(page -> ids(page).stream()).toList());
    }

    @Test
    void listingReadsNoWorkspaceAndWritesNothing() throws IOException {
        ProjectStoreEntry project = register(workspace);
        Files.delete(workspace.resolve(ScriptedWorkspaceProvider.SOURCE));
        Path before = Files.copy(database, temporaryDirectory.resolve("before.db"));

        Map<String, Object> page = answered("list_projects", Map.of());

        assertEquals(List.of(project.id().toString()), ids(page));
        assertEquals(-1L, Files.mismatch(before, database), "the database file changed");
        assertEquals(0, provider.reads);
    }

    @Test
    void aPageOutOfBoundsIsRefusedBeforeTheDatabaseIsOpened() {
        assertEquals("limit must be an integer between 1 and 100 when present",
                refused("list_projects", Map.of("limit", 0)));
        assertFalse(Files.exists(database), "the database was opened to refuse an argument");
    }

    // sync_project --------------------------------------------------------------------------------

    @Test
    void theFirstSynchronizationPublishesTheRegisteredWorkspaceAndTheReadToolsSeeIt() throws IOException {
        String projectId = register(workspace).id().toString();

        Map<String, Object> receipt = answered("sync_project", Map.of("projectId", projectId, "revision", "abc123"));

        assertEquals(true, receipt.get("published"));
        assertEquals("FULL_REBUILD", receipt.get("mode"));
        assertEquals("FORCED", receipt.get("fullRebuildReason"));
        assertEquals(projectId, receipt.get("projectId"));
        assertEquals(1, receipt.get("sourceCount"));
        assertEquals(2, receipt.get("requirementCount"));
        assertEquals(0, receipt.get("diagnosticCount"));
        assertEquals(java.util.Set.of("projectId", "snapshotId", "mode", "fullRebuildReason", "unattachedRevision",
                "sourceCount", "requirementCount", "traceabilityLinkCount", "archivedChangesLeftOut", "diagnosticCount", "published",
                "diagnostics"), receipt.keySet());
        assertEquals(2, answered("find_requirements", Map.of("projectId", projectId)).get("totalMatches"));
        Map<String, Object> status = answered("get_sync_status", Map.of("projectId", projectId));
        assertEquals("FRESH", status.get("state"));
        assertEquals("abc123", status.get("sourceRevision"));
    }

    @Test
    void aChangedWorkspaceIsPublishedAndAnUnchangedOneIsNot() throws IOException {
        String projectId = register(workspace).id().toString();
        Map<String, Object> first = answered("sync_project", Map.of("projectId", projectId));

        Map<String, Object> unchanged = answered("sync_project", Map.of("projectId", projectId));
        assertEquals(false, unchanged.get("published"));
        assertEquals("INCREMENTAL", unchanged.get("mode"));
        assertEquals("none", unchanged.get("fullRebuildReason"));
        assertEquals(first.get("snapshotId"), unchanged.get("snapshotId"));
        assertEquals(2, unchanged.get("requirementCount"));
        assertEquals(1, provider.reads, "an unchanged workspace is not read again");

        ScriptedWorkspaceProvider.write(workspace, "expire", "refresh", "revoke");
        Map<String, Object> changed = answered("sync_project", Map.of("projectId", projectId));
        assertEquals(true, changed.get("published"));
        assertEquals("INCREMENTAL_EXECUTOR_UNAVAILABLE", changed.get("fullRebuildReason"));
        assertNotEquals(first.get("snapshotId"), changed.get("snapshotId"));
        assertEquals(1, answered("find_requirements", Map.of("projectId", projectId, "query", "revoke")).get("totalMatches"));
    }

    @Test
    void theDiagnosticsOfTheReadAreRelayedAsTheyWereProduced() throws IOException {
        String projectId = register(workspace).id().toString();
        String source = workspace.resolve(ScriptedWorkspaceProvider.SOURCE).toString();
        provider.warnings = List.of(new Diagnostic(DiagnosticCode.PARTIAL_INGESTION, DiagnosticSeverity.WARNING,
                "one heading was skipped", Map.of(), Optional.of(source)));

        Map<String, Object> receipt = answered("sync_project", Map.of("projectId", projectId));

        assertEquals(1, receipt.get("diagnosticCount"));
        Map<?, ?> relayed = (Map<?, ?>) ((List<?>) ((Map<?, ?>) receipt.get("diagnostics")).get("items")).getFirst();
        assertEquals(source, relayed.get("source"));
    }

    @Test
    void anUnknownProjectIsNamedAndNothingIsPublished() throws IOException {
        String absent = McpToolCall.ABSENT_PROJECT_ID;

        assertEquals("project not found: " + absent, refused("sync_project", Map.of("projectId", absent)));
        assertEquals(List.of(), answered("list_projects", Map.of()).get("items"));
    }

    @Test
    void aBlankRevisionIsRefusedBeforeTheDatabaseIsOpened() {
        assertEquals("revision must be a non-blank string when present",
                refused("sync_project", Map.of("projectId", McpToolCall.ABSENT_PROJECT_ID, "revision", " ")));
        assertFalse(Files.exists(database), "the database was opened to refuse an argument");
    }

    @Test
    void aReadTheProviderRefusesCarriesItsErrorsAndLeavesTheActiveSnapshot() throws IOException {
        String projectId = register(workspace).id().toString();
        Object active = answered("sync_project", Map.of("projectId", projectId)).get("snapshotId");
        ScriptedWorkspaceProvider.write(workspace, "broken");
        provider.refusal = List.of(new Diagnostic(DiagnosticCode.INVALID_SOURCE, DiagnosticSeverity.ERROR,
                "requirements.txt is not readable", Map.of("line", "3"),
                Optional.of(workspace.resolve(ScriptedWorkspaceProvider.SOURCE).toString())));

        String refusal = refused("sync_project", Map.of("projectId", projectId));

        assertTrue(refusal.startsWith("project read is incomplete, nothing was published: provider scripted"), refusal);
        assertTrue(refusal.contains("requirements.txt is not readable"), refusal);
        assertTrue(refusal.contains("INVALID_SOURCE"), refusal);
        assertTrue(refusal.contains("\"line\":\"3\""), refusal);
        assertNamesNoServerPath(refusal);
        assertEquals(active, snapshotRead(projectId));
        assertEquals("REBUILD_REQUIRED", answered("get_sync_status", Map.of("projectId", projectId)).get("state"));
    }

    @Test
    void anIncompleteScanNamesItsFailuresWithoutThePathOfTheServer() throws IOException {
        String projectId = register(workspace).id().toString();
        Object active = answered("sync_project", Map.of("projectId", projectId)).get("snapshotId");
        Files.delete(workspace.resolve(ScriptedWorkspaceProvider.SOURCE));
        Files.delete(workspace.resolve("sources"));

        String refusal = refused("sync_project", Map.of("projectId", projectId));

        assertTrue(refusal.startsWith("source scan is incomplete: [SOURCE_ROOT_MISSING"), refusal);
        assertNamesNoServerPath(refusal);
        assertEquals(active, snapshotRead(projectId));
    }

    @Test
    void aWorkspaceThatIsNoLongerADirectoryIsRefusedByTheProjectItBelongsTo() throws IOException {
        Path removed = Files.createDirectory(temporaryDirectory.resolve("removed"));
        String projectId = register(removed).id().toString();
        Files.delete(removed);

        assertEquals("project workspace is no longer a directory: " + projectId
                + "; list_projects gives the path it was registered with",
                refused("sync_project", Map.of("projectId", projectId)));
    }

    @Test
    void aProjectWhoseRootIsNotALocalDirectoryIsRefused() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        store(new ProjectStoreEntry(projectId, new SourceLocator("git", "specs"), new ProviderId("scripted")));

        assertEquals("project workspace is not a local directory: " + projectId + " is registered with the scheme git",
                refused("sync_project", Map.of("projectId", projectId.toString())));
    }

    @Test
    void aProviderTheLauncherDoesNotPackageIsNamedWithThePackagedOnesAndNothingIsRead() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        store(new ProjectStoreEntry(projectId, SourceLocator.file(workspace.toString()), new ProviderId("absent-provider")));

        String refusal = refused("sync_project", Map.of("projectId", projectId.toString()));

        assertEquals("the provider of this project is not packaged by this launcher: absent-provider"
                + "; packaged providers: scripted", refusal);
        assertEquals(0, provider.reads);
    }

    /** Each named failure of a synchronization is a tool result, and one that names a path of the server loses it. */
    @Test
    void everyNamedFailureOfASynchronizationIsAToolResultThatNamesNoServerPath() throws IOException {
        String projectId = register(workspace).id().toString();
        for (RuntimeException named : List.of(
                new IllegalStateException("the baseline cannot be read"),
                new SyncStateConflictException(projectId, 1, 2),
                new IdentityCollisionException("one key, two identities"),
                new IdentityContinuityException("no declared rename"),
                new SnapshotValidationException("the candidate is refused", new IllegalStateException("cause")))) {
            provider.failure = named;

            assertEquals(named.getMessage(), refused("sync_project", Map.of("projectId", projectId)));
        }
        provider.failure = new IllegalStateException("cannot read " + workspace);

        assertEquals("IllegalStateException", refused("sync_project", Map.of("projectId", projectId)));
    }

    @Test
    void aPublicationIsCountedOnTheRecorderOfTheProcess() throws IOException {
        String projectId = register(workspace).id().toString();

        answered("sync_project", Map.of("projectId", projectId));

        assertEquals(1L, metrics.snapshot().counters().get("snapshot.publish.success"));
    }

    // ---------------------------------------------------------------------------------------------

    private List<McpServerFeatures.SyncToolSpecification> served() {
        return MorpheusMcpServer.toolSpecifications(database, new ExternalReferenceResolverRegistry(List.of()),
                McpServerTestDefaults.unconfiguredTechnicalContext(), McpServerTestDefaults.deniedWriteCapability(),
                new OperationalRecorder(OperationalEventSink.noop(), metrics), provider.catalog());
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

    private Object snapshotRead(String projectId) throws IOException {
        return answered("get_current_specification", Map.of("projectId", projectId)).get("snapshotId");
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

    private void store(ProjectStoreEntry project) {
        try (SqliteSpecificationKnowledgeStore snapshots = new SqliteSpecificationKnowledgeStore(database)) {
            snapshots.putProject(project);
        }
    }

    private static Map<String, Object> shown(ProjectStoreEntry project) {
        return Map.of("projectId", project.id().toString(), "workspace", project.rootLocator().value(),
                "provider", project.providerId().value());
    }

    private static List<Object> ids(Map<String, Object> page) {
        return ((List<?>) page.get("items")).stream().<Object>map(item -> ((Map<?, ?>) item).get("projectId")).toList();
    }
}
