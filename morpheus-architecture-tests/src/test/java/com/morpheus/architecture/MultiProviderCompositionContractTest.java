package com.morpheus.architecture;

import com.morpheus.application.composition.CompositionEntityType;
import com.morpheus.application.composition.CompositionResolution;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.MultiProviderCompositionService;
import com.morpheus.application.composition.MultiProviderReadService;
import com.morpheus.application.composition.ProviderCompositionSource;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.operability.OperationalExecution;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationContentReader;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationProvider;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import com.morpheus.store.memory.MemoryCompositionStateStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteCompositionStateStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiProviderCompositionContractTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void twoRealProvidersComposeDeterministicallyAndPersistAcrossSqliteReopen() {
        Path workspace = RepositoryRoot.fixture("openspec-basic");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        ProviderReadRequest request = ProviderReadRequest.all(workspace, projectId);
        EntityIdentityResolver identities = new StableIdentityResolver();
        MultiProviderReadService service = new MultiProviderReadService(
                List.of(
                        new OpenSpecSpecificationContentReader(),
                        new StructuredMarkdownSpecificationContentReader()),
                new MultiProviderCompositionService(),
                new OperationalExecution(OperationalRecorder.noop()));

        var result = service.read(
                request,
                identities,
                List.of(
                        new ProviderCompositionSource(OpenSpecSpecificationProvider.ID, 100, true),
                        new ProviderCompositionSource(StructuredMarkdownSpecificationProvider.ID, 50, true)));

        assertEquals(OpenSpecSpecificationProvider.ID, result.primaryProviderId());
        assertEquals(2, result.contributions().size());
        assertTrue(result.contributions().stream().allMatch(item -> item.available()));
        assertTrue(result.content().requirements().size() >= 4);
        assertTrue(result.conflicts().stream().anyMatch(conflict ->
                conflict.entityType() == CompositionEntityType.REQUIREMENT
                        && conflict.logicalKey().equals("auth-session/session-expiration")
                        && conflict.field().equals("statement")
                        && conflict.resolution() == CompositionResolution.PRECEDENCE_RECORDED
                        && conflict.selectedProviderId().orElseThrow().equals(OpenSpecSpecificationProvider.ID)));
        assertTrue(result.conflicts().stream().anyMatch(conflict ->
                conflict.entityType() == CompositionEntityType.REQUIREMENT
                        && conflict.logicalKey().equals("auth-session/session-expiration")
                        && conflict.field().equals("ownerSpecification")
                        && conflict.candidates().stream().map(item -> item.value()).toList().containsAll(
                                List.of("auth-session", "auth-security"))));
        assertTrue(result.conflicts().stream().anyMatch(conflict ->
                conflict.entityType() == CompositionEntityType.IDENTITY
                        && conflict.logicalKey().equals("auth-session/session-expiration")
                        && conflict.field().equals("entityType")
                        && conflict.candidates().stream().map(item -> item.value()).toList().containsAll(
                                List.of("REQUIREMENT", "CHANGE"))));
        assertFalse(result.conflicts().stream().anyMatch(conflict -> conflict.candidates().size() < 2));

        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        CompositionSnapshotState expected = CompositionSnapshotState.from(snapshotId, result);
        ProjectStoreEntry project = new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec"));
        KnowledgeSnapshotMetadata snapshot = new KnowledgeSnapshotMetadata(
                snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.BUILDING, Optional.of("revision"),
                Instant.parse("2026-12-16T09:00:00Z"));

        var snapshots = new MemorySpecificationKnowledgeStore();
        snapshots.putProject(project);
        snapshots.putSnapshot(snapshot);
        var memory = new MemoryCompositionStateStore(snapshots);
        memory.save(expected);
        assertEquals(expected, memory.find(snapshotId).orElseThrow());

        Path database = temporaryDirectory.resolve("composition.db");
        try (var core = new SqliteSpecificationKnowledgeStore(database)) {
            core.putProject(project);
            core.putSnapshot(snapshot);
        }
        try (var sqlite = new SqliteCompositionStateStore(database)) {
            sqlite.save(expected);
            assertEquals(expected, sqlite.find(snapshotId).orElseThrow());
        }
        try (var reopened = new SqliteCompositionStateStore(database)) {
            assertEquals(expected, reopened.find(snapshotId).orElseThrow());
        }
    }

    @Test
    void unavailableOptionalProviderDoesNotFailAValidRequiredContribution() {
        Path workspace = RepositoryRoot.fixture("openspec-basic");
        MultiProviderReadService service = new MultiProviderReadService(
                List.of(new OpenSpecSpecificationContentReader()),
                new MultiProviderCompositionService(),
                new OperationalExecution(OperationalRecorder.noop()));

        var result = service.read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new StableIdentityResolver(),
                List.of(
                        new ProviderCompositionSource(OpenSpecSpecificationProvider.ID, 100, true),
                        new ProviderCompositionSource(new ProviderId("optional-missing"), 10, false)));

        assertEquals(2, result.contributions().size());
        assertTrue(result.contributions().stream()
                .filter(item -> item.providerId().value().equals("optional-missing"))
                .noneMatch(item -> item.available()));
        assertFalse(result.content().requirements().isEmpty());
    }

    @Test
    void unavailableRequiredProviderFailsExplicitly() {
        Path workspace = RepositoryRoot.fixture("openspec-basic");
        MultiProviderReadService service = new MultiProviderReadService(
                List.of(new OpenSpecSpecificationContentReader()),
                new MultiProviderCompositionService(),
                new OperationalExecution(OperationalRecorder.noop()));

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> service.read(
                ProviderReadRequest.all(workspace, ProjectSpecificationId.generate()),
                new StableIdentityResolver(),
                List.of(
                        new ProviderCompositionSource(OpenSpecSpecificationProvider.ID, 100, true),
                        new ProviderCompositionSource(new ProviderId("required-missing"), 90, true))));

        assertTrue(failure.getMessage().contains("required provider contribution is unavailable"));
    }

    private static final class StableIdentityResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            return identities.computeIfAbsent(
                    providerId.value() + "|" + entityType + "|" + externalId,
                    ignored -> DomainIdentity.generate());
        }
    }
}
