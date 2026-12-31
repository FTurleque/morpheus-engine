package com.morpheus.application.sync;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.operability.OperationalEventSink;
import com.morpheus.application.operability.OperationalMetrics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.PageRequest;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncReliabilityFallbackTest {
    private static final Instant T0 = Instant.parse("2026-07-23T22:30:00Z");

    @Test
    void sourceRevisionIsOpaqueAndMayChangeLexicallyBackwardWithoutForcingRebuild() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SourceInventory baseline = inventory(projectId, "revision-9", T0, "same");
        StubStore store = StubStore.consistent(baseline);

        SyncPlan plan = new IncrementalSyncService(store, OperationalRecorder.noop()).prepare(
                SourceInventoryScanResult.complete(inventory(projectId, "revision-1", T0.plusSeconds(1), "same")),
                SyncPlan.Trigger.manual(),
                T0.plusSeconds(2));

        assertEquals(SyncPlan.SyncMode.INCREMENTAL, plan.mode());
        assertEquals(Optional.empty(), plan.fullRebuildReason());
    }

    @Test
    void inconsistentPersistedBaselineForcesFullRebuild() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SourceInventory baseline = inventory(projectId, "r1", T0, "same");
        StubStore store = new StubStore(
                Optional.of(new ProjectSyncState(
                        projectId,
                        Optional.of(T0),
                        Optional.of(T0),
                        Optional.empty(),
                        Optional.of("r1"),
                        Optional.of(SyncPlan.SyncMode.FULL_REBUILD),
                        Optional.empty(),
                        99,
                        1L)),
                Optional.of(baseline));

        SyncPlan plan = new IncrementalSyncService(store, OperationalRecorder.noop()).prepare(
                SourceInventoryScanResult.complete(inventory(projectId, "r2", T0.plusSeconds(1), "same")),
                SyncPlan.Trigger.manual(),
                T0.plusSeconds(2));

        assertEquals(SyncPlan.SyncMode.FULL_REBUILD, plan.mode());
        assertEquals(SyncPlan.FullRebuildReason.BASELINE_INCONSISTENT, plan.fullRebuildReason().orElseThrow());
    }

    @Test
    void committedStateThatThrowsAfterCommitIsReconciledAsSuccess() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SourceInventory current = inventory(projectId, "r1", T0, "content");
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(current),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));
        store.throwAfterCommit = true;

        service.complete(plan, T0.plusSeconds(2));

        assertEquals(1, store.commitAttempts);
        assertEquals(Optional.empty(), store.state.orElseThrow().pendingFullRebuildReason());
        assertEquals(Optional.of(current), store.inventory);
    }

    @Test
    void transientPostPublicationStateFailureIsRetriedOnce() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SourceInventory current = inventory(projectId, "r1", T0, "content");
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(current),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));
        store.failBeforeCommit = 1;

        service.complete(plan, T0.plusSeconds(2));

        assertEquals(2, store.commitAttempts);
        assertEquals(Optional.empty(), store.state.orElseThrow().pendingFullRebuildReason());
        assertEquals(Optional.of(current), store.inventory);
    }

    @Test
    void repeatedPostPublicationStateFailureSignalsBaselineInconsistentInsteadOfExecutionFailed() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SourceInventory current = inventory(projectId, "r1", T0, "content");
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(current),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));
        store.failBeforeCommit = 2;

        SyncBaselineInconsistentException thrown = assertThrows(
                SyncBaselineInconsistentException.class,
                () -> service.complete(plan, T0.plusSeconds(2)));

        assertTrue(thrown.getMessage().contains("inspect current published and sync state before retrying"));
        assertEquals(2, store.commitAttempts);
        assertEquals(
                Optional.of(SyncPlan.FullRebuildReason.BASELINE_INCONSISTENT),
                store.state.orElseThrow().pendingFullRebuildReason());

        service.fail(plan, T0.plusSeconds(3));
        assertEquals(
                Optional.of(SyncPlan.FullRebuildReason.BASELINE_INCONSISTENT),
                store.state.orElseThrow().pendingFullRebuildReason());
    }

    @Test
    void noChangeIncrementalCompletionStillPropagatesPersistentStateFailure() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SourceInventory baseline = inventory(projectId, "r1", T0, "same");
        StubStore store = StubStore.consistent(baseline);
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SourceInventory current = inventory(projectId, "r1", T0.plusSeconds(1), "same");
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(current),
                SyncPlan.Trigger.manual(),
                T0.plusSeconds(2));
        store.failBeforeCommit = 2;

        IllegalStateException failure = assertThrows(
                IllegalStateException.class, () -> service.complete(plan, T0.plusSeconds(3)));
        assertEquals("synthetic pre-commit failure", failure.getMessage());
        assertEquals(2, store.commitAttempts);
    }

    @Test
    void aWriterOvertakenOnItsFirstCommitIsRefusedWithoutRetryNorInconsistentMarker() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(inventory(projectId, "r1", T0, "content")),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));
        store.conflictOnCommitAttempt = 1;

        SyncStateConflictException overtaken = assertThrows(
                SyncStateConflictException.class, () -> service.complete(plan, T0.plusSeconds(2)));

        assertEquals(store.expectedRevisionAtConflict, overtaken.expectedRevision());
        assertEquals(store.expectedRevisionAtConflict + 7, overtaken.currentRevision());
        assertEquals("stale synchronization state revision for " + projectId + ": expected "
                + overtaken.expectedRevision() + " but current is " + overtaken.currentRevision(),
                overtaken.getMessage());
        assertEquals(1, store.commitAttempts, "a stale writer does not retry over a newer state");
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.FORCED),
                store.state.flatMap(ProjectSyncState::pendingFullRebuildReason),
                "the recorded attempt keeps its reason: a stale writer does not mark the baseline inconsistent");
    }

    @Test
    void aWriterOvertakenOnItsRetryIsRefusedWithoutInconsistentMarker() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(inventory(projectId, "r1", T0, "content")),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));
        store.failBeforeCommit = 1;
        store.conflictOnCommitAttempt = 2;

        SyncStateConflictException overtaken = assertThrows(
                SyncStateConflictException.class, () -> service.complete(plan, T0.plusSeconds(2)));

        assertEquals(store.expectedRevisionAtConflict, overtaken.expectedRevision());
        assertEquals(2, store.commitAttempts);
        assertEquals(Optional.of(SyncPlan.FullRebuildReason.FORCED),
                store.state.flatMap(ProjectSyncState::pendingFullRebuildReason));
    }

    @Test
    void failPreservesScanIncompleteReason() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        IncrementalSyncService service = new IncrementalSyncService(store, OperationalRecorder.noop());
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.incomplete(
                        projectId,
                        List.of(new SourceInventoryScanResult.Failure(
                                Optional.of("openspec"),
                                SourceInventoryScanResult.Failure.Code.SOURCE_UNREADABLE,
                                "cannot scan"))),
                SyncPlan.Trigger.manual(),
                T0.plusSeconds(1));

        service.fail(plan, T0.plusSeconds(2));

        assertEquals(
                Optional.of(SyncPlan.FullRebuildReason.SCAN_INCOMPLETE),
                store.state.orElseThrow().pendingFullRebuildReason());
    }

    /**
     * While it recovers from a failure, the service reads the state to learn whether the commit, or the marker of an
     * inconsistent baseline, is already visible. A read that fails is taken as "not visible", which is the safe
     * reading - and used to be indistinguishable from a state that is simply absent.
     */
    @Test
    void aRecoveryReadThatFailsIsTakenAsNotVisibleAndCounted() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        OperationalMetrics metrics = new OperationalMetrics();
        IncrementalSyncService service = new IncrementalSyncService(store, new SourceInventoryDiffer(),
                new WatchSignalPolicy(), new OperationalRecorder(OperationalEventSink.noop(), metrics));
        SourceInventory current = inventory(projectId, "r1", T0, "content");
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(current),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));
        store.failReads = true;

        service.fail(plan, T0.plusSeconds(2));

        assertEquals(2L, metrics.snapshot().counters().get("failure.suppressed.sync-recovery-read"),
                "the commit read and the marker read both failed, and each is counted");
        assertTrue(store.state.orElseThrow().pendingFullRebuildReason().isPresent(),
                "the failure is still recorded: an unreadable state is treated as not visible");
    }

    @Test
    void aRecoveryReadThatSucceedsMovesNoCounter() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StubStore store = new StubStore(Optional.empty(), Optional.empty());
        OperationalMetrics metrics = new OperationalMetrics();
        IncrementalSyncService service = new IncrementalSyncService(store, new SourceInventoryDiffer(),
                new WatchSignalPolicy(), new OperationalRecorder(OperationalEventSink.noop(), metrics));
        SyncPlan plan = service.prepare(
                SourceInventoryScanResult.complete(inventory(projectId, "r1", T0, "content")),
                SyncPlan.Trigger.manual().forced(),
                T0.plusSeconds(1));

        service.fail(plan, T0.plusSeconds(2));

        assertEquals(null, metrics.snapshot().counters().get("failure.suppressed.sync-recovery-read"));
    }

    private static SourceInventory inventory(
            ProjectSpecificationId projectId,
            String revision,
            Instant capturedAt,
            String content) {
        byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return new SourceInventory(
                projectId,
                Optional.of(revision),
                capturedAt,
                List.of(new SourceInventory.Entry(
                        new SourcePath("a.md"),
                        new SourceFingerprint(TextDigest.sha256(content)),
                        bytes.length)));
    }

    private static final class StubStore implements SyncStateStore {
        private Optional<ProjectSyncState> state;
        private Optional<SourceInventory> inventory;
        private int failBeforeCommit;
        private boolean throwAfterCommit;
        private int commitAttempts;
        private boolean failReads;
        private int conflictOnCommitAttempt;
        private long expectedRevisionAtConflict = -1;

        private StubStore(Optional<ProjectSyncState> state, Optional<SourceInventory> inventory) {
            this.state = state;
            this.inventory = inventory;
        }

        static StubStore consistent(SourceInventory inventory) {
            return new StubStore(
                    Optional.of(new ProjectSyncState(
                            inventory.projectId(),
                            Optional.of(inventory.capturedAt()),
                            Optional.of(inventory.capturedAt()),
                            Optional.empty(),
                            inventory.sourceRevision(),
                            Optional.of(SyncPlan.SyncMode.FULL_REBUILD),
                            Optional.empty(),
                            inventory.entries().size(),
                            1L)),
                    Optional.of(inventory));
        }

        @Override
        public Optional<ProjectSyncState> findSyncState(ProjectSpecificationId projectId) {
            if (failReads) throw new IllegalStateException("synthetic state read failure");
            return state;
        }

        @Override
        public Optional<SourceInventory> findCurrentInventory(ProjectSpecificationId projectId) {
            return inventory;
        }

        @Override
        public SourceArchivePage listArchives(ProjectSpecificationId projectId, PageRequest pageRequest) {
            return SourceArchivePage.of(List.of(), pageRequest);
        }

        @Override
        public long recordAttempt(
                ProjectSpecificationId projectId,
                long expectedRevision,
                Instant attemptedAt,
                Optional<SyncPlan.FullRebuildReason> pendingFullRebuildReason) {
            ProjectSyncState previous = state.orElse(ProjectSyncState.empty(projectId));
            state = Optional.of(new ProjectSyncState(
                    projectId,
                    Optional.of(attemptedAt),
                    previous.lastSuccessfulSyncAt(),
                    previous.lastObservedChangeAt(),
                    previous.sourceRevision(),
                    previous.lastSuccessfulMode(),
                    pendingFullRebuildReason,
                    previous.currentSourceCount(),
                    previous.revision() + 1));
            return previous.revision() + 1;
        }

        @Override
        public long commitSuccessfulSync(
                SourceInventory inventory,
                long expectedRevision,
                SyncPlan.SyncMode mode,
                Instant attemptedAt,
                Instant completedAt,
                Optional<Instant> lastObservedChangeAt,
                List<SourceArchiveRecord> newArchives) {
            commitAttempts++;
            if (commitAttempts == conflictOnCommitAttempt) {
                expectedRevisionAtConflict = expectedRevision;
                throw new SyncStateConflictException(
                        inventory.projectId().toString(), expectedRevision, expectedRevision + 7);
            }
            if (failBeforeCommit > 0) {
                failBeforeCommit--;
                throw new IllegalStateException("synthetic pre-commit failure");
            }
            this.inventory = Optional.of(inventory);
            state = Optional.of(new ProjectSyncState(
                    inventory.projectId(),
                    Optional.of(attemptedAt),
                    Optional.of(completedAt),
                    lastObservedChangeAt,
                    inventory.sourceRevision(),
                    Optional.of(mode),
                    Optional.empty(),
                    inventory.entries().size(),
                    expectedRevision + 1));
            if (throwAfterCommit) {
                throw new IllegalStateException("synthetic committed cleanup failure");
            }
            return expectedRevision + 1;
        }
    }
}
