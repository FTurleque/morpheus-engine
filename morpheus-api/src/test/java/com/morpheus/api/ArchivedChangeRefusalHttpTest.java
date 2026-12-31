package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the routes that assess one change of the current work answer when it is archived or absent. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ArchivedChangeRefusalHttpTest {
    private static final String ABSENT = "01900000-0000-7000-8000-000000000001";
    private static final List<String> ASSESSMENTS = List.of("/status", "/blocking-conditions");

    private final ApiTestSupport http = new ApiTestSupport();
    private MorpheusHttpServer server;
    private String changes;
    private String archived;

    @BeforeAll
    void publishAProjectWithAnArchivedChange(@TempDir Path directory) {
        server = MorpheusHttpServer.start(
                directory.resolve("archived-change.db"), "127.0.0.1", 0, ApiTestProviders.catalog());
        Path workspace = http.copyFixture("openspec-basic", directory.resolve("workspace"));
        String project = http.field(http.postJson(server, "/projects",
                "{\"workspace\":" + http.jsonString(workspace.toString()) + "}").body(), "projectId");
        ApiTestSupport.Response sync = http.post(server, "/projects/" + project + "/sync");
        assertEquals(200, sync.status(), sync.body());
        changes = "/projects/" + project + "/changes";
        archived = http.field(http.get(server, changes + "?archived=true").body(), "id");
    }

    @AfterAll
    void stopTheServer() {
        server.close();
    }

    @Test
    void theAssessmentOfAnArchivedChangeIsAStateConflictThatSaysItIsArchived() {
        assertEquals(200, http.get(server, changes + "/" + archived).status(), "the snapshot holds the change");

        for (String assessment : ASSESSMENTS) {
            ApiTestSupport.Response answer = http.get(server, changes + "/" + archived + assessment);

            assertEquals(409, answer.status(), answer.body());
            assertEquals("STATE_CONFLICT", http.field(answer.body(), "code"));
            assertEquals("change is archived: " + archived + "; only changes in progress are assessed",
                    http.field(answer.body(), "message"));
        }
    }

    @Test
    void theAssessmentOfAnAbsentChangeIsStillNotFound() {
        for (String assessment : ASSESSMENTS) {
            assertNotFound(ABSENT, http.get(server, changes + "/" + ABSENT + assessment));
        }
    }

    @Test
    void theOrchestrationAndTheTransitionOfAnArchivedChangeAreStillNotFound() {
        assertNotFound(archived, http.get(server, changes + "/" + archived + "/orchestration"));
        assertNotFound(archived, http.postJson(server, changes + "/" + archived + "/transition-check",
                "{\"fromState\":\"DRAFT\",\"targetState\":\"PROPOSED\"}"));
    }

    private void assertNotFound(String change, ApiTestSupport.Response answer) {
        assertEquals(404, answer.status(), answer.body());
        assertEquals("NOT_FOUND", http.field(answer.body(), "code"));
        assertTrue(answer.body().contains("change not found: " + change), answer.body());
    }
}
