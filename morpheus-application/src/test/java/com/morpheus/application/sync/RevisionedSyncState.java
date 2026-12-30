package com.morpheus.application.sync;

import com.morpheus.application.query.PageRequest;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The revision rule of the port, and one attempt that can be refused. */
final class RevisionedSyncState implements SyncStateStore {
    private final ProjectSpecificationId projectId;
    final RuntimeException refusal = new IllegalStateException("the sync state cannot be written");
    ProjectSyncState current;
    Optional<SourceInventory> inventory = Optional.empty();
    int attempts;
    int refusedAttempt;
    int commits;
    int commitRefusedBeforeWriting;
    int commitRefusedOnceWritten;
    boolean refusesEveryCommit;

    RevisionedSyncState(ProjectSpecificationId projectId) {
        this.projectId = projectId;
        this.current = ProjectSyncState.empty(projectId);
    }

    /** What a version that recorded any requested revision left: the same sources under {@code revision}. */
    void nameRevision(Optional<String> revision) {
        SourceInventory recorded = inventory.orElseThrow();
        inventory = Optional.of(new SourceInventory(
                projectId, revision, recorded.capturedAt(), recorded.entries()));
        current = new ProjectSyncState(projectId, current.lastAttemptAt(), current.lastSuccessfulSyncAt(),
                current.lastObservedChangeAt(), revision, current.lastSuccessfulMode(),
                current.pendingFullRebuildReason(), current.currentSourceCount(), current.revision());
    }

    @Override
    public Optional<ProjectSyncState> findSyncState(ProjectSpecificationId id) {
        return Optional.of(current);
    }

    @Override
    public Optional<SourceInventory> findCurrentInventory(ProjectSpecificationId id) {
        return inventory;
    }

    @Override
    public SourceArchivePage listArchives(ProjectSpecificationId id, PageRequest pageRequest) {
        return SourceArchivePage.of(List.of(), pageRequest);
    }

    @Override
    public long recordAttempt(ProjectSpecificationId id, long expectedRevision, Instant attemptedAt,
            Optional<SyncPlan.FullRebuildReason> pending) {
        if (++attempts == refusedAttempt) {
            throw refusal;
        }
        requireRevision(expectedRevision);
        current = new ProjectSyncState(id, Optional.of(attemptedAt), current.lastSuccessfulSyncAt(),
                current.lastObservedChangeAt(), current.sourceRevision(), current.lastSuccessfulMode(), pending,
                current.currentSourceCount(), expectedRevision + 1);
        return current.revision();
    }

    @Override
    public long commitSuccessfulSync(SourceInventory committed, long expectedRevision, SyncPlan.SyncMode mode,
            Instant attemptedAt, Instant completedAt, Optional<Instant> lastObservedChangeAt,
            List<SourceArchiveRecord> newArchives) {
        if (++commits == commitRefusedBeforeWriting || refusesEveryCommit) {
            throw refusal;
        }
        requireRevision(expectedRevision);
        inventory = Optional.of(committed);
        current = new ProjectSyncState(committed.projectId(), Optional.of(attemptedAt), Optional.of(completedAt),
                lastObservedChangeAt, committed.sourceRevision(), Optional.of(mode), Optional.empty(),
                committed.entries().size(), expectedRevision + 1);
        if (commits == commitRefusedOnceWritten) {
            throw refusal;
        }
        return current.revision();
    }

    private void requireRevision(long expectedRevision) {
        if (current.revision() != expectedRevision) {
            throw new SyncStateConflictException(projectId.toString(), expectedRevision, current.revision());
        }
    }
}
