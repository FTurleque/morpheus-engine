package com.morpheus.api.remote;

import com.morpheus.api.DatabaseRows;
import com.morpheus.api.RepositoryRoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The analysis of a change through the remote facade: it reads a whole workspace, unpublished files included, so
 * it needs the WRITE role, counts among the privileged requests and ends at the deadline of that role.
 */
class MorpheusRemoteChangeAnalysisHttpTest {
    private static final long WAIT_SECONDS = 60;

    @TempDir
    Path temp;

    private final AtomicInteger reads = new AtomicInteger();
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private volatile boolean held;
    private RemoteAnalysisServer server;
    private String project;
    private String change;

    @BeforeEach
    void publishAProjectWithAChangeInProgress() throws Exception {
        Path root = Files.createDirectory(temp.resolve("allowed"));
        Path workspace = root.resolve("project");
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        server = RemoteAnalysisServer.start(temp, root, this::beforeRead);
        String registration = JsonMapper.builder().build().writeValueAsString(Map.of("workspace", workspace.toString()));
        project = text(server.asWriter("POST", "/projects", registration), "projectId");
        assertEquals(200, server.asWriter("POST", "/projects/" + project + "/sync").statusCode());
        change = JsonMapper.builder().build().readTree(server.asReader("GET", "/projects/" + project + "/changes").body())
                .get("data").get("items").get(0).get("id").asString();
        reads.set(0);
    }

    @AfterEach
    void stopTheServer() {
        release.countDown();
        server.close();
    }

    @Test
    void aReaderIsForbiddenBeforeTheWorkspaceIsRead() throws Exception {
        HttpResponse<String> refused = server.asReader("GET", analysis());

        assertRefused(403, "FORBIDDEN", refused);
        assertEquals(0, reads.get());
    }

    @Test
    void aWriterAndAnAdministratorReceiveTheAnswerOfTheLocalServer() throws Exception {
        for (HttpResponse<String> answer : List.of(
                server.asWriter("GET", analysis()), server.asAdmin("GET", analysis()))) {
            assertEquals(200, answer.statusCode(), answer.body());
            assertEquals(change, JsonMapper.builder().build().readTree(answer.body())
                    .get("data").get("change").get("id").asString());
        }
        assertEquals(2, reads.get());
    }

    @Test
    void anotherMethodIsRefusedWithTheOneTheRouteAccepts() throws Exception {
        HttpResponse<String> refused = server.asWriter("POST", analysis());

        assertRefused(405, "METHOD_NOT_ALLOWED", refused);
        assertEquals("GET", refused.headers().firstValue("Allow").orElse(""));
    }

    @Test
    void oneAnalysisBeyondThePrivilegedCeilingIsRefusedWhileAReadFindsAFreeWorker() throws Exception {
        try (ExecutorService callers = Executors.newSingleThreadExecutor()) {
            held = true;
            Future<HttpResponse<String>> first = callers.submit(() -> server.asWriter("GET", analysis()));
            assertTrue(entered.await(WAIT_SECONDS, TimeUnit.SECONDS), "the first analysis never read the workspace");

            assertRefused(429, "PRIVILEGED_CONCURRENCY_LIMIT", server.asWriter("GET", analysis()));
            assertEquals(200, server.asReader("GET", "/projects/" + project + "/changes/" + change).statusCode());
            assertEquals(1, reads.get());

            release.countDown();
            assertEquals(200, first.get(WAIT_SECONDS, TimeUnit.SECONDS).statusCode());
        }
    }

    /** The abandoned analysis goes on in the local server: the rows are compared once it has ended and freed its worker. */
    @Test
    void anAnalysisLongerThanTheDeadlineEndsAsAWriteWouldAndChangesNoRow() throws Exception {
        Map<String, List<String>> before = DatabaseRows.of(server.database());
        server.shortenTheUpstreamDeadline(Duration.ofSeconds(5));
        held = true;

        HttpResponse<String> expired = server.asWriter("GET", analysis());

        assertRefused(504, "UPSTREAM_WRITE_TIMEOUT", expired);
        assertEquals(1, reads.get(), "the deadline must expire on an analysis that started");
        assertEquals(200, server.asReader("GET", "/projects/" + project + "/changes/" + change).statusCode());
        assertFalse(server.everyWorkerIsFreeWithin(Duration.ZERO), "the abandoned analysis no longer holds its worker");

        release.countDown();

        assertTrue(server.everyWorkerIsFreeWithin(Duration.ofSeconds(WAIT_SECONDS)), "the analysis never ended");
        assertEquals(before, DatabaseRows.of(server.database()));
    }

    @Test
    void anAnalysisBeyondTheBoundOfTheFacadeIsRefusedWhole() throws Exception {
        server.boundResponsesTo(1024);

        HttpResponse<String> refused = server.asWriter("GET", analysis());

        assertRefused(502, "UPSTREAM_RESPONSE_TOO_LARGE", refused);
        assertFalse(refused.body().contains("requirementImpacts"), refused.body());
    }

    @Test
    void anAnalysisIsNotServedWithoutItsAccessRecord() throws Exception {
        server.makeTheJournalOfWritesUnusable();

        assertRefused(503, "ACCESS_JOURNAL_UNAVAILABLE", server.asWriter("GET", analysis()));
        assertEquals(0, reads.get());
        assertEquals(200, server.asReader("GET", "/projects/" + project + "/changes/" + change).statusCode());
    }

    private void beforeRead(Path workspace) {
        reads.incrementAndGet();
        if (held) {
            entered.countDown();
            awaitRelease();
        }
    }

    private void awaitRelease() {
        try {
            assertTrue(release.await(WAIT_SECONDS, TimeUnit.SECONDS), "the test never released the analysis");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("the held analysis was interrupted", interrupted);
        }
    }

    private String analysis() {
        return "/projects/" + project + "/changes/" + change + "/analysis";
    }

    private static void assertRefused(int status, String code, HttpResponse<String> refused) {
        assertEquals(status, refused.statusCode(), refused.body());
        assertTrue(refused.body().contains("\"" + code + "\""), refused.body());
    }

    private static String text(HttpResponse<String> answer, String field) {
        assertTrue(answer.statusCode() < 300, answer.body());
        return JsonMapper.builder().build().readTree(answer.body()).get("data").get(field).asString();
    }

    private static void copy(Path source, Path target) throws IOException {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                Files.copy(file, target.resolve(source.relativize(file).toString()));
            }
        }
    }
}
