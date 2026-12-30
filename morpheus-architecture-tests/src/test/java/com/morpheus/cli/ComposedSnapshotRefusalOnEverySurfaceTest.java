package com.morpheus.cli;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.sync.ProjectSyncState;
import com.morpheus.application.sync.SourceInventory;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.launch.PackagedProviders;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.mcp.server.MorpheusMcpServer;
import com.morpheus.store.sqlite.runtime.SqliteOperationRuntime;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A plain synchronization never removes the content of another provider without saying so: on a project whose ACTIVE
 * snapshot was composed of two providers, the CLI, the MCP server and the HTTP API refuse it the same way and write
 * nothing. Only the CLI replaces a composition, when it is asked to by name.
 */
class ComposedSnapshotRefusalOnEverySurfaceTest {
    private static final String REPLACE = "--replace-composition";

    @TempDir
    private Path temp;

    private Path workspace;
    private String projectId;

    @BeforeEach
    void aProjectComposedOfTwoProviders() throws IOException {
        workspace = temp.resolve("workspace");
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        projectId = value(answered("projects", "add", "--workspace", workspace.toString()), "projectId");
        answered("composition", "sync", "--project", projectId, "--revision", "C");
    }

    @Test
    void everySurfaceRefusesToReplaceTheCompositionAndWritesNothing() throws Exception {
        Recorded before = recorded();
        assertEquals(2, before.composition().orElseThrow().providers().size());

        for (List<String> command : List.of(
                List.of("sync", "--project", projectId),
                List.of("sync", "--project", projectId, "--force"),
                List.of("sync", "--project", projectId, "--revision", "C"),
                List.of("--json", "sync", "--project", projectId))) {
            Answer refused = cli(command.toArray(String[]::new));

            assertEquals(CliExitCode.STATE_ERROR.code(), refused.exitCode(), command + ": " + refused);
            assertNamesTheProvidersAndTheRemedy(refused.err());
            assertTrue(refused.err().contains("morpheus sync --project " + projectId + " " + REPLACE), refused.err());
            assertEquals("", refused.out());
        }
        String mcp = mcpSync(true);
        assertNamesTheProvidersAndTheRemedy(mcp);
        assertOffersNoOptionTheClientLacks(mcp);
        assertTrue(mcp.contains("retrying gives the same refusal"), mcp);
        HttpResponse<String> http = httpSync();
        assertEquals(409, http.statusCode(), http.body());
        assertTrue(http.body().contains("STATE_CONFLICT"), http.body());
        assertNamesTheProvidersAndTheRemedy(http.body());
        assertOffersNoOptionTheClientLacks(http.body());

        assertEquals(before, recorded());
    }

    @Test
    void theOptionReplacesTheCompositionByTheContentOfTheProjectProviderAndTheHistoryKeepsIt() throws Exception {
        Recorded composed = recorded();

        String receipt = answered("sync", "--project", projectId, REPLACE);

        assertTrue(receipt.contains("published=true"), receipt);
        assertTrue(receipt.contains("fullRebuildReason=FORCED"), receipt);
        Recorded replaced = recorded();
        assertNotEquals(composed.active(), replaced.active());
        assertEquals(Optional.empty(), replaced.composition());
        assertTrue(replaced.inventory().entries().size() < composed.inventory().entries().size(), replaced.toString());
        assertTrue(replaced.inventory().entries().stream()
                .allMatch(entry -> entry.path().toString().startsWith("openspec/")), replaced.toString());
        Answer status = cli("composition", "status", "--project", projectId);
        assertEquals(CliExitCode.STATE_ERROR.code(), status.exitCode(), status.toString());
        try (SqliteOperationRuntime runtime = runtime()) {
            assertEquals(KnowledgeSnapshotState.RETIRED,
                    runtime.snapshots().findSnapshot(composed.active()).orElseThrow().state());
            assertEquals(composed.composition(), runtime.compositions().find(composed.active()));
        }
        assertTrue(answered("sync", "--project", projectId).contains("published=false"));
        assertTrue(mcpSync(false).contains("\"published\":false"));
        assertEquals(200, httpSync().statusCode());
    }

    @Test
    void theOptionOnASnapshotThatIsNotComposedOnlyForcesThePublication() {
        answered("sync", "--project", projectId, REPLACE);

        String again = answered("sync", "--project", projectId, REPLACE);

        assertTrue(again.contains("published=true") && again.contains("fullRebuildReason=FORCED"), again);
    }

