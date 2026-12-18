package com.morpheus.architecture;

import com.morpheus.application.composition.CompositionCandidate;
import com.morpheus.application.composition.CompositionConflict;
import com.morpheus.application.composition.CompositionEntityType;
import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionResolution;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemoryCompositionStateStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteCompositionStateStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The composition state read and written through the port, on the memory store and on the SQLite store, over the same
 * cases: both refuse a state for a snapshot that is not stored with the same message and keep nothing of it, both
 * replace a state as a whole, and both answer empty for a snapshot without a state, stored or not.
 */
class CompositionStatePersistenceParityTest {
    private static final ProviderId OPENSPEC = new ProviderId("openspec");
    private static final ProviderId MARKDOWN = new ProviderId("markdown");

    private final ProjectSpecificationId project = ProjectSpecificationId.generate();
    private final KnowledgeSnapshotId stored = KnowledgeSnapshotId.generate();

    @TempDir
    Path tempDir;

    @Test
    void aStateForAnUnknownSnapshotIsRefusedWithTheSameMessageAndNothingOfItIsKept() {
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();

        onBothStores(store -> {
            store.save(conflicted(stored));

            KnowledgeStoreException refused = assertThrows(
                    KnowledgeStoreException.class, () -> store.save(conflicted(unknown)));

            assertEquals("snapshot not found for composition state: " + unknown, refused.getMessage());
            assertEquals(Optional.empty(), store.find(unknown));
            assertEquals(Optional.of(conflicted(stored)), store.find(stored));
        });
    }

    @Test
    void aSecondSaveReplacesTheWholeStateOfTheSnapshot() {
        CompositionSnapshotState second = new CompositionSnapshotState(
                stored, MARKDOWN, List.of(new CompositionProviderState(MARKDOWN, 10, true, true, 0)), List.of());

        onBothStores(store -> {
            store.save(conflicted(stored));
            store.save(second);

            assertEquals(Optional.of(second), store.find(stored));
        });
    }

    @Test
    void aSnapshotWithoutStateAndAnUnknownSnapshotBothReadEmpty() {
        onBothStores(store -> {
            assertEquals(Optional.empty(), store.find(stored));
            assertEquals(Optional.empty(), store.find(KnowledgeSnapshotId.generate()));
        });
    }

    /** Each store holds the project and the one stored snapshot, then runs the same case. */
    private void onBothStores(Consumer<CompositionStateStore> scenario) {
        MemorySpecificationKnowledgeStore memorySnapshots = new MemorySpecificationKnowledgeStore();
        seed(memorySnapshots);
        scenario.accept(new MemoryCompositionStateStore(memorySnapshots));

        Path database = tempDir.resolve("composition-parity.db");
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
                stored, project, Optional.empty(), KnowledgeSnapshotState.BUILDING, Optional.of("revision"),
                Instant.parse("2026-12-16T09:00:00Z")));
    }

    private static CompositionSnapshotState conflicted(KnowledgeSnapshotId snapshotId) {
        return new CompositionSnapshotState(
                snapshotId, OPENSPEC,
                List.of(new CompositionProviderState(OPENSPEC, 20, true, true, 0),
                        new CompositionProviderState(MARKDOWN, 10, false, true, 0)),
                List.of(new CompositionConflict(
                        CompositionEntityType.REQUIREMENT, "REQ-1", "title",
                        List.of(new CompositionCandidate(OPENSPEC, 20, "A", "specs/a.md", "ev-1"),
                                new CompositionCandidate(MARKDOWN, 10, "B", "docs/a.md", "ev-2")),
                        CompositionResolution.PRECEDENCE_RECORDED, Optional.of(OPENSPEC), "openspec ranks first")));
    }
}
