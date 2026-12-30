package com.morpheus.api;

import com.morpheus.api.remote.RemoteAnalysisServer;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A remote caller of the analysis of a change learns no location of the server, and reads nothing outside the roots the
 * server allows, whether the directory is there or not.
 *
 * <p>Each project is published inside the allowed root, then registered again at the location under test, so that the
 * refusal comes from that location and not from a missing snapshot.</p>
 */
class MorpheusChangeAnalysisDisclosureTest {
    @TempDir
    Path temp;

    private final ApiTestSupport http = new ApiTestSupport();
    private final List<Path> read = new CopyOnWriteArrayList<>();
    private Path root;
    private Path workspace;
    private RemoteAnalysisServer server;
    private String project;
    private String change;

    @BeforeEach
    void publishAProjectInsideTheAllowedRoot() throws Exception {
        root = Files.createDirectory(temp.resolve("allowed"));
        workspace = http.copyFixture("openspec-basic", root.resolve("project"));
        server = RemoteAnalysisServer.start(temp, root, read::add);
        HttpResponse<String> created = server.asWriter(
                "POST", "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
        assertEquals(201, created.statusCode(), created.body());
        project = http.field(created.body(), "projectId");
        HttpResponse<String> sync = server.asWriter("POST", "/projects/" + project + "/sync");
        assertEquals(200, sync.statusCode(), sync.body());
        change = http.field(server.asReader("GET", "/projects/" + project + "/changes").body(), "id");
        read.clear();
    }

    @AfterEach
    void stopTheServer() {
        server.close();
    }

    @Test
    void everySourceOfAnAnalysisIsRelativeToTheWorkspace() throws Exception {
        HttpResponse<String> answer = analysis();

        assertEquals(200, answer.statusCode(), answer.body());
        List<String> sources = new ArrayList<>();
        collectSources(JsonMapper.builder().build().readTree(answer.body()), sources);
        assertFalse(sources.isEmpty(), answer.body());
        for (String source : sources) {
            assertTrue(source.startsWith("file:openspec/"), source);
        }
        assertNamesNoServerPath(answer);
    }

    @Test
    void anAnalysisThenARefusalLeaveEveryRowAsItWas() throws Exception {
        Map<String, List<String>> before = DatabaseRows.of(server.database());

        assertEquals(200, analysis().statusCode());
        HttpResponse<String> refused = server.asWriter("GET",
                "/projects/" + project + "/changes/01900000-0000-7000-8000-000000000001/analysis");

        assertEquals(404, refused.statusCode(), refused.body());
        assertNamesNoServerPath(refused);
        assertEquals(before, DatabaseRows.of(server.database()));
    }

    @Test
    void aDirectoryOutsideTheAllowedRootsIsRefusedAsBySyncWhetherItExistsOrNot() throws Exception {
        http.copyFixture("openspec-basic", temp.resolve("outside"));

        assertRefusedAsBySync("workspace is outside the server-configured allowed roots",
                temp.resolve("outside"), temp.resolve("never-created"));
    }

    @Test
    void aSymbolicLinkInsideAnAllowedRootIsRefusedAsBySyncWhateverItLeadsTo() throws Exception {
        http.copyFixture("openspec-basic", temp.resolve("outside/project"));
        assumeTrue(AllowedWorkspaceRootsTest.createSymlink(root.resolve("linked"), temp.resolve("outside")),
                "symbolic links cannot be created in this environment");

        assertRefusedAsBySync("symbolic workspace path is not allowed",
                root.resolve("linked"), root.resolve("linked/project"), root.resolve("linked/missing"));
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void aJunctionInsideAnAllowedRootIsRefusedAsBySyncWhateverItLeadsTo() throws Exception {
        http.copyFixture("openspec-basic", temp.resolve("outside/project"));
        AllowedWorkspaceRootsTest.createJunction(root.resolve("linked"), temp.resolve("outside"));

        assertRefusedAsBySync("symbolic workspace path is not allowed",
                root.resolve("linked"), root.resolve("linked/project"), root.resolve("linked/missing"));
    }

    @Test
    void aDirectoryGoneFromItsAllowedRootIsAStateConflictWithoutItsPath() throws Exception {
        Files.move(workspace, root.resolve("moved"));

        HttpResponse<String> refused = analysis();

        assertEquals(409, refused.statusCode(), refused.body());
        assertEquals("project workspace is no longer a directory: " + project, http.field(refused.body(), "message"));
        assertNamesNoServerPath(refused);
        assertEquals(List.of(), read);
    }

    @Test
    void anIncompleteReadNamesItsFilesRelativeToTheWorkspace() throws Exception {
        writeAnUnreadableProposalFor("add-remember-me");

        HttpResponse<String> refused = analysis();

        assertEquals(409, refused.statusCode(), refused.body());
        assertTrue(refused.body().contains("CHANGES="), refused.body());
        assertTrue(refused.body().contains("openspec/changes/add-remember-me/proposal.md"), refused.body());
        assertNamesNoServerPath(refused);
    }

    /** The bound is the one of every relayed text: past it the refusal keeps its status and gives its type alone. */
    @Test
    void anIncompleteReadTooLongToRelayIsNamedByItsType() throws Exception {
        for (int file = 1; file <= 5; file++) {
            writeAnUnreadableProposalFor("add-a-change-whose-name-is-long-enough-to-fill-the-text-of-a-refusal-" + file);
        }

        HttpResponse<String> refused = analysis();

        assertEquals(409, refused.statusCode(), refused.body());
        assertEquals("STATE_CONFLICT", http.field(refused.body(), "code"));
        assertEquals("IncompleteProjectReadException", http.field(refused.body(), "message"));
        assertNamesNoServerPath(refused);
    }

    private void writeAnUnreadableProposalFor(String name) throws IOException {
        Path directory = Files.createDirectories(workspace.resolve("openspec/changes").resolve(name));
        Files.write(directory.resolve("proposal.md"), new byte[] {(byte) 0xC3, 0x28});
    }

    private void assertRefusedAsBySync(String message, Path... locations) throws Exception {
        for (Path location : locations) {
            registerAt(location);

            HttpResponse<String> refused = analysis();
            HttpResponse<String> sync = server.asWriter("POST", "/projects/" + project + "/sync");

            assertEquals(400, refused.statusCode(), refused.body());
            assertEquals(message, http.field(refused.body(), "message"), location.toString());
            assertEquals(sync.statusCode(), refused.statusCode());
            assertEquals(sync.body(), refused.body());
            assertNamesNoServerPath(refused);
        }
        assertEquals(List.of(), read, "no source is read before the directory is admitted");
    }

    private void registerAt(Path location) throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + server.database());
             PreparedStatement update = connection.prepareStatement("UPDATE projects SET root_value = ? WHERE id = ?")) {
            update.setString(1, SourceLocator.file(location.toString()).value());
            update.setString(2, project);
            assertEquals(1, update.executeUpdate());
        }
    }

    private HttpResponse<String> analysis() throws Exception {
        return server.asWriter("GET", "/projects/" + project + "/changes/" + change + "/analysis");
    }

    private void assertNamesNoServerPath(HttpResponse<String> answer) {
        assertFalse(answer.body().contains(temp.getFileName().toString()), answer.body());
    }

    private static void collectSources(JsonNode node, List<String> sources) {
        if (node.isObject() && node.has("source") && node.get("source").isString()) {
            sources.add(node.get("source").asString());
        }
        node.forEach(child -> collectSources(child, sources));
    }
}
