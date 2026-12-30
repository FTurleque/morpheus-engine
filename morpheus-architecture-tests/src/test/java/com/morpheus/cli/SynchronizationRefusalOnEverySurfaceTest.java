package com.morpheus.cli;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.cli.command.MorpheusProjectCli;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.mcp.server.MorpheusMcpServer;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSyncStateStore;
import io.modelcontextprotocol.spec.McpSchema;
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
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * A synchronization the application refuses by name is a refusal of state on the CLI, the HTTP API and the MCP server
 * alike: exit code 4, 409 {@code STATE_CONFLICT}, a tool result in error, each with the text of the refusal and none
 * counted as an internal error.
 *
 * <p>Each refusal is provoked by what causes it: the workspace, the provider, a second writer or the database. One more,
 * that no surface has ever heard of, is raised by the provider: it is answered like the others because of its family.</p>
 */
class SynchronizationRefusalOnEverySurfaceTest {
    private static final ProviderId OPENSPEC = new OpenSpecSpecificationProvider().id();
    private static final String REFUSED_EVERYWHERE = "CLI 4, HTTP 409 STATE_CONFLICT, MCP error, nothing counted";

    private static final String STATE_OVERTAKEN = "state overtaken";
    private static final String BASELINE_INCONSISTENT = "baseline inconsistent";

    /**
     * The state of a synchronization is written once its snapshot is published, so a refusal that comes from that write
     * finds the snapshot of the call already ACTIVE, and leaves it so.
     */
    private static final Set<String> REFUSED_AFTER_THE_PUBLICATION = Set.of(STATE_OVERTAKEN, BASELINE_INCONSISTENT);

    @TempDir
    Path temp;

    /** What happens while the provider reads the workspace, once the project has an ACTIVE snapshot. */
    @FunctionalInterface
    private interface Interruption {
        void during(Path database, ProviderReadRequest request, EntityIdentityResolver identities);
    }

    /** What is done to the workspace or to the database, which nothing holds open, before the refused synchronization. */
    @FunctionalInterface
    private interface Preparation {
        void of(Path workspace, Path database) throws IOException;
    }

    private record Refusal(String text, boolean providerPackaged, boolean pathToldByTheCli, Preparation preparation,
                           Interruption interruption) {
        static Refusal prepared(String text, Preparation preparation) {
            return new Refusal(text, true, false, preparation, (database, request, identities) -> { });
        }

        /** Refused for its registered root, which the CLI, whose caller owns the machine, is the only one to say. */
        static Refusal ofItsRoot(String text, Preparation preparation) {
            return new Refusal(text, true, true, preparation, (database, request, identities) -> { });
        }

        static Refusal whileReading(String text, Interruption interruption) {
            return new Refusal(text, true, false, (workspace, database) -> touchASpecification(workspace), interruption);
        }

        static Refusal raised(RuntimeException refusal) {
            return whileReading(refusal.getMessage(), (database, request, identities) -> {
                throw refusal;
            });
        }
    }

    /** A refusal the adapters do not know. */
    private static final class RefusalNoAdapterKnows extends IllegalStateException {
        RefusalNoAdapterKnows() {
            super("a refusal added to the application");
        }
    }

