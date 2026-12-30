package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.ProviderNotPackagedException;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A project is registered with the provider that supports its workspace, and published through that provider. */
class MorpheusProjectProviderBindingApiServiceContractTest {

    @TempDir
    Path tempDirectory;

    @Test
    void aDirectoryWithoutAnySpecificationSourceIsRefusedUnderItsCodeAndNothingIsPersisted() throws Exception {
        MorpheusProjectRegistryApiService registry = registry(ApiTestProviders.catalog());
        Path empty = Files.createDirectory(tempDirectory.resolve("empty"));

        ApiFailure refused = assertThrows(ApiFailure.class, () -> registry.registerProject(empty.toString()));

        assertEquals(400, refused.status());
        assertTrue(refused.getMessage().startsWith("NO_PROVIDER_FOUND: "), refused.getMessage());
        assertFalse(refused.getMessage().contains(tempDirectory.toString()), refused.getMessage());
        assertEquals(List.of(), registry.listProjects());
    }

    @Test
    void aServerThatPackagesNoProviderRefusesEveryWorkspace() throws Exception {
        MorpheusProjectRegistryApiService registry = registry(PublishableProviderCatalog.none());
        Path workspace = RepositoryRoot.fixture("openspec-basic");

        ApiFailure refused = assertThrows(ApiFailure.class, () -> registry.registerProject(workspace.toString()));

        assertEquals(400, refused.status());
        assertTrue(refused.getMessage().startsWith("NO_PROVIDER_FOUND: "), refused.getMessage());
    }

    @Test
    void aWorkspaceThatTwoProvidersSupportIsRegisteredWithTheOneOfHighestPriorityAndTheOtherIsNamed() throws Exception {
        MorpheusProjectRegistryApiService registry = registry(ApiTestProviders.catalog());

        Map<?, ?> project = (Map<?, ?>) registry.registerProject(
                RepositoryRoot.fixture("openspec-basic").toString()).project();

        assertEquals("openspec", project.get("provider"));
        assertEquals(List.of("structured-markdown"), project.get("otherProviders"));
    }

    @Test
    void aStructuredMarkdownWorkspaceIsRegisteredAndPublishedThroughTheMarkdownProvider() throws Exception {
        Path workspace = Files.createDirectories(tempDirectory.resolve("markdown-only/morpheus")).getParent();
        Files.copy(RepositoryRoot.fixture("openspec-basic").resolve("morpheus/specification.md"),
                workspace.resolve("morpheus/specification.md"));
        MorpheusProjectRegistryApiService registry = registry(ApiTestProviders.catalog());

        Map<?, ?> project = (Map<?, ?>) registry.registerProject(workspace.toString()).project();
        assertEquals("structured-markdown", project.get("provider"));
        assertEquals(List.of(), project.get("otherProviders"));
        String projectId = project.get("projectId").toString();

        Map<?, ?> published = new MorpheusProjectSyncApiService(
                tempDirectory.resolve("registry.db"), OperationalRecorder.noop(), Optional.empty(),
                ApiTestProviders.catalog()).sync(projectId, Optional.empty());

        assertEquals(Boolean.TRUE, published.get("published"), published.toString());
        assertEquals("structured-markdown", ((Map<?, ?>) registry.project(projectId)).get("provider"));
    }

    @Test
    void aProjectWhoseProviderTheServerDoesNotPackageIsRefusedByNameBeforeAnyRead() throws Exception {
        MorpheusProjectRegistryApiService registry = registry(ApiTestProviders.catalog());
        String projectId = ((Map<?, ?>) registry.registerProject(
                RepositoryRoot.fixture("openspec-basic").toString()).project()).get("projectId").toString();
        new MorpheusProjectSyncApiService(tempDirectory.resolve("registry.db"), OperationalRecorder.noop(),
                Optional.empty(), ApiTestProviders.catalog()).sync(projectId, Optional.empty());
        Optional<KnowledgeSnapshotMetadata> active = activeSnapshot(projectId);
        assertTrue(active.isPresent(), "the project has an ACTIVE snapshot before the refusal");

        MorpheusProjectSyncApiService withoutProviders = new MorpheusProjectSyncApiService(
                tempDirectory.resolve("registry.db"), OperationalRecorder.noop(), Optional.empty(),
                PublishableProviderCatalog.none());
        ProviderNotPackagedException refused = assertThrows(ProviderNotPackagedException.class,
                () -> withoutProviders.sync(projectId, Optional.empty()));

        assertEquals("the provider of this project is not packaged by this launcher: openspec"
                + "; packaged providers: none", refused.getMessage());
        assertEquals(active, activeSnapshot(projectId));
    }

    private Optional<KnowledgeSnapshotMetadata> activeSnapshot(String projectId) {
        try (SqliteSpecificationKnowledgeStore snapshots =
                     new SqliteSpecificationKnowledgeStore(tempDirectory.resolve("registry.db"))) {
            return snapshots.activeSnapshot(ProjectSpecificationId.parse(projectId));
        }
    }

    private MorpheusProjectRegistryApiService registry(PublishableProviderCatalog providers) {
        return new MorpheusProjectRegistryApiService(
                tempDirectory.resolve("registry.db"), OperationalRecorder.noop(), Optional.empty(), providers);
    }
}
