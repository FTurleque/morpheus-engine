package com.morpheus.api.remote;

import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.api.ApiTestProviders;
import com.morpheus.api.RepositoryRoot;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.ProjectCompositionSynchronization;
import com.morpheus.application.sync.ProjectSyncState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.sqlite.runtime.SqliteOperationRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A remote client that may write learns who refreshes a composed project, and where, without any server location. */
class RemoteSynchronizationOfAComposedProjectTest {
    @TempDir
    Path temp;

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();

    @Test
    void theRemoteServerRefusesToReplaceACompositionAndWritesNothing() throws Exception {
        Path root = Files.createDirectory(temp.resolve("workspaces"));
        Path workspace = root.resolve("composed");
        copy(RepositoryRoot.fixture("openspec-basic"), workspace);
        compose(workspace);
        Recorded before = recorded();
        assertEquals(2, before.composition().orElseThrow().providers().size());
        Path identities = temp.resolve("remote-auth.txt");
        var writer = MorpheusRemoteIdentityFile.create(identities, "writer", MorpheusRemoteRole.WRITE);
        MorpheusRemoteIdentityFile.create(identities, "admin", MorpheusRemoteRole.ADMIN);
        Path keyStore = RemoteHttpTestSupport.createKeyStore(temp.resolve("remote.p12"));

        HttpResponse<String> refused;
        try (MorpheusRemoteHttpServer server = MorpheusRemoteHttpServer.start(
                database(), temp.resolve("backups"), temp.resolve("provider-plugins"),
                AllowedWorkspaceRoots.of(List.of(root)), "127.0.0.1", 0, identities, keyStore,
                RemoteHttpTestSupport.KEYSTORE_PASSWORD.toCharArray(), 1,
                new ExternalReferenceResolverRegistry(List.of()),
                () -> new ExternalIntegrationStatus("MINOS", "DISABLED", false, "test", Map.of()),
                new DisabledTechnicalContextProvider("NEXUS", "test"),
                project -> ChangeWriteCapabilityObservation.denied("test"),
                ApiTestProviders.catalog(), OperationalRuntime.of(OperationalLogMode.OFF))) {
            refused = RemoteHttpTestSupport.send(
                    RemoteHttpTestSupport.trustedClient(keyStore),
                    URI.create("https://127.0.0.1:" + server.port() + "/api/v1/projects/" + projectId + "/sync"),
                    "POST", writer.token(), null);
        }

        String body = refused.body();
        assertEquals(409, refused.statusCode(), body);
        assertTrue(body.contains("STATE_CONFLICT") && body.contains("structured-markdown"), body);
        assertTrue(body.contains("morpheus composition sync --project " + projectId), body);
        assertTrue(body.contains("on the machine that holds the MORPHEUS database"), body);
        assertFalse(body.contains("--replace-composition") || body.contains("--force"), body);
        assertFalse(body.contains("workspaces") || body.contains(temp.getFileName().toString()), body);
        assertEquals(before, recorded());
    }

    /** Everything a synchronization could have moved, the abandoned candidates included. */
    private record Recorded(
            List<KnowledgeSnapshotMetadata> snapshots,
            Optional<CompositionSnapshotState> composition,
            Optional<ProjectSyncState> state) {
    }

    private Recorded recorded() {
        try (SqliteOperationRuntime runtime = SqliteOperationRuntime.open(database(), OperationalRecorder.noop())) {
            return new Recorded(
                    runtime.snapshots().listSnapshots(projectId),
                    runtime.compositions().find(runtime.snapshots().activeSnapshot(projectId).orElseThrow().id()),
                    runtime.syncState().findSyncState(projectId));
        }
    }

    private void compose(Path workspace) {
        try (SqliteOperationRuntime runtime = SqliteOperationRuntime.open(database(), OperationalRecorder.noop())) {
            runtime.snapshots().putProject(new ProjectStoreEntry(
                    projectId, SourceLocator.file(workspace.toString()), new ProviderId("openspec")));
            new ProjectCompositionSynchronization(
                    runtime.snapshots(), runtime.requirements(), runtime.content(), runtime.traceability(),
                    runtime.identities(), runtime.compositions(), runtime.syncState(),
                    OperationalRecorder.noop(), Clock.systemUTC())
                    .synchronize(projectId, ApiTestProviders.catalog(), workspace, Optional.of("C"));
        }
    }

    private Path database() {
        return temp.resolve("morpheus.db");
    }

    private static void copy(Path source, Path target) throws Exception {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path copied = target.resolve(source.relativize(file).toString());
                Files.createDirectories(copied.getParent());
                Files.copy(file, copied);
            }
        }
    }
}
