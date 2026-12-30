package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A remote caller must never learn a server pathname it did not supply.
 *
 * <p>{@code POST /projects/{id}/sync} is reachable remotely by a WRITE caller, and it answers an incomplete
 * scan with the scan's failures. Those failures are written by the platform, not by MORPHEUS:
 * {@link java.nio.file.AccessDeniedException} reports the pathname and nothing else. The route answers with the
 * stable code and drops any value that names a location.</p>
 *
 * <p>The incomplete scan is provoked with a real unreadable file rather than a stub, so what is asserted is the
 * response of the running server. Removing read permission is reproducible only where POSIX permissions
 * exist; {@link MorpheusProjectSyncApiServiceContractTest} carries the platform-independent half.</p>
 */
class MorpheusProjectSyncDisclosureTest {

    @TempDir
    Path tempDirectory;

    private final ApiTestSupport http = new ApiTestSupport();

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void anUnreadableSourceNeverPutsTheServerPathnameInTheHttpAnswer() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("classified").resolve("workspace"));
        Path sources = Files.createDirectory(workspace.resolve("openspec"));
        Files.writeString(sources.resolve("config.yaml"), "schema: spec-driven" + System.lineSeparator(), StandardCharsets.UTF_8);
        Path unreadable = Files.writeString(sources.resolve("spec.md"), "# spec", StandardCharsets.UTF_8);

        Path database = tempDirectory.resolve("morpheus.db");
        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            assertEquals(201, created.status(), created.body());
            String projectId = http.field(created.body(), "projectId");
            Files.setPosixFilePermissions(unreadable, PosixFilePermissions.fromString("---------"));

            ApiTestSupport.Response sync = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(409, sync.status(), sync.body());

            String body = sync.body();
            assertFalse(body.contains(workspace.toString()),
                    () -> "the answer disclosed the server workspace pathname: " + body);
            assertFalse(body.contains(unreadable.toString()),
                    () -> "the answer disclosed the unreadable source pathname: " + body);
            assertFalse(body.contains("classified"),
                    () -> "the answer disclosed a server directory name: " + body);
            assertFalse(body.contains(tempDirectory.toString()),
                    () -> "the answer disclosed the server temporary root: " + body);

            assertTrue(body.contains("source scan is incomplete"), body);
            assertTrue(body.contains("SOURCE_UNREADABLE"),
                    () -> "the answer must still name why the scan failed: " + body);
        } finally {
            Files.setPosixFilePermissions(
                    tempDirectory.resolve("classified").resolve("workspace").resolve("openspec").resolve("spec.md"),
                    PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    void aProviderTheServerDoesNotPackageIsAnsweredWithThePackagedOnesAndWithoutTheWorkspace() throws Exception {
        Path workspace = ApiTestProviders.openSpecWorkspace(tempDirectory.resolve("classified").resolve("workspace"));
        Path database = tempDirectory.resolve("morpheus.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore projects = new SqliteSpecificationKnowledgeStore(database)) {
            projects.putProject(new ProjectStoreEntry(
                    projectId, SourceLocator.file(workspace.toString()), new ProviderId("retired")));
        }

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response sync = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, sync.status(), sync.body());
            assertTrue(sync.body().contains("the provider of this project is not packaged by this launcher: retired"
                    + "; packaged providers: openspec, structured-markdown"), sync.body());
            assertFalse(sync.body().contains("classified"),
                    () -> "the answer disclosed a server directory name: " + sync.body());
        }
    }

    /** The same refusal whether or not the server confines its workspaces, and without the registered path. */
    @Test
    void aProjectWhoseDirectoryIsGoneIsTheSameRefusalOfStateWithAndWithoutAllowedRoots() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("classified"));
        Path database = tempDirectory.resolve("morpheus.db");
        ProjectSpecificationId gone = project(database, SourceLocator.file(root.resolve("workspace").toString()));
        ProjectSpecificationId notLocal = project(database, new SourceLocator("git", "classified/specs"));
        String goneRefusal = "project workspace is no longer a directory: " + gone;
        String notLocalRefusal = "project workspace is not a local directory: " + notLocal
                + " is registered with the scheme git";

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            for (var expected : Map.of(gone, goneRefusal, notLocal, notLocalRefusal).entrySet()) {
                ApiTestSupport.Response sync = http.post(server, "/projects/" + expected.getKey() + "/sync");

                assertEquals(409, sync.status(), sync.body());
                assertTrue(sync.body().contains("\"" + expected.getValue() + "\""), sync.body());
                assertFalse(sync.body().contains("classified"), sync.body());
            }
        }
        MorpheusProjectSyncApiService confined = confinedTo(database, ApiTestProviders.catalog(), root);
        for (var expected : Map.of(gone, goneRefusal, notLocal, notLocalRefusal).entrySet()) {
            String projectId = expected.getKey().toString();
            assertEquals(expected.getValue(), assertThrows(IllegalStateException.class,
                    () -> confined.sync(projectId, Optional.empty())).getMessage());
        }
    }

    /** Otherwise a caller who may only synchronize would learn which directories of the server exist. */
    @Test
    void aDirectoryOutsideTheAllowedRootsIsRefusedAlikeWhetherItExistsOrNot() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("allowed"));
        Path outside = ApiTestProviders.openSpecWorkspace(tempDirectory.resolve("outside"));
        Path database = tempDirectory.resolve("morpheus.db");
        List<Path> read = new ArrayList<>();
        MorpheusProjectSyncApiService confined = confinedTo(database, readingInto(read), root);

        for (Path workspace : List.of(outside, tempDirectory.resolve("never-created"))) {
            String projectId = project(database, SourceLocator.file(workspace.toString())).toString();

            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    () -> confined.sync(projectId, Optional.empty()));

            assertEquals("workspace is outside the server-configured allowed roots", refused.getMessage(),
                    workspace.toString());
        }
        assertEquals(List.of(), read, "no source is read before the directory is admitted");
    }

    @Test
    void aSymbolicLinkInsideAnAllowedRootIsRefusedAlikeWhateverItLeadsTo() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("allowed"));
        ApiTestProviders.openSpecWorkspace(tempDirectory.resolve("outside/project"));
        assumeTrue(AllowedWorkspaceRootsTest.createSymlink(root.resolve("linked"), tempDirectory.resolve("outside")),
                "symbolic links cannot be created in this environment");

        assertLinkRefusedBySync(root);
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void aJunctionInsideAnAllowedRootIsRefusedAlikeWhateverItLeadsTo() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("allowed"));
        ApiTestProviders.openSpecWorkspace(tempDirectory.resolve("outside/project"));
        AllowedWorkspaceRootsTest.createJunction(root.resolve("linked"), tempDirectory.resolve("outside"));

        assertLinkRefusedBySync(root);
    }

    private void assertLinkRefusedBySync(Path root) {
        Path database = tempDirectory.resolve("morpheus.db");
        List<Path> read = new ArrayList<>();
        MorpheusProjectSyncApiService confined = confinedTo(database, readingInto(read), root);
        for (String linked : List.of("linked", "linked/project", "linked/missing")) {
            String projectId = project(database, SourceLocator.file(root.resolve(linked).toString())).toString();

            IllegalArgumentException refused = assertThrows(
                    IllegalArgumentException.class, () -> confined.sync(projectId, Optional.empty()), linked);

            assertEquals("symbolic workspace path is not allowed", refused.getMessage(), linked);
        }
        assertEquals(List.of(), read);
    }

    /**
     * The outer root is replaced since the start, the inner one is put back as it was and admits its projects: the policy
     * that decides what is read asks the outer root too.
     */
    @Test
    void theCompletePolicyStillDecidesOnAnExistingDirectoryTheAdmissionLetsThrough() throws Exception {
        Path outer = Files.createDirectory(tempDirectory.resolve("outer"));
        Path inner = Files.createDirectory(outer.resolve("inner"));
        Path workspace = ApiTestProviders.openSpecWorkspace(inner.resolve("project"));
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(outer, inner));
        Path database = tempDirectory.resolve("morpheus.db");
        List<Path> read = new ArrayList<>();
        MorpheusProjectSyncApiService confined = new MorpheusProjectSyncApiService(
                database, OperationalRecorder.noop(), Optional.of(roots), readingInto(read));
        String projectId = project(database, SourceLocator.file(workspace.toString())).toString();
        AllowedWorkspaceRootsTest.awaitFileSystemClockTickAfterCreationOf(outer, tempDirectory);
        Path replaced = tempDirectory.resolve("outer-original");
        Files.move(outer, replaced);
        Files.createDirectory(outer);
        Files.move(replaced.resolve("inner"), inner);
        roots.requireInsideRoots(workspace);

        IllegalArgumentException refused = assertThrows(
                IllegalArgumentException.class, () -> confined.sync(projectId, Optional.empty()));

        assertEquals("a server-configured workspace root changed after startup", refused.getMessage());
        assertEquals(List.of(), read);
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the default file system of Windows ignores the case of a name")
    void aDirectoryGoneFromItsAllowedRootIsOneWhateverTheCaseItWasRegisteredIn() throws Exception {
        Path root = Files.createDirectory(tempDirectory.resolve("allowed"));
        Path database = tempDirectory.resolve("morpheus.db");
        String gone = project(database, SourceLocator.file(tempDirectory.resolve("ALLOWED/GONE").toString())).toString();

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> confinedTo(database, ApiTestProviders.catalog(), root).sync(gone, Optional.empty()));

        assertEquals("project workspace is no longer a directory: " + gone, refused.getMessage());
    }

    /** The OpenSpec provider, which writes down each workspace it is asked to read. */
    private static PublishableProviderCatalog readingInto(List<Path> read) {
        SpecificationContentReader openSpec = new OpenSpecSpecificationContentReader();
        SpecificationContentReader recording = new SpecificationContentReader() {
            @Override
            public ProviderId providerId() {
                return openSpec.providerId();
            }

            @Override
            public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identities) {
                read.add(request.workspaceRoot());
                return openSpec.read(request, identities);
            }
        };
        return new PublishableProviderCatalog(List.of(new PublishableProvider(new OpenSpecSpecificationProvider(),
                recording, OpenSpecSpecificationProvider.SOURCE_DIRECTORIES, 0)));
    }

    private static MorpheusProjectSyncApiService confinedTo(
            Path database, PublishableProviderCatalog providers, Path root) {
        return new MorpheusProjectSyncApiService(database, OperationalRecorder.noop(),
                Optional.of(AllowedWorkspaceRoots.of(List.of(root))), providers);
    }

    private static ProjectSpecificationId project(Path database, SourceLocator root) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore projects = new SqliteSpecificationKnowledgeStore(database)) {
            projects.putProject(new ProjectStoreEntry(projectId, root, new ProviderId("openspec")));
        }
        return projectId;
    }
}
