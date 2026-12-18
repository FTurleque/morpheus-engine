package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.reference.ExternalReference;
import com.morpheus.domain.reference.ExternalReferenceId;
import com.morpheus.domain.reference.ExternalReferenceResolutionReason;
import com.morpheus.domain.reference.ExternalReferenceResolutionState;
import com.morpheus.domain.reference.ExternalReferenceTarget;
import com.morpheus.domain.reference.ResolvedExternalTarget;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Snapshot-scoped external references: what a reference keeps once stored, and what a read is allowed to see.
 *
 * <p>A reference carries four things a column can quietly drop -- its optional coordinates, the attributes of its
 * resolved target, its provenance and its resolution history -- and two ways to be wrong without an error: leaking
 * into another snapshot, and being overwritten by a different definition under the same identity. Each is asserted
 * against a real database, read back through a second store opened on the same file.</p>
 */
class SqliteExternalReferenceStorePersistenceTest {
    private static final Instant OBSERVED = Instant.parse("2026-11-17T09:00:00Z");
    private static final Instant RESOLVED_AT = Instant.parse("2026-11-17T10:00:00Z");
    private static final Instant LOST_AT = Instant.parse("2026-11-17T11:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void aResolvedReferenceKeepsItsTargetItsAttributesItsProvenanceAndItsHistoryAfterAReopen() {
        Path database = tempDir.resolve("resolved.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        DomainIdentity owner = DomainIdentity.generate();
        ExternalReference reference = unvalidatedReference(ExternalReferenceId.generate(), owner, fullTarget(), Optional.of(provenance()))
                .resolvedAs(new ResolvedExternalTarget(
                        new ExternalReferenceTarget("jira", Optional.of("MORPH"), "issue", "MORPH-42", Optional.of("7")),
                        Map.of("title", "Close the audit", "status", "Done")), RESOLVED_AT);

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            store.putReference(snapshotId, reference);
        }

        try (SqliteExternalReferenceStore reopened = new SqliteExternalReferenceStore(database)) {
            ExternalReference read = reopened.findReference(snapshotId, reference.id()).orElseThrow();
            assertEquals(reference, read);
            assertEquals(ExternalReferenceResolutionState.RESOLVED, read.resolutionState());
            assertEquals(Map.of("title", "Close the audit", "status", "Done"),
                    read.resolvedTarget().orElseThrow().attributes());
            assertEquals(1, read.history().size());
            assertEquals(ExternalReferenceResolutionState.UNVALIDATED, read.history().getFirst().previousState());
            assertEquals(RESOLVED_AT, read.history().getFirst().occurredAt());
            assertEquals(provenance(), read.provenance().orElseThrow());
        }
    }

    @Test
    void aReferenceThatWasNeverResolvedKeepsNoResolvedTargetNoAttributesAndNoProvenance() {
        Path database = tempDir.resolve("unvalidated.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        ExternalReference reference = unvalidatedReference(
                ExternalReferenceId.generate(), DomainIdentity.generate(),
                new ExternalReferenceTarget("github", Optional.empty(), "pull-request", "12", Optional.empty()),
                Optional.empty());

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            store.putReference(snapshotId, reference);
        }

