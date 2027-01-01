package com.morpheus.cli;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ADR-0195: the history of a requirement is one answer on the CLI, the HTTP API and the MCP server, over one database
 * that reading it does not write.
 */
class RequirementHistoryIsAnsweredAlikeTest {
    private static final String ABSENT = "01900000-0000-7000-8000-000000000001";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir
    Path temp;

    @Test
    void theThreeSurfacesAnswerTheSameHistoryAndWriteNothing() throws Exception {
        Path dataDirectory = temp.resolve("data");
        Path database = dataDirectory.resolve("morpheus.db");
        String projectId = publish(dataDirectory);
        String requirementId = requirementId(dataDirectory, projectId);
        String published = digest(database);

        // Each surface has its own default page size: the same page is asked of the three.
        JsonNode cli = JSON.readTree(cli(dataDirectory, 0, "--json", "requirements", "history", "--project", projectId,
                "--requirement", requirementId, "--limit", "10").stdout());
        JsonNode mcp = JSON.readTree(mcp(database, Map.of("projectId", projectId, "requirementId", requirementId, "limit", 10), false));
        JsonNode http;
        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, PackagedProviders.catalog())) {
            http = JSON.readTree(get(server, path(projectId, requirementId) + "?limit=10", 200)).get("data");
        }

        assertEquals(cli, mcp);
        assertEquals(cli, http);
        assertEquals("Sessions expire", cli.get("title").asString());
        assertEquals("KNOWN", cli.get("origin").get("state").asString());
        assertEquals("2026-01-01-add-sessions", cli.get("origin").get("change").get("key").asString());
        assertEquals(0, cli.get("archivedChangesLeftOut").asInt());
        assertEquals(3, cli.get("totalMatches").asInt());
        assertEquals("ADDED", cli.get("items").get(0).get("kind").asString());
        assertEquals("RENAMED", cli.get("items").get(1).get("kind").asString());
        assertEquals("Sessions end", cli.get("items").get(1).get("previousTitle").asString());
        assertEquals("MODIFIED", cli.get("items").get(2).get("kind").asString());
        assertEquals("openspec/changes/archive/2026-02-01-tighten-sessions/specs/auth/spec.md",
                cli.get("items").get(2).get("source").asString());
        assertEquals("2026-02-01", cli.get("items").get(2).get("change").get("archivedOn").asString());
        assertEquals(published, digest(database), "reading a history writes nothing");

        String text = cli(dataDirectory, 0, "requirements", "history", "--project", projectId, "--requirement", requirementId,
                "--offset", "2", "--limit", "1").stdout();
        assertTrue(text.contains("total=3 hasMore=false"), text);
        assertTrue(text.contains("origin=KNOWN change=2026-01-01-add-sessions"), text);
        assertTrue(text.contains("MODIFIED\t2026-02-01\t2026-02-01-tighten-sessions\tSessions expire"), text);
        assertTrue(!text.contains("ADDED\t"), text);
    }

    @Test
    void theThreeSurfacesRefuseAnAbsentRequirementAndAnInvalidPage() throws Exception {
        Path dataDirectory = temp.resolve("refusal-data");
        Path database = dataDirectory.resolve("morpheus.db");
        String projectId = publish(dataDirectory);

        Invocation absent = cli(dataDirectory, 3, "requirements", "history", "--project", projectId, "--requirement", ABSENT);
        assertTrue(absent.stderr().contains(ABSENT), absent.stderr());
        String mcpAbsent = mcp(database, Map.of("projectId", projectId, "requirementId", ABSENT), true);
        assertTrue(mcpAbsent.contains(ABSENT), mcpAbsent);
        Invocation page = cli(dataDirectory, 2, "requirements", "history", "--project", projectId, "--requirement", ABSENT,
                "--limit", "101");
        assertTrue(page.stderr().contains("limit"), page.stderr());
        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, PackagedProviders.catalog())) {
            String httpAbsent = get(server, path(projectId, ABSENT), 404);
            assertTrue(httpAbsent.contains(ABSENT), httpAbsent);
            String httpPage = get(server, path(projectId, ABSENT) + "?limit=101", 400);
            assertTrue(httpPage.contains("limit"), httpPage);
        }

        cli(dataDirectory, 2, "requirements", "history", "--project", projectId, "--requirement", "not-an-id");
        mcp(database, Map.of("projectId", projectId, "requirementId", "not-an-id"), true);
        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, PackagedProviders.catalog())) {
            get(server, path(projectId, "not-an-id"), 400);
        }

        String unpublished = value(cli(dataDirectory, 0, "projects", "add", "--workspace",
                workspace("unpublished").toString()).stdout(), "projectId");
        Invocation noSnapshot = cli(dataDirectory, 4, "requirements", "history", "--project", unpublished,
                "--requirement", ABSENT);
        assertTrue(noSnapshot.stderr().contains("ACTIVE snapshot"), noSnapshot.stderr());
        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, PackagedProviders.catalog())) {
            String httpNoSnapshot = get(server, path(unpublished, ABSENT), 409);
            assertTrue(httpNoSnapshot.contains("ACTIVE"), httpNoSnapshot);
        }
    }

    @Test
    void theTextPageSaysTheFormerTitleOfARenamingAndAPositionNoDateGives() throws Exception {
        Path dataDirectory = temp.resolve("text-data");
        Path workspace = workspace("text");
        change(workspace, "2026-02-01-widen-sessions", "MODIFIED", "Sessions expire");
        String projectId = publish(dataDirectory, workspace);

        String text = cli(dataDirectory, 0, "requirements", "history", "--project", projectId, "--requirement",
                requirementId(dataDirectory, projectId)).stdout();

        assertTrue(text.contains("RENAMED\t2026-01-15\t2026-01-15-rename-sessions\tSessions expire\tfrom=Sessions end\n"),
                text);
        assertTrue(text.contains("MODIFIED\t2026-02-01\t2026-02-01-tighten-sessions\tSessions expire\tposition=UNKNOWN\n"),
                text);
        assertTrue(text.contains("ADDED\t2026-01-01\t2026-01-01-add-sessions\tSessions end\n"), text);
    }

    @Test
    void theArchiveLeavesTheTraceAloneAndTheHistoryIsAnsweredWithoutTheWorkspace() throws Exception {
        Path dataDirectory = temp.resolve("trace-data");
        Path database = dataDirectory.resolve("morpheus.db");
        Path workspace = workspace("traced");
        String projectId = publish(dataDirectory, workspace);
        String requirementId = requirementId(dataDirectory, projectId);
        Map<String, Object> asked = Map.of("projectId", projectId, "requirementId", requirementId);
        String history = mcp(database, asked, false);

        String trace = cli(dataDirectory, 0, "--json", "trace-requirement", "--project", projectId,
                "--requirement", requirementId).stdout();
        assertTrue(!trace.contains("AFFECTS"), trace);
        for (JsonNode writing : JSON.readTree(history).get("items")) {
            assertTrue(!trace.contains(writing.get("change").get("id").asString()), trace);
        }

        Files.move(workspace, temp.resolve("moved-away"));
        assertEquals(history, mcp(database, asked, false));
        String beyond = mcp(database, Map.of("projectId", projectId, "requirementId", requirementId, "limit", 101), true);
        assertTrue(beyond.contains("limit"), beyond);
    }

    @Test
    void aPartiallyReadHistoryRendersTheAdditionItKnowsWithoutNamingAnOrigin() throws Exception {
        Path dataDirectory = temp.resolve("partial-data");
        Path workspace = workspace("partial");
        write(workspace, "openspec/changes/archive/2026-03-01-loose/proposal.md",
                "# Proposal: loose\n\n## Intent\n\nSessions.\n");
        write(workspace, "openspec/changes/archive/2026-03-01-loose/specs/auth/spec.md",
                "### Requirement: Outside any section\n");
        String projectId = publish(dataDirectory, workspace);

        JsonNode history = JSON.readTree(cli(dataDirectory, 0, "--json", "requirements", "history", "--project",
                projectId, "--requirement", requirementId(dataDirectory, projectId)).stdout());

        assertEquals("HISTORY_PARTIALLY_READ", history.get("origin").get("reason").asString());
        assertEquals("ADDED", history.get("items").get(0).get("kind").asString());
    }

    @Test
    void anUnreadableArchivedDeltaRefusesThePublicationAndKeepsTheActiveSnapshot() throws Exception {
        Path dataDirectory = temp.resolve("unreadable-data");
        Path workspace = workspace("unreadable");
        String projectId = publish(dataDirectory, workspace);
        String requirementId = requirementId(dataDirectory, projectId);
        String[] history = {"--json", "requirements", "history", "--project", projectId, "--requirement", requirementId};
        String published = cli(dataDirectory, 0, history).stdout();
        Files.write(workspace.resolve("openspec/changes/archive/2026-02-01-tighten-sessions/specs/auth/spec.md"),
                new byte[] {'#', (byte) 0xC3, (byte) 0x28});

        cli(dataDirectory, 4, "sync", "--project", projectId);

        assertEquals(published, cli(dataDirectory, 0, history).stdout());
    }

    private String publish(Path dataDirectory, Path workspace) {
        String projectId = value(cli(dataDirectory, 0, "projects", "add", "--workspace",
                workspace.toString()).stdout(), "projectId");
        cli(dataDirectory, 0, "sync", "--project", projectId);
        return projectId;
    }

    private String publish(Path dataDirectory) throws IOException {
        return publish(dataDirectory, workspace("published"));
    }

    private String requirementId(Path dataDirectory, String projectId) {
        String found = cli(dataDirectory, 0, "--json", "requirements", "find", "--project", projectId).stdout();
        return JSON.readTree(found).get("items").get(0).get("id").asString();
    }

    private Path workspace(String name) throws IOException {
        Path workspace = temp.resolve(name);
        write(workspace, "openspec/config.yaml", "schema: spec-driven\n");
        write(workspace, "openspec/specs/auth/spec.md", """
                # Auth

                ## Requirements

                ### Requirement: Sessions expire

                The system SHALL expire sessions.

                #### Scenario: Idle
                - **WHEN** idle
                - **THEN** it expires
                """);
        change(workspace, "2026-01-01-add-sessions", "ADDED", "Sessions end");
        write(workspace, "openspec/changes/archive/2026-01-15-rename-sessions/proposal.md",
                "# Proposal: rename\n\n## Intent\n\nSessions.\n");
        write(workspace, "openspec/changes/archive/2026-01-15-rename-sessions/specs/auth/spec.md", """
                ## RENAMED Requirements

                - FROM: `### Requirement: Sessions end`
                - TO: `### Requirement: Sessions expire`
                """);
        change(workspace, "2026-02-01-tighten-sessions", "MODIFIED", "Sessions expire");
        return workspace;
    }

    private static void change(Path workspace, String name, String section, String title) throws IOException {
        String directory = "openspec/changes/archive/" + name;
        write(workspace, directory + "/proposal.md", "# Proposal: " + name + "\n\n## Intent\n\nSessions.\n");
        write(workspace, directory + "/specs/auth/spec.md", "## " + section + " Requirements\n\n"
                + "### Requirement: " + title + "\n\nThe system SHALL expire sessions.\n");
    }

    private static void write(Path workspace, String relative, String content) throws IOException {
        Path file = workspace.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static String digest(Path database) throws IOException, NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(database)));
    }

    private static String path(String projectId, String requirementId) {
        return "/api/v1/projects/" + projectId + "/requirements/" + requirementId + "/history";
    }

    private static String mcp(Path database, Map<String, Object> arguments, boolean refused) {
        McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                        database,
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(),
                        OperationalRecorder.noop(),
                        PackagedProviders.catalog())
                .stream()
                .filter(specification -> specification.tool().name().equals("get_requirement_history"))
                .findFirst().orElseThrow()
                .callHandler().apply(null, McpSchema.CallToolRequest.builder("get_requirement_history")
                        .arguments(arguments).build());
        String text = ((McpSchema.TextContent) result.content().getFirst()).text();
        assertEquals(refused, result.isError(), text);
        return text;
    }

    private record Invocation(String stdout, String stderr) {
    }

    private Invocation cli(Path dataDirectory, int expectedExit, String... command) {
        String[] arguments = new String[command.length + 2];
        arguments[0] = "--data-dir";
        arguments[1] = dataDirectory.toString();
        System.arraycopy(command, 0, arguments, 2, command.length);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name"));
        properties.setProperty("user.home", temp.resolve("home").toString());
        int exitCode;
        try (PrintStream out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            exitCode = MorpheusMain.run(
                    OperationalRuntime.of(OperationalLogMode.OFF), arguments, out, err, Map.of(), properties);
        }
        Invocation invocation = new Invocation(
                stdout.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                stderr.toString(StandardCharsets.UTF_8));
        assertEquals(expectedExit, exitCode, invocation.stderr());
        return invocation;
    }

    private static String value(String output, String key) {
        String prefix = key + "=";
        return output.lines().filter(line -> line.startsWith(prefix)).findFirst()
                .map(line -> line.substring(prefix.length()).trim())
                .orElseThrow(() -> new AssertionError("missing " + key + " in output: " + output));
    }

    private static String get(MorpheusHttpServer server, String path, int status)
            throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(URI.create("http://" + server.host() + ":" + server.port() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), response.body());
        return response.body();
    }
}