    @Test
    void aCompositionOfTheProjectProviderAloneIsSynchronizedOnEverySurface() throws Exception {
        try (Stream<Path> markdown = Files.walk(workspace.resolve("morpheus"))) {
            for (Path path : markdown.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
        answered("composition", "sync", "--project", projectId);
        assertEquals(1, recorded().composition().orElseThrow().providers().size());

        assertTrue(answered("sync", "--project", projectId).contains("published=false"));
        assertTrue(mcpSync(false).contains("\"published\":false"));
        HttpResponse<String> http = httpSync();
        assertEquals(200, http.statusCode(), http.body());
        assertTrue(http.body().contains("\"published\":true"), http.body());
    }

    private void assertNamesTheProvidersAndTheRemedy(String refusal) {
        assertTrue(refusal.contains("structured-markdown"), refusal);
        assertTrue(refusal.contains("openspec"), refusal);
        assertTrue(refusal.contains("morpheus composition sync --project " + projectId), refusal);
        assertTrue(refusal.contains("on the machine that holds the MORPHEUS database"), refusal);
        assertFalse(refusal.contains(temp.getFileName().toString()), refusal);
    }

    private static void assertOffersNoOptionTheClientLacks(String refusal) {
        assertFalse(refusal.contains(REPLACE), refusal);
        assertFalse(refusal.contains("--force"), refusal);
    }

    /** Everything a synchronization could have moved. */
    private record Recorded(
            KnowledgeSnapshotId active,
            Optional<CompositionSnapshotState> composition,
            ProjectSyncState state,
            SourceInventory inventory) {
    }

    private Recorded recorded() {
        ProjectSpecificationId project = ProjectSpecificationId.parse(projectId);
        try (SqliteOperationRuntime runtime = runtime()) {
            KnowledgeSnapshotId active = runtime.snapshots().activeSnapshot(project).orElseThrow().id();
            return new Recorded(active, runtime.compositions().find(active),
                    runtime.syncState().findSyncState(project).orElseThrow(),
                    runtime.syncState().findCurrentInventory(project).orElseThrow());
        }
    }

    private SqliteOperationRuntime runtime() {
        return SqliteOperationRuntime.open(database(), OperationalRecorder.noop());
    }

    private Path database() {
        return temp.resolve("data").resolve("morpheus.db");
    }

    private String mcpSync(boolean refused) {
        McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                        database(),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(),
                        OperationalRecorder.noop(),
                        PackagedProviders.catalog())
                .stream()
                .filter(specification -> specification.tool().name().equals("sync_project"))
                .findFirst().orElseThrow()
                .callHandler().apply(null, McpSchema.CallToolRequest.builder("sync_project")
                        .arguments(Map.of("projectId", projectId)).build());
        String text = ((McpSchema.TextContent) result.content().getFirst()).text();
        assertEquals(refused, result.isError(), text);
        return text;
    }

    private HttpResponse<String> httpSync() throws IOException, InterruptedException {
        try (MorpheusHttpServer server =
                     MorpheusHttpServer.start(database(), "127.0.0.1", 0, PackagedProviders.catalog());
             HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://" + server.host() + ":" + server.port()
                            + "/api/v1/projects/" + projectId + "/sync"))
                            .POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    private record Answer(int exitCode, String out, String err) {
    }

    private String answered(String... command) {
        Answer answer = cli(command);
        assertEquals(0, answer.exitCode(), answer.err());
        return answer.out();
    }

    private Answer cli(String... command) {
        String[] arguments = new String[command.length + 2];
        arguments[0] = "--data-dir";
        arguments[1] = temp.resolve("data").toString();
        System.arraycopy(command, 0, arguments, 2, command.length);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name"));
        properties.setProperty("user.home", temp.resolve("home").toString());
        try (PrintStream out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            int exitCode = MorpheusMain.run(
                    OperationalRuntime.of(OperationalLogMode.OFF), arguments, out, err, Map.of(), properties);
            return new Answer(exitCode, stdout.toString(StandardCharsets.UTF_8), stderr.toString(StandardCharsets.UTF_8));
        }
    }

    private static String value(String output, String key) {
        return output.lines().filter(line -> line.startsWith(key + "=")).findFirst()
                .map(line -> line.substring(key.length() + 1).trim())
                .orElseThrow(() -> new AssertionError("missing " + key + " in output: " + output));
    }

    private static void copy(Path source, Path target) throws IOException {
        try (Stream<Path> tree = Files.walk(source)) {
            for (Path path : tree.sorted().toList()) {
                Path copied = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(copied);
                } else {
                    Files.copy(path, copied);
                }
            }
        }
    }
}
