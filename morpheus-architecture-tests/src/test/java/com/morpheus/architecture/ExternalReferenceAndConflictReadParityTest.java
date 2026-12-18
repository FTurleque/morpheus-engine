package com.morpheus.architecture;

import com.morpheus.application.composition.CompositionCandidate;
import com.morpheus.application.composition.CompositionConflict;
import com.morpheus.application.composition.CompositionEntityType;
import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionResolution;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.store.ExternalReferenceStore;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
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
import com.morpheus.store.memory.MemoryCompositionStateStore;
import com.morpheus.store.memory.MemoryExternalReferenceStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteCompositionStateStore;
import com.morpheus.store.sqlite.adapter.SqliteExternalReferenceStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The external references of an owner and the composition state of a snapshot read through their ports, on the memory
 * store and on the SQLite store, over the same cases: both return every child value under its own parent, history and
 * candidates in their stored order, an empty history and no resolved target for a reference that has none, and both
 * refuse an unknown snapshot for references with the same message.
 */
class ExternalReferenceAndConflictReadParityTest {
    private static final Instant OBSERVED = Instant.parse("2026-12-17T09:00:00Z");
    private static final ProviderId OPENSPEC = new ProviderId("openspec");
    private static final ProviderId MARKDOWN = new ProviderId("markdown");
    private static final ProviderId SYNTHETIC = new ProviderId("synthetic");

    private final ProjectSpecificationId project = ProjectSpecificationId.generate();
    private final KnowledgeSnapshotId first = KnowledgeSnapshotId.generate();
    private final KnowledgeSnapshotId second = KnowledgeSnapshotId.generate();
    private final DomainIdentity owner = DomainIdentity.generate();
    private final DomainIdentity otherOwner = DomainIdentity.generate();
    private final ExternalReference leading = resolvedTwice(reference(owner, "A-1"), Map.of("title", "A", "status", "Done"));
    private final ExternalReference middle = reference(owner, "B-2");
    private final ExternalReference withoutAttributes = reference(owner, "C-3")
            .resolvedAs(new ResolvedExternalTarget(target("C-3"), Map.of()), OBSERVED);
    private final ExternalReference trailing = resolvedTwice(reference(owner, "D-4"), Map.of("zeta", "z", "alpha", "a"));
    private final ExternalReference foreign = resolvedTwice(reference(otherOwner, "E-5"), Map.of("title", "foreign"));
    private final ExternalReference elsewhere = resolvedTwice(reference(owner, "F-6"), Map.of("title", "elsewhere"));

    @TempDir
    Path tempDir;

    @Test
    void everyChildValueOfAReferenceIsReadUnderItsOwnReferenceAndOwner() {
        onBothReferenceStores(store -> {
            List<ExternalReference> read = store.findByOwner(first, owner);

            assertEquals(byId(leading, middle, withoutAttributes, trailing), read);
            ExternalReference readMiddle = find(read, middle);
            assertEquals(List.of(), readMiddle.history());
            assertEquals(Optional.empty(), readMiddle.resolvedTarget());
            assertEquals(Map.of(), find(read, withoutAttributes).resolvedTarget().orElseThrow().attributes());
            assertEquals(Map.of("alpha", "a", "zeta", "z"),
                    find(read, trailing).resolvedTarget().orElseThrow().attributes());
            assertEquals(trailing.history(), find(read, trailing).history());
            assertEquals(List.of(foreign), store.findByOwner(first, otherOwner));
            assertEquals(List.of(elsewhere), store.findByOwner(second, owner));
        });
    }

    @Test
    void anUnknownSnapshotIsRefusedForReferencesWithTheSameMessage() {
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();

        onBothReferenceStores(store -> assertEquals("snapshot not found for external reference: " + unknown,
                assertThrows(KnowledgeStoreException.class, () -> store.findByOwner(unknown, owner)).getMessage()));
    }

    @Test
    void everyCandidateIsReadUnderItsOwnConflictInCandidateOrder() {
        CompositionSnapshotState firstState = new CompositionSnapshotState(first, OPENSPEC, providers(), List.of(
                conflict(CompositionEntityType.TASK, "TASK-1", "description", 3),
                conflict(CompositionEntityType.REQUIREMENT, "REQ-2", "title", 3),
                conflict(CompositionEntityType.REQUIREMENT, "REQ-1", "description", 2)));
        CompositionSnapshotState secondState = new CompositionSnapshotState(second, OPENSPEC, providers(), List.of(
                conflict(CompositionEntityType.REQUIREMENT, "REQ-1", "title", 2)));

        onBothCompositionStores(store -> {
            store.save(secondState);
            store.save(firstState);

            CompositionSnapshotState read = store.find(first).orElseThrow();

            assertEquals(firstState, read);
            assertEquals(List.of("REQ-1", "REQ-2", "TASK-1"),
                    read.conflicts().stream().map(CompositionConflict::logicalKey).toList());
            assertEquals(List.of(2, 3, 3), read.conflicts().stream().map(found -> found.candidates().size()).toList());
            assertEquals(Optional.of(secondState), store.find(second));
        });
    }

