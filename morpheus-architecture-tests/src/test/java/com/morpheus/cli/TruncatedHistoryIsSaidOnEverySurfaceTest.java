package com.morpheus.cli;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A snapshot whose publication left archived changes out says how many wherever its history is read, on the CLI, the
 * MCP server and the HTTP API alike: in the receipt, in the list of the archived changes and in the refusal of a change
 * it does not hold. The list of the current changes, which is not truncated, does not carry the count.
 */
class TruncatedHistoryIsSaidOnEverySurfaceTest {
    private static final String COUNT = "\"archivedChangesLeftOut\":" + TruncatedArchiveFixture.LEFT_OUT;
    private static final String REFUSAL = "; archived changes left out of this snapshot: " + TruncatedArchiveFixture.LEFT_OUT;

    @TempDir
    Path temp;

    @Test
    void theReceiptOfEverySurfaceCountsTheArchivedChangesLeftOutWhetherOrNotItPublished() throws Exception {
        TruncatedArchiveFixture fixture = new TruncatedArchiveFixture(temp);
        String complete = fixture.answered("sync", "--project", fixture.projectId());
        assertTrue(complete.contains("archivedChangesLeftOut=0"), complete);
        fixture.addTheRecentArchivedChanges();

        String published = fixture.answered("--json", "sync", "--project", fixture.projectId());
        assertTruncatedPublication(published);

        String unchanged = fixture.answered("sync", "--project", fixture.projectId());
        assertTrue(unchanged.contains("published=false"), unchanged);
        assertTrue(unchanged.contains("archivedChangesLeftOut=" + TruncatedArchiveFixture.LEFT_OUT), unchanged);

        String mcpUnchanged = mcp(fixture, "sync_project", Map.of(), false);
        assertTrue(mcpUnchanged.contains("\"published\":false") && mcpUnchanged.contains(COUNT), mcpUnchanged);
        fixture.changeTheSpecification("One more line.");
        assertTruncatedPublication(mcp(fixture, "sync_project", Map.of(), false));

        try (MorpheusHttpServer server = server(fixture)) {
            HttpResponse<String> response = send(server, "POST", fixture, "/sync");
            assertEquals(200, response.statusCode(), response.body());
            assertTruncatedPublication(response.body());
        }
    }

    @Test
    void theListOfTheArchivedChangesCarriesTheCountAndThatOfTheCurrentOnesDoesNot() throws Exception {
        TruncatedArchiveFixture fixture = truncated();
        String[] list = {"changes", "list", "--project", fixture.projectId()};
        String[] archivedList = {"changes", "list", "--project", fixture.projectId(), "--archived"};

        String text = fixture.answered(archivedList);
        assertTrue(text.lines().findFirst().orElseThrow()
                .endsWith(" total=3 hasMore=false archivedChangesLeftOut=" + TruncatedArchiveFixture.LEFT_OUT), text);
        assertTruncatedPage(fixture.answered("--json", "changes", "list", "--project", fixture.projectId(), "--archived"));
        assertTruncatedPage(mcp(fixture, "list_changes", Map.of("archived", true), false));
        assertCurrentPage(fixture.answered(list));
        assertCurrentPage(fixture.answered("--json", "changes", "list", "--project", fixture.projectId()));
        assertCurrentPage(mcp(fixture, "list_changes", Map.of(), false));
        try (MorpheusHttpServer server = server(fixture)) {
            assertTruncatedPage(send(server, "GET", fixture, "/changes?archived=true").body());
            assertCurrentPage(send(server, "GET", fixture, "/changes").body());
        }
    }

    @Test
    void theCompositionStateOfATruncatedHistoryCarriesTheCountWhereverItIsRead() throws Exception {
        TruncatedArchiveFixture fixture = new TruncatedArchiveFixture(temp);
        String[] sync = {"composition", "sync", "--project", fixture.projectId()};
        String[] status = {"composition", "status", "--project", fixture.projectId()};
        String complete = fixture.answered(sync);
        assertTrue(complete.contains("archivedChangesLeftOut=0"), complete);
        fixture.addTheRecentArchivedChanges();

        String line = "archivedChangesLeftOut=" + TruncatedArchiveFixture.LEFT_OUT;
        String synced = fixture.answered(sync);
        assertTrue(synced.contains(line), synced);
        String read = fixture.answered(status);
        assertTrue(read.contains(line), read);
        for (String[] command : List.of(sync, status)) {
            String[] json = new String[command.length + 1];
            json[0] = "--json";
            System.arraycopy(command, 0, json, 1, command.length);
            String answer = fixture.answered(json);
            assertTrue(answer.contains(COUNT), answer);
        }
        String served = mcp(fixture, "get_composition_status", Map.of(), false);
        assertTrue(served.contains(COUNT), served);
        try (MorpheusHttpServer server = server(fixture)) {
            HttpResponse<String> response = send(server, "GET", fixture, "/composition");
            assertEquals(200, response.statusCode(), response.body());
            assertTrue(response.body().contains(COUNT), response.body());
        }
    }