    private static Map<String, Refusal> refusals() {
        Map<String, Refusal> refusals = new TreeMap<>();
        refusals.put("incomplete scan", Refusal.prepared("source scan is incomplete: ",
                (workspace, database) -> Files.move(workspace.resolve("openspec"), workspace.resolve("moved-away"))));
        refusals.put("refused read", Refusal.prepared("project read is incomplete, nothing was published",
                (workspace, database) -> Files.writeString(aSpecification(workspace),
                        "## Requirements\n\n### Requirement: Untitled\nThe system SHALL reject it.\n")));
        refusals.put(STATE_OVERTAKEN, Refusal.whileReading("stale synchronization state revision for ",
                (database, request, identities) -> anotherWriterMovesTheState(database, request)));
        refusals.put("identity collision", Refusal.whileReading(
                "external identity key already belongs to another MORPHEUS identity: ",
                (database, request, identities) -> {
                    identities.resolve(OPENSPEC, "requirement", "claimed:first");
                    identities.resolve(OPENSPEC, "requirement", "claimed:second");
                    identities.continueIdentity(OPENSPEC, "requirement", "claimed:first", "claimed:second");
                }));
        refusals.put("identity continuity", Refusal.whileReading(
                "previous external identity is not known and cannot prove continuity: ",
                (database, request, identities) ->
                        identities.continueIdentity(OPENSPEC, "requirement", "never-seen", "renamed")));
        refusals.put("snapshot validation", Refusal.prepared("Snapshot validation failed unexpectedly: ",
                (workspace, database) -> {
                    touchASpecification(workspace);
                    refuse(database, "UPDATE ON knowledge_snapshots WHEN NEW.state = 'READY'");
                }));
        refusals.put(BASELINE_INCONSISTENT, Refusal.prepared(
                "snapshot publication may already have succeeded but the sync baseline is inconsistent",
                (workspace, database) -> {
                    touchASpecification(workspace);
                    // Written with the state, once the snapshot is published.
                    refuse(database, "INSERT ON sync_inventory_entries");
                }));
        refusals.put("provider not packaged", new Refusal(
                "the provider of this project is not packaged by this launcher: openspec", false, false,
                (workspace, database) -> { }, (database, request, identities) -> { }));
        refusals.put("directory gone", Refusal.ofItsRoot("project workspace is no longer a directory: ",
                (workspace, database) -> Files.move(workspace, workspace.resolveSibling("moved-away"))));
        refusals.put("root not local", Refusal.ofItsRoot(" is registered with the scheme git",
                (workspace, database) -> execute(database, "UPDATE projects SET root_scheme = 'git'")));
        refusals.put("refusal no adapter knows", Refusal.raised(new RefusalNoAdapterKnows()));
        return refusals;
    }

    @Test
    void everyNamedRefusalOfASynchronizationIsARefusalOfStateOnTheThreeSurfaces() throws Exception {
        Map<String, String> observed = new TreeMap<>();
        Map<String, String> expected = new TreeMap<>();
        Set<String> withAnotherActiveSnapshot = new TreeSet<>();

        for (Map.Entry<String, Refusal> row : refusals().entrySet()) {
            Surfaces surfaces = synchronizedProject(row.getKey(), row.getValue());
            Optional<KnowledgeSnapshotId> active = surfaces.activeSnapshot();
            expected.put(row.getKey(), REFUSED_EVERYWHERE);
            observed.put(row.getKey(), answers(surfaces, row.getValue()));
            if (active.isEmpty() || !active.equals(surfaces.activeSnapshot())) {
                withAnotherActiveSnapshot.add(row.getKey());
            }
        }

        assertFalse(expected.isEmpty());
        assertEquals(expected, observed);
        assertEquals(REFUSED_AFTER_THE_PUBLICATION, withAnotherActiveSnapshot,
                "a refusal leaves the ACTIVE snapshot in place, unless it comes after the publication");
    }

    @Test
    void aRefusalThatComesAfterThePublicationDoesNotUndoIt() throws Exception {
        Surfaces surfaces = synchronizedProject(STATE_OVERTAKEN, refusals().get(STATE_OVERTAKEN));
        KnowledgeSnapshotId before = surfaces.activeSnapshot().orElseThrow();

        Outcome refused = surfaces.cli();

        assertEquals(4, refused.status(), refused.text());
        KnowledgeSnapshotId published = surfaces.activeSnapshot().orElseThrow();
        assertNotEquals(before, published, "the snapshot the refused call published stays ACTIVE");
        assertEquals(Optional.of(before), surfaces.predecessorOf(published));
    }

    /** The other side of the rule: a failure the application does not name is not a refusal on any surface. */
    @Test
    void aFailureTheApplicationDoesNotNameStaysAnInternalError() throws Exception {
        Surfaces surfaces = synchronizedProject("unforeseen", Refusal.raised(new ArithmeticException("nobody foresaw it")));

        assertEquals(10, surfaces.cli().status());
        Outcome http = surfaces.http();
        assertEquals(500, http.status(), http.text());
        assertFalse(http.text().contains("nobody foresaw it"), http.text());
        assertEquals(2L, surfaces.internalErrors(), "one on the CLI, one on the HTTP API");
    }

