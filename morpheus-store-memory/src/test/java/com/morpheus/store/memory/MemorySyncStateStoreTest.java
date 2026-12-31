package com.morpheus.store.memory;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.application.sync.ProjectSyncState;
import com.morpheus.application.sync.SourceArchivePage;
import com.morpheus.application.sync.SourceArchiveRecord;
import com.morpheus.application.sync.SourceFingerprint;
import com.morpheus.application.sync.SourceInventory;
import com.morpheus.application.sync.SourcePath;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.source.SourceLocator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reference synchronization-state adapter, held to the same refusals as the durable one.
 *
 * <p>Most of MORPHEUS is tested against this adapter, so anything it accepts that SQLite refuses becomes a
 * behaviour the rest of the suite agrees on and production does not have. The guards that decide a later sync's
 * mode -- project existence, timestamp coherence, archive ownership -- are therefore asserted here directly.</p>
 */
class MemorySyncStateStoreTest {
    private static final Instant ATTEMPTED = Instant.parse("2026-09-03T10:00:00Z");
    private static final Instant COMPLETED = Instant.parse("2026-09-03T10:00:05Z");

    private MemorySpecificationKnowledgeStore projects;
    private MemorySyncStateStore store;
    private ProjectSpecificationId projectId;

    @BeforeEach
    void setUp() {
        projects = new MemorySpecificationKnowledgeStore();
        store = new MemorySyncStateStore(projects);
        projectId = ProjectSpecificationId.generate();
        projects.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));
    }

    @Test
    void anUnknownProjectHasNoStateRatherThanAnEmptyOne() {
        ProjectSpecificationId unknown = ProjectSpecificationId.generate();

        assertEquals(Optional.empty(), store.findSyncState(unknown));
        assertEquals(Optional.empty(), store.findCurrentInventory(unknown));
        assertEquals(List.of(), store.listArchives(unknown, PageRequest.first(1)).items());
        assertEquals(0, store.listArchives(unknown, PageRequest.first(1)).totalMatches());
    }

    @Test
    void anUnknownProjectCannotAcquireSynchronizationState() {
        ProjectSpecificationId unknown = ProjectSpecificationId.generate();

        assertTrue(assertThrows(KnowledgeStoreException.class,
                () -> attempt(store, unknown, ATTEMPTED, Optional.empty()))
                .getMessage().contains("project not found for synchronization state"));
    }

    @Test
    void anAttemptIsRecordedWithoutClaimingASuccessfulSync() {
        attempt(store, projectId, ATTEMPTED, Optional.of(SyncPlan.FullRebuildReason.BASELINE_INCONSISTENT));

        ProjectSyncState state = store.findSyncState(projectId).orElseThrow();
        assertEquals(Optional.of(ATTEMPTED), state.lastAttemptAt());
        assertEquals(Optional.empty(), state.lastSuccessfulSyncAt());
        assertEquals(Optional.empty(), state.lastSuccessfulMode());
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.BASELINE_INCONSISTENT),
                state.pendingFullRebuildReason());
        assertEquals(Optional.empty(), store.findCurrentInventory(projectId));
    }

    @Test
    void aSuccessfulSyncClearsThePendingRebuildReasonAndPublishesTheInventory() {
        attempt(store, projectId, ATTEMPTED, Optional.of(SyncPlan.FullRebuildReason.NO_BASELINE));

        commit(store,
                inventory("revision-1", entry("spec/a.md", "alpha")),
                SyncPlan.SyncMode.FULL_REBUILD, ATTEMPTED, COMPLETED, Optional.of(COMPLETED), List.of());

        ProjectSyncState state = store.findSyncState(projectId).orElseThrow();
        assertEquals(Optional.empty(), state.pendingFullRebuildReason());
        assertEquals(Optional.of(SyncPlan.SyncMode.FULL_REBUILD), state.lastSuccessfulMode());
        assertEquals(Optional.of(COMPLETED), state.lastSuccessfulSyncAt());
        assertEquals(Optional.of(COMPLETED), state.lastObservedChangeAt());
        assertEquals(1, state.currentSourceCount());
        assertEquals(Optional.of("revision-1"), store.findCurrentInventory(projectId).orElseThrow().sourceRevision());
    }

    @Test
    void aCommittedInventoryReplacesThePreviousOneWhole() {
        commit(store,
                inventory("revision-1", entry("spec/a.md", "alpha"), entry("spec/b.md", "beta")),
                SyncPlan.SyncMode.FULL_REBUILD, ATTEMPTED, COMPLETED, Optional.empty(), List.of());

        commit(store,
                inventory("revision-2", entry("spec/b.md", "beta-2")),
                SyncPlan.SyncMode.INCREMENTAL, COMPLETED, COMPLETED.plusSeconds(5), Optional.empty(), List.of());

        SourceInventory current = store.findCurrentInventory(projectId).orElseThrow();
        assertEquals(1, current.entries().size());
        assertEquals(new SourcePath("spec/b.md"), current.entries().get(0).path());
    }

    @Test
    void archivesAccumulateInOrderAndAreNeverDuplicated() {
        SourceArchiveRecord deleted = new SourceArchiveRecord(
                projectId, entry("spec/gone.md", "gone"), COMPLETED,
                SourceArchiveRecord.ArchiveReason.DELETED, Optional.empty(), Optional.of("revision-1"));
        SourceArchiveRecord moved = new SourceArchiveRecord(
                projectId, entry("spec/old.md", "moved"), COMPLETED.plusSeconds(5),
                SourceArchiveRecord.ArchiveReason.MOVED, Optional.of(new SourcePath("spec/new.md")),
                Optional.of("revision-2"));

        commit(store,
                inventory("revision-1", entry("spec/a.md", "alpha")),
                SyncPlan.SyncMode.FULL_REBUILD, ATTEMPTED, COMPLETED, Optional.empty(), List.of(moved, deleted));
        commit(store,
                inventory("revision-2", entry("spec/a.md", "alpha")),
                SyncPlan.SyncMode.INCREMENTAL, COMPLETED, COMPLETED.plusSeconds(5),
                Optional.empty(), List.of(deleted));

        assertEquals(List.of(deleted, moved), store.listArchives(projectId, PageRequest.first(PageRequest.MAX_LIMIT)).items(),
                "archives are ordered evidence, and re-observing one must not duplicate it");
    }

    @Test
    void archivesAreReadOnePageAtATimeWithTheirTotal() {
        List<SourceArchiveRecord> written = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            written.add(new SourceArchiveRecord(
                    projectId, entry("spec/gone-" + index + ".md", "gone-" + index), COMPLETED.plusMillis(index),
                    SourceArchiveRecord.ArchiveReason.DELETED, Optional.empty(), Optional.of("revision-1")));
        }
        commit(store,
                inventory("revision-1", entry("spec/a.md", "alpha")),
                SyncPlan.SyncMode.FULL_REBUILD, ATTEMPTED, COMPLETED, Optional.empty(), written.reversed());

        SourceArchivePage first = store.listArchives(projectId, new PageRequest(0, 2));
        SourceArchivePage last = store.listArchives(projectId, new PageRequest(4, 2));
        SourceArchivePage beyond = store.listArchives(projectId, new PageRequest(9, 2));

        assertEquals(written.subList(0, 2), first.items());
        assertEquals(5, first.totalMatches());
        assertTrue(first.hasMore());
        assertEquals(written.subList(4, 5), last.items(), "the last page holds what is left");
        assertFalse(last.hasMore());
        assertEquals(List.of(), beyond.items(), "a page past the end is empty, not an error");
        assertEquals(5, beyond.totalMatches());
    }

    @Test
    void aCommitWithIncoherentTimestampsOrAForeignArchiveIsRefused() {
        SourceInventory inventory = inventory("revision-1", entry("spec/a.md", "alpha"));
        SourceArchiveRecord foreign = new SourceArchiveRecord(
                ProjectSpecificationId.generate(), entry("spec/gone.md", "gone"), COMPLETED,
                SourceArchiveRecord.ArchiveReason.DELETED, Optional.empty(), Optional.empty());

        assertTrue(assertThrows(IllegalArgumentException.class, () -> commit(store,
                inventory, SyncPlan.SyncMode.INCREMENTAL, COMPLETED, ATTEMPTED, Optional.empty(), List.of()))
                .getMessage().contains("completedAt must not be before attemptedAt"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> commit(store,
                inventory, SyncPlan.SyncMode.INCREMENTAL, ATTEMPTED, COMPLETED,
                Optional.of(COMPLETED.plusSeconds(1)), List.of()))
                .getMessage().contains("lastObservedChangeAt must not be after completedAt"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> commit(store,
                inventory, SyncPlan.SyncMode.INCREMENTAL, ATTEMPTED, COMPLETED, Optional.empty(), List.of(foreign)))
                .getMessage().contains("archive belongs to another project"));

        assertEquals(Optional.empty(), store.findCurrentInventory(projectId),
                "a refused commit must leave no inventory behind");
    }

    private SourceInventory inventory(String revision, SourceInventory.Entry... entries) {
        return new SourceInventory(projectId, Optional.of(revision), ATTEMPTED, List.of(entries));
    }

    private static SourceInventory.Entry entry(String path, String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return new SourceInventory.Entry(
                new SourcePath(path), new SourceFingerprint(TextDigest.sha256(content)), bytes.length);
    }

    private static long attempt(
            com.morpheus.application.sync.SyncStateStore target,
            ProjectSpecificationId project,
            Instant attemptedAt,
            Optional<SyncPlan.FullRebuildReason> reason) {
        return target.recordAttempt(project, currentRevision(target, project), attemptedAt, reason);
    }

    private static long commit(
            com.morpheus.application.sync.SyncStateStore target,
            SourceInventory inventory,
            SyncPlan.SyncMode mode,
            Instant attemptedAt,
            Instant completedAt,
            Optional<Instant> observedChange,
            List<SourceArchiveRecord> archives) {
        return target.commitSuccessfulSync(
                inventory, currentRevision(target, inventory.projectId()), mode, attemptedAt, completedAt,
                observedChange, archives);
    }

    private static long currentRevision(
            com.morpheus.application.sync.SyncStateStore target, ProjectSpecificationId project) {
        return target.findSyncState(project).map(ProjectSyncState::revision).orElse(0L);
    }
}