    @Test
    void anArchivedChangeLeftOutIsNotFoundAndTheRefusalSaysTheHistoryIsTruncated() throws Exception {
        TruncatedArchiveFixture fixture = new TruncatedArchiveFixture(temp);
        fixture.answered("sync", "--project", fixture.projectId());
        String changeId = fixture.oldestChangeId();
        String onACompleteHistory = fixture.cli(
                "changes", "get", "--project", fixture.projectId(), "--change", fixture.projectId()).err();
        assertTrue(onACompleteHistory.contains("change not found: " + fixture.projectId()), onACompleteHistory);
        assertFalse(onACompleteHistory.contains("left out"), onACompleteHistory);
        fixture.addTheRecentArchivedChanges();
        fixture.answered("sync", "--project", fixture.projectId());
        String refusal = "change not found: " + changeId + REFUSAL;

        for (List<String> read : List.of(
                List.of("changes", "get"), List.of("change-context"), List.of("decisions", "list"),
                List.of("tasks", "list"), List.of("constraints", "list"), List.of("acceptance-criteria", "list"))) {
            List<String> command = new ArrayList<>(read);
            command.addAll(List.of("--project", fixture.projectId(), "--change", changeId));
            TruncatedArchiveFixture.Answer answer = fixture.cli(command.toArray(String[]::new));
            assertEquals(CliExitCode.NOT_FOUND.code(), answer.exitCode(), read + ": " + answer.err());
            assertTrue(answer.err().contains(refusal), read + ": " + answer.err());
        }
        TruncatedArchiveFixture.Answer evaluated = fixture.cli("constraints", "evaluate",
                "--project", fixture.projectId(), "--change", changeId, "--target", "COMPLETED");
        assertEquals(CliExitCode.NOT_FOUND.code(), evaluated.exitCode(), evaluated.out() + evaluated.err());
        assertTrue(evaluated.err().contains(refusal), evaluated.err());
        for (String tool : List.of("get_change", "get_change_context", "get_design_decisions", "get_implementation_tasks",
                "get_constraints", "get_acceptance_criteria", "get_change_status", "get_blocking_conditions")) {
            String answer = mcp(fixture, tool, Map.of("changeId", changeId), true);
            assertTrue(answer.contains(refusal), tool + ": " + answer);
        }
        try (MorpheusHttpServer server = server(fixture)) {
            for (String route : List.of("", "/context", "/design-decisions", "/implementation-tasks", "/constraints",
                    "/acceptance-criteria", "/status", "/blocking-conditions")) {
                HttpResponse<String> answer = send(server, "GET", fixture, "/changes/" + changeId + route);
                assertEquals(404, answer.statusCode(), route + ": " + answer.body());
                assertTrue(answer.body().contains(refusal), route + ": " + answer.body());
            }
        }
    }

    private TruncatedArchiveFixture truncated() throws IOException {
        TruncatedArchiveFixture fixture = new TruncatedArchiveFixture(temp);
        fixture.addTheRecentArchivedChanges();
        fixture.answered("sync", "--project", fixture.projectId(), "--force");
        return fixture;
    }

    /** One warning, which names the bound reached and no path of the machine. */
    private void assertTruncatedPublication(String receipt) {
        assertTrue(receipt.contains("\"published\":true"), receipt);
        assertTrue(receipt.contains(COUNT), receipt);
        assertTrue(receipt.contains("\"code\":\"PARTIAL_INGESTION\""), receipt);
        assertTrue(receipt.contains("older archived changes left out: 3; the line count exceeds the budget "
                + "of the archive"), receipt);
        assertFalse(receipt.contains(temp.getFileName().toString()), receipt);
    }

    private static void assertTruncatedPage(String page) {
        assertTrue(page.contains(COUNT), page);
        assertTrue(page.contains("\"totalMatches\":3"), page);
    }

    private static void assertCurrentPage(String page) {
        assertTrue(page.contains("add-audit"), page);
        assertFalse(page.contains("archivedChangesLeftOut"), page);
    }

    private static String mcp(
            TruncatedArchiveFixture fixture, String tool, Map<String, Object> arguments, boolean refused) {
        Map<String, Object> call = new HashMap<>(arguments);
        call.put("projectId", fixture.projectId());
        McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                        fixture.database(),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(),
                        OperationalRecorder.noop(),
                        PackagedProviders.catalog())
                .stream()
                .filter(specification -> specification.tool().name().equals(tool))
                .findFirst().orElseThrow()
                .callHandler().apply(null, McpSchema.CallToolRequest.builder(tool).arguments(call).build());
        String text = ((McpSchema.TextContent) result.content().getFirst()).text();
        assertEquals(refused, result.isError(), text);
        return text;
    }

    private static MorpheusHttpServer server(TruncatedArchiveFixture fixture) throws IOException {
        return MorpheusHttpServer.start(fixture.database(), "127.0.0.1", 0, PackagedProviders.catalog());
    }

    private static HttpResponse<String> send(
            MorpheusHttpServer server, String method, TruncatedArchiveFixture fixture, String path)
            throws IOException, InterruptedException {
        URI uri = URI.create("http://" + server.host() + ":" + server.port()
                + "/api/v1/projects/" + fixture.projectId() + path);
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().send(
                HttpRequest.newBuilder(uri).method(method, HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
