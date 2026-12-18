package com.morpheus.architecture.m19;

import com.morpheus.application.snapshot.SnapshotLifecycleService;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The read of the snapshots a recovery may fail answers the same in the memory store and in the SQLite store: the
 * snapshots of one project that are {@code BUILDING} or {@code VALIDATING}, ordered by instant then identity, whatever
 * the other states of the project hold. Each shipped store declares the read itself, so that none falls back to the
 * full listing of the port.
 *
 * <p>The instants are hard on purpose: their text does not sort as the time does, because the fraction of a second
 * is written with as many digits as it needs.</p>
 */
class UnfinishedSnapshotReadParityTest {
    private static final Instant EARLIER = Instant.parse("2026-12-01T09:59:50Z");
    private static final Instant WHOLE_SECOND = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant HALF_SECOND = Instant.parse("2026-12-01T10:00:00.5Z");
    private static final Instant MILLISECOND = Instant.parse("2026-12-01T10:00:00.001Z");
    private static final Instant MICROSECOND = Instant.parse("2026-12-01T10:00:00.000001Z");
    private static final Instant NEXT_SECOND = Instant.parse("2026-12-01T10:00:01Z");

    @TempDir
    Path tempDir;

    private final ProjectSpecificationId project = ProjectSpecificationId.generate();
    private final ProjectSpecificationId otherProject = ProjectSpecificationId.generate();
    private final ProjectSpecificationId projectWithoutHistory = ProjectSpecificationId.generate();
    private final KnowledgeSnapshotMetadata retired =
            technical(project, Optional.empty(), WHOLE_SECOND.minusSeconds(60));
    private final KnowledgeSnapshotMetadata active =
            technical(project, Optional.of(retired.id()), WHOLE_SECOND.minusSeconds(30));
    private final KnowledgeSnapshotMetadata failed =
            technical(project, Optional.of(active.id()), WHOLE_SECOND.minusSeconds(9));
    private final KnowledgeSnapshotMetadata ready =
            technical(project, Optional.of(active.id()), WHOLE_SECOND.minusSeconds(8));
    private final KnowledgeSnapshotMetadata elsewhere = technical(otherProject, Optional.empty(), WHOLE_SECOND);
    private final List<KnowledgeSnapshotMetadata> unfinished = List.of(
            technical(project, Optional.empty(), HALF_SECOND),
            technical(project, Optional.empty(), NEXT_SECOND).withState(KnowledgeSnapshotState.VALIDATING),
            technical(project, Optional.empty(), MILLISECOND).withState(KnowledgeSnapshotState.VALIDATING),
            technical(project, Optional.empty(), WHOLE_SECOND),
            technical(project, Optional.empty(), MICROSECOND),
            technical(project, Optional.empty(), EARLIER));

    @Test
    void bothStoresRenderTheSameUnfinishedSnapshotsInTheSameOrder() {
        List<KnowledgeSnapshotMetadata> memory = unfinishedOf(new MemorySpecificationKnowledgeStore(), project);
        List<KnowledgeSnapshotMetadata> sqlite;
        try (SqliteSpecificationKnowledgeStore store =
                     new SqliteSpecificationKnowledgeStore(tempDir.resolve("parity.db"))) {
            sqlite = unfinishedOf(store, project);
        }

        assertEquals(memory, sqlite, "both stores must render the same snapshots in the same order");
        assertEquals(
                unfinished.stream()
                        .sorted(Comparator.comparing(KnowledgeSnapshotMetadata::createdAt)
                                .thenComparing(KnowledgeSnapshotMetadata::id))
                        .toList(),
                memory,
                "the order is the instant, then the identity, not the text of the instant");
        assertEquals(
                List.of(EARLIER, WHOLE_SECOND, MICROSECOND, MILLISECOND, HALF_SECOND, NEXT_SECOND),
                memory.stream().map(KnowledgeSnapshotMetadata::createdAt).toList());
        assertTrue(memory.stream().allMatch(snapshot ->
                snapshot.state() == KnowledgeSnapshotState.BUILDING
                        || snapshot.state() == KnowledgeSnapshotState.VALIDATING));
    }

