package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.version.EntityVersion;
import com.morpheus.domain.version.EntityVersionId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Requirement versions: what the store refuses to write, and what it leaves behind when it does.
 *
 * <p>A requirement version belongs to the specification version its snapshot is bound to, keeps one definition under
 * its identity, and is the only CURRENT version of its requirement in its snapshot. Each refusal is asked of a real
 * database and followed by a read of what the snapshot holds, which is what the first write left.</p>
 */
class SqliteRequirementVersionRefusalTest {
    private static final Instant NOW = Instant.parse("2026-11-17T09:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void aSnapshotWithoutABindingAcceptsNoRequirementVersion() {
        Path database = tempDir.resolve("unbound.db");
        KnowledgeSnapshotId snapshotId = snapshot(database, project(database));
        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            RequirementVersionRecord record = record(snapshotId, SpecificationVersionId.generate(),
                    TemporalState.CURRENT, "Sign in");

            assertEquals("snapshot has no specification version binding: " + snapshotId,
                    assertThrows(KnowledgeStoreException.class, () -> store.putRequirementVersion(record))
                            .getMessage());
            assertEquals(List.of(), store.listRequirementVersions(snapshotId));
        }
    }

    @Test
    void aRequirementVersionOfAnotherSpecificationVersionThanTheSnapshotIsRefused() {
        Path database = tempDir.resolve("mismatch.db");
        Bound bound = bound(database);
        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            RequirementVersionRecord record = record(bound.snapshotId(), SpecificationVersionId.generate(),
                    TemporalState.CURRENT, "Sign in");

            assertEquals("requirement version does not match snapshot specification version",
                    assertThrows(KnowledgeStoreException.class, () -> store.putRequirementVersion(record))
                            .getMessage());
            assertEquals(List.of(), store.listRequirementVersions(bound.snapshotId()));
        }
    }

    @Test
    void storingTheSameRecordAgainChangesNothingAndAnotherDefinitionUnderItsIdentityIsRefused() {
        Path database = tempDir.resolve("collision.db");
        Bound bound = bound(database);
        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            RequirementVersionRecord stored = record(bound.snapshotId(), bound.versionId(),
                    TemporalState.CURRENT, "Sign in");
            store.putRequirementVersion(stored);
            store.putRequirementVersion(stored);
            Requirement content = stored.entityVersion().content();
            RequirementVersionRecord other = new RequirementVersionRecord(bound.snapshotId(), new EntityVersion<>(
                    stored.entityVersion().id(), stored.entityVersion().entityIdentity(), bound.versionId(),
                    TemporalState.CURRENT, new Requirement(content.id(), content.specificationId(), content.key(),
                            "Sign out", content.statement(), content.provenance())));

            assertEquals("entity version identity collision: " + stored.entityVersion().id(),
                    assertThrows(KnowledgeStoreException.class, () -> store.putRequirementVersion(other))
                            .getMessage());
            assertEquals(List.of(stored), store.listRequirementVersions(bound.snapshotId()));
        }
    }

    @Test
    void aSecondCurrentVersionOfOneRequirementInASnapshotIsRefused() {
        Path database = tempDir.resolve("current.db");
        Bound bound = bound(database);
        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            RequirementVersionRecord first = record(bound.snapshotId(), bound.versionId(),
                    TemporalState.CURRENT, "Sign in");
            store.putRequirementVersion(first);
            RequirementVersionRecord second = new RequirementVersionRecord(bound.snapshotId(), new EntityVersion<>(
                    EntityVersionId.generate(), first.entityVersion().entityIdentity(), bound.versionId(),
                    TemporalState.CURRENT, first.entityVersion().content()));

            assertEquals("multiple CURRENT requirement versions for the same identity in one snapshot",
                    assertThrows(KnowledgeStoreException.class, () -> store.putRequirementVersion(second))
                            .getMessage());
            assertEquals(List.of(first), store.listRequirementVersions(bound.snapshotId()));
        }
    }

    private Bound bound(Path database) {
        ProjectSpecificationId projectId = project(database);
        KnowledgeSnapshotId snapshotId = snapshot(database, projectId);
        SpecificationVersion version = new SpecificationVersion(
                SpecificationVersionId.generate(), projectId, Optional.of(1L), Optional.empty(),
                Optional.of("rev-1"), NOW, Optional.empty());
        try (SqliteVersionedRequirementStore store = new SqliteVersionedRequirementStore(database)) {
            store.putSpecificationVersion(version);
            store.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshotId, version.id()));
        }
        return new Bound(snapshotId, version.id());
    }

    private static RequirementVersionRecord record(
            KnowledgeSnapshotId snapshotId, SpecificationVersionId versionId, TemporalState state, String title) {
        RequirementId id = new RequirementId(DomainIdentity.generate());
        Requirement requirement = new Requirement(id, new SpecificationId(DomainIdentity.generate()),
                Optional.of("REQ-1"), title, "The system SHALL " + title, new Provenance(
                        new ProviderId("sqlite-refusal"), Optional.empty(), SourceLocator.file("specs/a.md"),
                        Optional.empty(), Optional.empty(), new EvidenceId(DomainIdentity.generate())));
        return new RequirementVersionRecord(snapshotId, new EntityVersion<>(
                EntityVersionId.generate(), id.value(), versionId, state, requirement));
    }

    private ProjectSpecificationId project(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
        }
        return projectId;
    }

    private KnowledgeSnapshotId snapshot(Path database, ProjectSpecificationId projectId) {
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.BUILDING,
                    Optional.of("revision"), NOW));
        }
        return snapshotId;
    }

    private record Bound(KnowledgeSnapshotId snapshotId, SpecificationVersionId versionId) {
    }
}