    /** Each store holds the project, two snapshots and the same references, then runs the same case. */
    private void onBothReferenceStores(Consumer<ExternalReferenceStore> scenario) {
        MemorySpecificationKnowledgeStore memorySnapshots = new MemorySpecificationKnowledgeStore();
        seed(memorySnapshots);
        MemoryExternalReferenceStore memory = new MemoryExternalReferenceStore(memorySnapshots);
        storeReferences(memory);
        scenario.accept(memory);

        Path database = tempDir.resolve("reference-read-parity.db");
        try (var sqliteSnapshots = new SqliteSpecificationKnowledgeStore(database)) {
            seed(sqliteSnapshots);
        }
        try (var sqlite = new SqliteExternalReferenceStore(database)) {
            storeReferences(sqlite);
            scenario.accept(sqlite);
        }
    }

    private void onBothCompositionStores(Consumer<CompositionStateStore> scenario) {
        MemorySpecificationKnowledgeStore memorySnapshots = new MemorySpecificationKnowledgeStore();
        seed(memorySnapshots);
        scenario.accept(new MemoryCompositionStateStore(memorySnapshots));

        Path database = tempDir.resolve("composition-read-parity.db");
        try (var sqliteSnapshots = new SqliteSpecificationKnowledgeStore(database)) {
            seed(sqliteSnapshots);
        }
        try (var sqlite = new SqliteCompositionStateStore(database)) {
            scenario.accept(sqlite);
        }
    }

    private void seed(SpecificationKnowledgeStore snapshots) {
        snapshots.putProject(new ProjectStoreEntry(project, SourceLocator.file("workspace"), new ProviderId("openspec")));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                first, project, Optional.empty(), KnowledgeSnapshotState.BUILDING, Optional.of("revision"), OBSERVED));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                second, project, Optional.of(first), KnowledgeSnapshotState.BUILDING, Optional.of("revision"),
                OBSERVED));
    }

    private void storeReferences(ExternalReferenceStore store) {
        List<ExternalReference> stored = new ArrayList<>(List.of(leading, middle, withoutAttributes, trailing));
        Collections.reverse(stored);
        store.putReference(first, foreign);
        stored.forEach(reference -> store.putReference(first, reference));
        store.putReference(second, elsewhere);
    }

    private static ExternalReference find(List<ExternalReference> references, ExternalReference wanted) {
        return references.stream().filter(found -> found.id().equals(wanted.id())).findFirst().orElseThrow();
    }

    private static List<ExternalReference> byId(ExternalReference... references) {
        return List.of(references).stream().sorted(Comparator.comparing(found -> found.id().toString())).toList();
    }

    private static ExternalReference reference(DomainIdentity owner, String externalId) {
        return new ExternalReference(ExternalReferenceId.generate(), owner, target(externalId),
                ExternalReferenceResolutionState.UNVALIDATED, ExternalReferenceResolutionReason.NOT_ATTEMPTED,
                Optional.empty(), Optional.empty(), List.of());
    }

    private static ExternalReferenceTarget target(String externalId) {
        return new ExternalReferenceTarget("jira", Optional.of("MORPH"), "issue", externalId, Optional.of("1"));
    }

    /** Resolved, lost, then resolved again: three events in the history. */
    private static ExternalReference resolvedTwice(ExternalReference reference, Map<String, String> attributes) {
        return reference
                .resolvedAs(new ResolvedExternalTarget(reference.target(), Map.of("title", "first")), OBSERVED)
                .notFound(ExternalReferenceResolutionReason.TARGET_NOT_FOUND,
                        ExternalReferenceResolutionReason.TARGET_REMOVED, OBSERVED.plusSeconds(1))
                .resolvedAs(new ResolvedExternalTarget(reference.target(), attributes), OBSERVED.plusSeconds(2));
    }

    private static List<CompositionProviderState> providers() {
        return List.of(
                new CompositionProviderState(OPENSPEC, 30, true, true, 0),
                new CompositionProviderState(MARKDOWN, 20, false, true, 1),
                new CompositionProviderState(SYNTHETIC, 10, false, true, 0));
    }

    private static CompositionConflict conflict(CompositionEntityType type, String key, String field, int candidates) {
        List<ProviderId> providers = List.of(OPENSPEC, MARKDOWN, SYNTHETIC);
        List<CompositionCandidate> found = new ArrayList<>();
        for (int index = 0; index < candidates; index++) {
            found.add(new CompositionCandidate(
                    providers.get(index), 30 - 10 * index, index == 1 ? "" : key + "/" + field + "/" + index,
                    "source/" + key + "/" + index, "evidence-" + key + "-" + index));
        }
        return new CompositionConflict(
                type, key, field, found, CompositionResolution.PRECEDENCE_RECORDED, Optional.of(OPENSPEC),
                "openspec ranks first");
    }
}