    @Test
    void aProjectWithoutAnUnfinishedSnapshotGetsAnEmptyListFromBothStores() {
        assertEquals(List.of(), unfinishedOf(new MemorySpecificationKnowledgeStore(), projectWithoutHistory));
        try (SqliteSpecificationKnowledgeStore store =
                     new SqliteSpecificationKnowledgeStore(tempDir.resolve("empty.db"))) {
            assertEquals(List.of(), unfinishedOf(store, projectWithoutHistory));
        }
    }

    @Test
    void everyShippedStoreDeclaresTheReadItself() throws NoSuchMethodException {
        for (Class<? extends SpecificationKnowledgeStore> store : List.of(
                MemorySpecificationKnowledgeStore.class, SqliteSpecificationKnowledgeStore.class)) {
            assertNotNull(
                    store.getDeclaredMethod("listUnfinishedSnapshots", ProjectSpecificationId.class),
                    store.getName() + " must declare listUnfinishedSnapshots: the default of the port reads the "
                            + "whole history of the project");
        }
    }

    private List<KnowledgeSnapshotMetadata> unfinishedOf(
            SpecificationKnowledgeStore store, ProjectSpecificationId projectId) {
        populate(store);
        return store.listUnfinishedSnapshots(projectId);
    }

    private void populate(SpecificationKnowledgeStore store) {
        for (ProjectSpecificationId id : List.of(project, otherProject, projectWithoutHistory)) {
            store.putProject(new ProjectStoreEntry(id, SourceLocator.file("/m19/unfinished/" + id), new ProviderId("openspec")));
        }
        SnapshotLifecycleService lifecycle = new SnapshotLifecycleService(store);

        publish(store, lifecycle, retired);
        publish(store, lifecycle, active);
        store.putSnapshot(failed);
        store.transitionSnapshotState(failed.id(), KnowledgeSnapshotState.BUILDING, KnowledgeSnapshotState.FAILED);
        store.putSnapshot(ready);
        store.transitionSnapshotState(ready.id(), KnowledgeSnapshotState.BUILDING, KnowledgeSnapshotState.VALIDATING);
        store.transitionSnapshotState(ready.id(), KnowledgeSnapshotState.VALIDATING, KnowledgeSnapshotState.READY);
        for (KnowledgeSnapshotMetadata snapshot : unfinished) {
            store.putSnapshot(snapshot.withState(KnowledgeSnapshotState.BUILDING));
            if (snapshot.state() == KnowledgeSnapshotState.VALIDATING) {
                store.transitionSnapshotState(
                        snapshot.id(), KnowledgeSnapshotState.BUILDING, KnowledgeSnapshotState.VALIDATING);
            }
        }
        store.putSnapshot(elsewhere);
    }

    private static void publish(
            SpecificationKnowledgeStore store, SnapshotLifecycleService lifecycle, KnowledgeSnapshotMetadata snapshot) {
        lifecycle.registerBuilding(snapshot);
        store.transitionSnapshotState(snapshot.id(), KnowledgeSnapshotState.BUILDING, KnowledgeSnapshotState.VALIDATING);
        store.transitionSnapshotState(snapshot.id(), KnowledgeSnapshotState.VALIDATING, KnowledgeSnapshotState.READY);
        lifecycle.activate(snapshot.id());
    }

    private static KnowledgeSnapshotMetadata technical(
            ProjectSpecificationId projectId, Optional<KnowledgeSnapshotId> predecessor, Instant createdAt) {
        return new KnowledgeSnapshotMetadata(
                KnowledgeSnapshotId.generate(),
                projectId,
                predecessor,
                KnowledgeSnapshotState.BUILDING,
                Optional.of("rev"),
                createdAt);
    }
}