    private String answers(Surfaces surfaces, Refusal refusal) throws Exception {
        Outcome cli = surfaces.cli();
        Outcome http = surfaces.http();
        Outcome mcp = surfaces.mcp();
        return "CLI " + cli.status() + saying(cli, refusal, refusal.pathToldByTheCli())
                + ", HTTP " + http.status()
                + (http.text().contains("\"code\":\"STATE_CONFLICT\"") ? " STATE_CONFLICT" : " without its code")
                + saying(http, refusal, false)
                + ", MCP " + (mcp.status() == 1 ? "error" : "answer") + saying(mcp, refusal, false)
                + (surfaces.internalErrors() == 0L ? ", nothing counted" : ", " + surfaces.internalErrors() + " counted");
    }

    /** Nothing when the surface says the refusal, and a path of the server only where it must; what is wrong otherwise. */
    private String saying(Outcome outcome, Refusal refusal, boolean pathTold) {
        if (!outcome.text().contains(refusal.text())) {
            return " without the text of the refusal: " + outcome.text();
        }
        boolean pathSaid = outcome.text().contains(temp.getFileName().toString());
        if (pathSaid == pathTold) {
            return "";
        }
        return (pathSaid ? " naming a path: " : " without the registered path: ") + outcome.text();
    }

    private Surfaces synchronizedProject(String name, Refusal refusal) throws Exception {
        Path directory = Files.createDirectories(temp.resolve(name.replace(' ', '-')));
        Path workspace = copyOfFixture(directory.resolve("workspace"));
        Path dataDirectory = directory.resolve("data");
        Path database = dataDirectory.resolve("morpheus.db");
        OperationalRuntime runtime = OperationalRuntime.of(OperationalLogMode.OFF);
        Surfaces healthy = new Surfaces(dataDirectory, database, "", runtime,
                catalog(database, (path, request, identities) -> { }));
        Outcome added = healthy.runCli("projects", "add", "--workspace", workspace.toString());
        assertEquals(0, added.status(), added.text());
        String projectId = added.text().lines().filter(line -> line.startsWith("projectId="))
                .findFirst().orElseThrow().substring("projectId=".length()).trim();
        Outcome published = healthy.runCli("sync", "--project", projectId);
        assertEquals(0, published.status(), published.text());

        refusal.preparation().of(workspace, database);
        return new Surfaces(dataDirectory, database, projectId, runtime, refusal.providerPackaged()
                ? catalog(database, refusal.interruption())
                : PublishableProviderCatalog.none());
    }

