package com.morpheus.application.sync;

import com.morpheus.domain.project.ProjectSpecificationId;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Persisted synchronization status independent from published knowledge snapshots. {@code revision} is 0 before
 * the first write and increases by one with every write; a writer states the revision it read.
 */
public record ProjectSyncState(
        ProjectSpecificationId projectId,
        Optional<Instant> lastAttemptAt,
        Optional<Instant> lastSuccessfulSyncAt,
        Optional<Instant> lastObservedChangeAt,
        Optional<String> sourceRevision,
        Optional<SyncPlan.SyncMode> lastSuccessfulMode,
        Optional<SyncPlan.FullRebuildReason> pendingFullRebuildReason,
        int currentSourceCount,
        long revision) {

    public ProjectSyncState {
        Objects.requireNonNull(projectId, "projectId");
        lastAttemptAt = Objects.requireNonNull(lastAttemptAt, "lastAttemptAt");
        lastSuccessfulSyncAt = Objects.requireNonNull(lastSuccessfulSyncAt, "lastSuccessfulSyncAt");
        lastObservedChangeAt = Objects.requireNonNull(lastObservedChangeAt, "lastObservedChangeAt");
        sourceRevision = Objects.requireNonNull(sourceRevision, "sourceRevision").map(String::trim);
        lastSuccessfulMode = Objects.requireNonNull(lastSuccessfulMode, "lastSuccessfulMode");
        pendingFullRebuildReason = Objects.requireNonNull(pendingFullRebuildReason, "pendingFullRebuildReason");
        if (currentSourceCount < 0) {
            throw new IllegalArgumentException("currentSourceCount must be >= 0");
        }
        if (revision < 0) {
            throw new IllegalArgumentException("revision must be >= 0");
        }
        if (lastSuccessfulSyncAt.isPresent() != lastSuccessfulMode.isPresent()) {
            throw new IllegalArgumentException("successful sync timestamp and mode must be present together");
        }
        if (lastObservedChangeAt.isPresent() && lastSuccessfulSyncAt.isEmpty()) {
            throw new IllegalArgumentException("observed change requires a successful sync");
        }
    }

    public static void requireCompletionBounds(
            Instant attemptedAt,
            Instant completedAt,
            Optional<Instant> lastObservedChangeAt) {
        if (completedAt.isBefore(attemptedAt)) {
            throw new IllegalArgumentException("completedAt must not be before attemptedAt");
        }
        lastObservedChangeAt.ifPresent(value -> {
            if (value.isAfter(completedAt)) {
                throw new IllegalArgumentException("lastObservedChangeAt must not be after completedAt");
            }
        });
    }

    public static ProjectSyncState empty(ProjectSpecificationId projectId) {
        return new ProjectSyncState(
                projectId,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                0L);
    }
}