        try (SqliteExternalReferenceStore reopened = new SqliteExternalReferenceStore(database)) {
            ExternalReference read = reopened.findReference(snapshotId, reference.id()).orElseThrow();
            assertEquals(reference, read);
            assertEquals(Optional.empty(), read.resolvedTarget());
            assertEquals(Optional.empty(), read.provenance());
            assertEquals(Optional.empty(), read.target().project());
            assertEquals(Optional.empty(), read.target().revision());
            assertEquals(List.of(), read.history());
        }
    }

    @Test
    void aReferenceThatWasResolvedAndThenLostIsStaleAndKeepsBothEventsInOrder() {
        Path database = tempDir.resolve("stale.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        ExternalReference stale = unvalidatedReference(ExternalReferenceId.generate(), DomainIdentity.generate(), fullTarget(), Optional.empty())
                .resolvedAs(new ResolvedExternalTarget(fullTarget(), Map.of()), RESOLVED_AT)
                .notFound(ExternalReferenceResolutionReason.TARGET_NOT_FOUND,
                        ExternalReferenceResolutionReason.TARGET_REMOVED, LOST_AT);

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            store.putReference(snapshotId, stale);
        }

        try (SqliteExternalReferenceStore reopened = new SqliteExternalReferenceStore(database)) {
            ExternalReference read = reopened.findReference(snapshotId, stale.id()).orElseThrow();
            assertEquals(ExternalReferenceResolutionState.STALE, read.resolutionState());
            assertEquals(ExternalReferenceResolutionReason.TARGET_REMOVED, read.resolutionReason());
            assertEquals(Optional.empty(), read.resolvedTarget());
            assertEquals(List.of(RESOLVED_AT, LOST_AT),
                    read.history().stream().map(event -> event.occurredAt()).toList());
            assertEquals(List.of(ExternalReferenceResolutionState.RESOLVED, ExternalReferenceResolutionState.STALE),
                    read.history().stream().map(event -> event.newState()).toList());
        }
    }

    @Test
    void theReferencesOfAnOwnerAreReadInIdentityOrderAndOnlyFromTheSnapshotThatHoldsThem() {
        Path database = tempDir.resolve("owner.db");
        KnowledgeSnapshotId first = snapshot(database);
        KnowledgeSnapshotId second = snapshot(database);
        DomainIdentity owner = DomainIdentity.generate();
        DomainIdentity otherOwner = DomainIdentity.generate();
        ExternalReference a = unvalidated(owner, "A-1");
        ExternalReference b = unvalidated(owner, "B-2");
        ExternalReference foreign = unvalidated(otherOwner, "C-3");

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            store.putReference(first, b);
            store.putReference(first, a);
            store.putReference(first, foreign);
            store.putReference(second, unvalidated(owner, "D-4"));
        }

        try (SqliteExternalReferenceStore reopened = new SqliteExternalReferenceStore(database)) {
            List<ExternalReference> read = reopened.findByOwner(first, owner);
            assertEquals(List.of(a, b).stream().sorted(java.util.Comparator.comparing(ExternalReference::id)).toList(),
                    read, "the owner's references, by identity, without the other owner's");
            assertEquals(1, reopened.findByOwner(second, owner).size(), "the second snapshot holds its own");
            assertEquals(List.of(), reopened.findByOwner(first, DomainIdentity.generate()));
            assertEquals(Optional.empty(), reopened.findReference(second, a.id()),
                    "a reference stored in one snapshot is not found in another");
        }
    }

    @Test
    void storingTheSameReferenceAgainChangesNothing() {
        Path database = tempDir.resolve("idempotent.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        ExternalReference reference = unvalidatedReference(ExternalReferenceId.generate(), DomainIdentity.generate(), fullTarget(), Optional.empty())
                .withoutResolver(RESOLVED_AT);

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            store.putReference(snapshotId, reference);
            store.putReference(snapshotId, reference);

            assertEquals(reference, store.findReference(snapshotId, reference.id()).orElseThrow());
            assertEquals(1, store.findReference(snapshotId, reference.id()).orElseThrow().history().size(),
                    "the history is not written twice");
            assertEquals(List.of(reference), store.findByOwner(snapshotId, reference.ownerId()));
        }
    }

    @Test
    void aDifferentDefinitionUnderAnExistingIdentityIsRefusedAndTheStoredOneIsKept() {
        Path database = tempDir.resolve("collision.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        ExternalReferenceId id = ExternalReferenceId.generate();
        DomainIdentity owner = DomainIdentity.generate();
        ExternalReference original = unvalidatedReference(id, owner, fullTarget(), Optional.empty());
        ExternalReference different = original.withoutResolver(RESOLVED_AT);

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            store.putReference(snapshotId, original);

            KnowledgeStoreException refusal = assertThrows(
                    KnowledgeStoreException.class, () -> store.putReference(snapshotId, different));

            assertEquals("external reference identity collision in snapshot: " + id, refusal.getMessage());
            assertEquals(original, store.findReference(snapshotId, id).orElseThrow(), "the stored reference is kept");
        }
    }

    @Test
    void aSnapshotThatDoesNotExistRefusesEveryOperationByNameAndStoresNothing() {
        Path database = tempDir.resolve("unknown-snapshot.db");
        KnowledgeSnapshotId known = snapshot(database);
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();
        ExternalReference reference = unvalidatedReference(
                ExternalReferenceId.generate(), DomainIdentity.generate(), fullTarget(), Optional.empty());
        String refusal = "snapshot not found for external reference: " + unknown;

        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            assertEquals(refusal, assertThrows(KnowledgeStoreException.class,
                    () -> store.putReference(unknown, reference)).getMessage());
            assertEquals(refusal, assertThrows(KnowledgeStoreException.class,
                    () -> store.findReference(unknown, reference.id())).getMessage());
            assertEquals(refusal, assertThrows(KnowledgeStoreException.class,
                    () -> store.findByOwner(unknown, reference.ownerId())).getMessage());
            assertTrue(store.findByOwner(known, reference.ownerId()).isEmpty(), "nothing was stored elsewhere");
        }
    }

    @Test
    void aNullArgumentIsRefusedByItsName() {
        Path database = tempDir.resolve("null.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        try (SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(database)) {
            assertEquals("snapshotId", assertThrows(NullPointerException.class,
                    () -> store.putReference(null, null)).getMessage());
            assertEquals("reference", assertThrows(NullPointerException.class,
                    () -> store.putReference(snapshotId, null)).getMessage());
            assertEquals("referenceId", assertThrows(NullPointerException.class,
                    () -> store.findReference(snapshotId, null)).getMessage());
            assertEquals("ownerId", assertThrows(NullPointerException.class,
                    () -> store.findByOwner(snapshotId, null)).getMessage());
        }
    }

    @Test
    void closingAStoreTwiceIsHarmless() {
        SqliteExternalReferenceStore store = new SqliteExternalReferenceStore(tempDir.resolve("closed.db"));
        store.close();
        store.close();
        assertEquals("SQLite external reference store is closed", assertThrows(
                KnowledgeStoreException.class, () -> store.findByOwner(KnowledgeSnapshotId.generate(),
                        DomainIdentity.generate())).getMessage());
    }

    private static ExternalReference unvalidated(DomainIdentity owner, String externalId) {
        return unvalidatedReference(
                ExternalReferenceId.generate(), owner,
                new ExternalReferenceTarget("jira", Optional.empty(), "issue", externalId, Optional.empty()),
                Optional.empty());
    }

    private static ExternalReferenceTarget fullTarget() {
        return new ExternalReferenceTarget("jira", Optional.of("MORPH"), "issue", "MORPH-42", Optional.of("7"));
    }

    private static Provenance provenance() {
        return new Provenance(
                new ProviderId("openspec"),
                Optional.of("1"),
                SourceLocator.file("specs/audit.md"),
                Optional.of("REF-1"),
                Optional.of("revision-1"),
                EvidenceId.parse("018f0000-0000-7000-8000-000000000001"));
    }

    private KnowledgeSnapshotId snapshot(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
            store.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.BUILDING,
                    Optional.of("revision"), OBSERVED));
        }
        return snapshotId;
    }

    private static ExternalReference unvalidatedReference(
            ExternalReferenceId id,
            DomainIdentity ownerId,
            ExternalReferenceTarget target,
            Optional<Provenance> provenance) {
        return new ExternalReference(id, ownerId, target,
                ExternalReferenceResolutionState.UNVALIDATED, ExternalReferenceResolutionReason.NOT_ATTEMPTED,
                Optional.empty(), provenance, List.of());
    }
}