    private static PublishableProviderCatalog catalog(Path database, Interruption interruption) {
        SpecificationContentReader openSpec = new OpenSpecSpecificationContentReader();
        SpecificationContentReader interrupted = new SpecificationContentReader() {
            @Override
            public ProviderId providerId() {
                return openSpec.providerId();
            }

            @Override
            public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identities) {
                interruption.during(database, request, identities);
                return openSpec.read(request, identities);
            }
        };
        return new PublishableProviderCatalog(List.of(new PublishableProvider(new OpenSpecSpecificationProvider(),
                interrupted, OpenSpecSpecificationProvider.SOURCE_DIRECTORIES, 0)));
    }

    private static void anotherWriterMovesTheState(Path database, ProviderReadRequest request) {
        try (SqliteSyncStateStore store = new SqliteSyncStateStore(database)) {
            long revision = store.findSyncState(request.projectId()).orElseThrow().revision();
            store.recordAttempt(request.projectId(), revision, Instant.now(),
                    Optional.of(SyncPlan.FullRebuildReason.EXECUTION_FAILED));
        }
    }

    /** The database refuses one kind of write from now on. */
    private static void refuse(Path database, String write) {
        execute(database, "CREATE TRIGGER refused_write BEFORE " + write
                + " BEGIN SELECT RAISE(ABORT, 'the write is refused'); END");
    }

    private static void execute(Path database, String sql) {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException failure) {
            throw new AssertionError("the test could not prepare the database", failure);
        }
    }

    /** What a surface answered: its exit code, its status, or 1 for a tool result in error. */
    private record Outcome(int status, String text) {
    }

    /** The three surfaces over one database, one catalog of providers and one recorder. */
    private record Surfaces(Path dataDirectory, Path database, String projectId, OperationalRuntime runtime,
                            PublishableProviderCatalog providers) {
        Outcome cli() {
            return runCli("sync", "--project", projectId);
        }

        Outcome runCli(String... command) {
            String[] arguments = new String[command.length + 2];
            arguments[0] = "--data-dir";
            arguments[1] = dataDirectory.toString();
            System.arraycopy(command, 0, arguments, 2, command.length);
            Properties properties = new Properties();
            properties.setProperty("os.name", System.getProperty("os.name"));
            properties.setProperty("user.home", dataDirectory.resolveSibling("home").toString());
            ByteArrayOutputStream written = new ByteArrayOutputStream();
            try (PrintStream stream = new PrintStream(written, true, StandardCharsets.UTF_8)) {
                int exitCode = new MorpheusProjectCli(runtime.recorder(), providers)
                        .run(arguments, stream, stream, Map.of(), properties);
                return new Outcome(exitCode, written.toString(StandardCharsets.UTF_8));
            }
        }

        Outcome http() throws IOException, InterruptedException {
            try (MorpheusHttpServer server =
                         MorpheusHttpServer.start(database, "127.0.0.1", 0, runtime, providers);
                 HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
                HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(
                                "http://" + server.host() + ":" + server.port() + "/api/v1/projects/" + projectId + "/sync"))
                        .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
                return new Outcome(response.statusCode(), response.body());
            }
        }

        Outcome mcp() {
            McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                            database,
                            new ExternalReferenceResolverRegistry(List.of()),
                            McpServerTestDefaults.unconfiguredTechnicalContext(),
                            McpServerTestDefaults.deniedWriteCapability(),
                            runtime.recorder(),
                            providers)
                    .stream()
                    .filter(specification -> specification.tool().name().equals("sync_project"))
                    .findFirst().orElseThrow()
                    .callHandler().apply(null, McpSchema.CallToolRequest.builder("sync_project")
                            .arguments(Map.of("projectId", projectId)).build());
            return new Outcome(Boolean.TRUE.equals(result.isError()) ? 1 : 0,
                    ((McpSchema.TextContent) result.content().getFirst()).text());
        }

        Optional<KnowledgeSnapshotId> activeSnapshot() {
            try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
                return store.activeSnapshot(ProjectSpecificationId.parse(projectId)).map(KnowledgeSnapshotMetadata::id);
            }
        }

        Optional<KnowledgeSnapshotId> predecessorOf(KnowledgeSnapshotId snapshot) {
            try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
                return store.findSnapshot(snapshot).flatMap(KnowledgeSnapshotMetadata::predecessorId);
            }
        }

        long internalErrors() {
            Map<String, Long> counters = runtime.metrics().snapshot().counters();
            return counters.getOrDefault(SuppressedFailureFamily.HTTP_INTERNAL_ERROR.counter(), 0L)
                    + counters.getOrDefault(SuppressedFailureFamily.CLI_INTERNAL_ERROR.counter(), 0L);
        }
    }

    private static Path copyOfFixture(Path copy) throws IOException {
        Path source = RepositoryRoot.fixture("openspec-basic");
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

    private static Path aSpecification(Path workspace) throws IOException {
        try (var files = Files.walk(workspace.resolve("openspec/specs"))) {
            return files.filter(path -> path.getFileName().toString().equals("spec.md")).sorted().findFirst().orElseThrow();
        }
    }

    private static void touchASpecification(Path workspace) throws IOException {
        Path specification = aSpecification(workspace);
        Files.writeString(specification, Files.readString(specification) + "\nA line added before the refusal.\n");
    }
}
