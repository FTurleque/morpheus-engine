package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What {@code GET /projects/{projectId}/changes/{changeId}/analysis} answers on the local server: the change as the
 * workspace proposes it, compared with the ACTIVE snapshot, or a named refusal. Neither writes a row.
 */
class MorpheusChangeAnalysisHttpRouteTest {
    private static final String ABSENT = "01900000-0000-7000-8000-000000000001";
    private static final String ADDED_REQUIREMENT = """

            ### Requirement: Device listing

            The system SHALL list the devices that hold a persistent credential.

            #### Scenario: Two trusted devices

            - **GIVEN** two devices that hold a persistent credential
            - **WHEN** the user opens the list
            - **THEN** the system SHALL name both devices
            """;

    @TempDir
    Path temp;

    private final ApiTestSupport http = new ApiTestSupport();
    private final List<Path> read = new CopyOnWriteArrayList<>();
    private MorpheusHttpServer server;
    private Path database;
    private Path workspace;
    private String project;
    private String change;

    @BeforeEach
    void publishAProjectWithAChangeInProgress() {
        database = temp.resolve("analysis.db");
        server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.openSpecCalling(read::add));
        workspace = http.copyFixture("openspec-basic", temp.resolve("workspace"));
        project = register(workspace);
        ApiTestSupport.Response sync = http.post(server, "/projects/" + project + "/sync");
        assertEquals(200, sync.status(), sync.body());
        change = http.field(http.get(server, "/projects/" + project + "/changes").body(), "id");
        read.clear();
    }

    @AfterEach
    void stopTheServer() {
        server.close();
    }

    @Test
    void aDeltaEditedSinceTheLastSynchronizationIsComparedWithTheActiveSnapshotAndNothingIsWritten() throws Exception {
        Files.writeString(workspace.resolve("openspec/changes/add-remember-me/specs/auth-session/spec.md"),
                ADDED_REQUIREMENT, StandardOpenOption.APPEND);
        Map<String, List<String>> before = DatabaseRows.of(database);
        String active = http.field(http.get(server, "/projects/" + project).body(), "activeSnapshotId");

        JsonNode data = analysis("");

        assertEquals("analyze_change", data.get("metadata").get("operation").asString());
        assertEquals(change, data.get("change").get("id").asString());
        assertEquals(active, data.get("baselineSnapshot").get("snapshotId").asString());
        assertEquals("ACTIVE", data.get("baselineSnapshot").get("state").asString());
        assertEquals(3, data.get("summary").get("addedRequirements").asInt(), data.toString());
        assertTrue(data.toString().contains("\"key\":\"auth-session/device-listing\""), data.toString());
        assertEquals(before, DatabaseRows.of(database));
        assertEquals(active, http.field(http.get(server, "/projects/" + project).body(), "activeSnapshotId"));
        assertEquals(List.of(workspace), read);
    }

    @Test
    void theLargestDepthIsServedAndTheNextOneIsRefusedBeforeTheWorkspaceIsRead() {
        assertEquals(change, analysis("?depth=" + MorpheusApiService.MAX_DEPTH).get("change").get("id").asString());
        read.clear();

        for (int depth : List.of(0, MorpheusApiService.MAX_DEPTH + 1)) {
            assertRefused(400, "BAD_REQUEST", "depth must be between 1 and " + MorpheusApiService.MAX_DEPTH,
                    get(change, "?depth=" + depth));
        }
        assertEquals(List.of(), read);
    }

    @Test
    void aParameterOtherThanTheDepthIsRefusedAndHasNoEffect() {
        assertRefused(400, "BAD_REQUEST", "unknown query parameter: workspace",
                get(change, "?workspace=" + "elsewhere"));
        assertEquals(List.of(), read);
    }

    @Test
    void theRouteAcceptsGetAloneAndSaysSo() {
        ApiTestSupport.Response refused = http.post(server, path(change));

        assertEquals(405, refused.status(), refused.body());
        assertEquals("GET", refused.allow());
        assertEquals(List.of(), read);
    }

    @Test
    void aChangeTheWorkspaceDoesNotProposeOrArchivesIsNotFoundByItsIdentityAndNothingIsWritten() throws Exception {
        String archived = http.field(
                http.get(server, "/projects/" + project + "/changes?archived=true").body(), "id");
        Map<String, List<String>> before = DatabaseRows.of(database);

        for (String unknown : List.of(ABSENT, archived)) {
            assertRefused(404, "NOT_FOUND", "change not found in the workspace: " + unknown, get(unknown, ""));
        }
        assertEquals(before, DatabaseRows.of(database));
    }

    /** The change has no identity until a synchronization gives it one, so no caller can name it. */
    @Test
    void aChangeWrittenSinceTheLastSynchronizationIsNotFoundAndIsGivenNoIdentity() throws Exception {
        Path proposal = Files.createDirectories(workspace.resolve("openspec/changes/add-audit"));
        Files.writeString(proposal.resolve("proposal.md"), """
                # Proposal: Add audit

                ## Intent

                Record each authentication.
                """);
        Map<String, List<String>> before = DatabaseRows.of(database);

        assertRefused(404, "NOT_FOUND", "change not found in the workspace: " + ABSENT, get(ABSENT, ""));

        assertEquals(before, DatabaseRows.of(database));
        assertEquals(List.of(workspace), read);
    }

    @Test
    void aProjectThatWasNeverSynchronizedIsAStateConflictAndItsWorkspaceIsNotRead() {
        String unsynchronized = register(http.copyFixture("openspec-basic", temp.resolve("never-synchronized")));

        assertRefused(409, "STATE_CONFLICT", "project has no ACTIVE snapshot: " + unsynchronized,
                http.get(server, "/projects/" + unsynchronized + "/changes/" + change + "/analysis"));
        assertEquals(List.of(), read);
    }

    @Test
    void aProjectNobodyRegisteredIsNotFound() {
        assertRefused(404, "NOT_FOUND", "project not found: " + ABSENT,
                http.get(server, "/projects/" + ABSENT + "/changes/" + change + "/analysis"));
    }

    @Test
    void aChangeFileThatCannotBeReadRefusesTheAnalysisWithItsCategoryAndItsRelativeName() throws IOException {
        Files.write(workspace.resolve("openspec/changes/add-remember-me/proposal.md"), new byte[] {(byte) 0xC3, 0x28});

        ApiTestSupport.Response refused = get(change, "");

        assertEquals(409, refused.status(), refused.body());
        assertEquals("STATE_CONFLICT", http.field(refused.body(), "code"));
        assertTrue(refused.body().contains("CHANGES="), refused.body());
        assertTrue(refused.body().contains("openspec/changes/add-remember-me/proposal.md"), refused.body());
        assertFalse(refused.body().contains("requirementImpacts"), refused.body());
        assertNamesNoServerPath(refused.body());
    }

    @Test
    void aRequirementWrittenUnderTwoSectionsIsAStateConflictThatNamesIt() throws Exception {
        Files.writeString(workspace.resolve("openspec/changes/add-remember-me/specs/auth-session/spec.md"), """

                ### Requirement: Session expiration

                The system SHALL expire a session after an hour.
                """, StandardOpenOption.APPEND);
        Map<String, List<String>> before = DatabaseRows.of(database);

        assertRefused(409, "STATE_CONFLICT", "change " + change + " has more than one delta for the requirement"
                + " auth-session/session-expiration (ADDED, MODIFIED); write one", get(change, ""));
        assertEquals(before, DatabaseRows.of(database));
    }

    @Test
    void aWorkspaceThatIsGoneIsAStateConflictThatNamesTheProjectAndNotTheDirectory() throws IOException {
        Files.move(workspace, temp.resolve("moved"));

        ApiTestSupport.Response refused = get(change, "");

        assertRefused(409, "STATE_CONFLICT", "project workspace is no longer a directory: " + project, refused);
        assertNamesNoServerPath(refused.body());
        assertEquals(List.of(), read);
    }

    @Test
    void aProviderTheServerDoesNotPackageIsAStateConflictThatNamesThePackagedOnes() throws SQLException {
        ProjectSpecificationId foreign = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore projects = new SqliteSpecificationKnowledgeStore(database)) {
            projects.putProject(new ProjectStoreEntry(
                    foreign, SourceLocator.file(temp.resolve("retired").toString()), new ProviderId("retired")));
        }

        ApiTestSupport.Response refused =
                http.get(server, "/projects/" + foreign + "/changes/" + change + "/analysis");

        assertRefused(409, "STATE_CONFLICT", "the provider of this project is not packaged by this launcher: retired"
                + "; packaged providers: openspec", refused);
        assertNamesNoServerPath(refused.body());
        assertEquals(List.of(), read);
    }

    @Test
    void anIdentifierThatIsNoIdentityIsRefusedBeforeAnyRead() {
        for (String path : List.of("/projects/not-an-identity/changes/" + change + "/analysis", path("not-an-identity"))) {
            ApiTestSupport.Response refused = http.get(server, path);

            assertEquals(400, refused.status(), refused.body());
            assertEquals("BAD_REQUEST", http.field(refused.body(), "code"));
        }
        assertEquals(List.of(), read);
    }

    private JsonNode analysis(String query) {
        ApiTestSupport.Response answer = get(change, query);
        assertEquals(200, answer.status(), answer.body());
        assertNamesNoServerPath(answer.body());
        return JsonMapper.builder().build().readTree(answer.body()).get("data");
    }

    private ApiTestSupport.Response get(String changeId, String query) {
        return http.get(server, path(changeId) + query);
    }

    private String path(String changeId) {
        return "/projects/" + project + "/changes/" + changeId + "/analysis";
    }

    private void assertRefused(int status, String code, String message, ApiTestSupport.Response refused) {
        assertEquals(status, refused.status(), refused.body());
        assertEquals(code, http.field(refused.body(), "code"));
        assertEquals(message, http.field(refused.body(), "message"));
    }

    private void assertNamesNoServerPath(String body) {
        String slashed = body.replace("\\\\", "/");
        assertFalse(slashed.contains(temp.toString().replace('\\', '/')), body);
        assertFalse(slashed.contains(temp.getFileName().toString()), body);
    }

    private String register(Path directory) {
        ApiTestSupport.Response created = http.postJson(
                server, "/projects", "{\"workspace\":" + http.jsonString(directory.toString()) + "}");
        assertEquals(201, created.status(), created.body());
        return http.field(created.body(), "projectId");
    }
}
