package com.morpheus.application.sync;

import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What one synchronization executed: {@code snapshotId} and the counts are those of the snapshot it published, or of
 * the ACTIVE snapshot when it published nothing. A publication is always a full rebuild, with its reason. The
 * diagnostics are those the read produced, as produced: a surface relays them through its own projection.
 * {@code archivedChangesLeftOut} is read from the snapshot, so that a synchronization that publishes nothing still says
 * that the history of the ACTIVE snapshot is truncated.
 * {@code unattachedRevision} is the requested revision when nothing was published and the ACTIVE snapshot carries another
 * one, or none: a revision is attached to a snapshot when that snapshot is published, never afterwards.
 */
public record ProjectSynchronizationReceipt(
        ProjectSpecificationId projectId,
        KnowledgeSnapshotId snapshotId,
        SyncPlan.SyncMode mode,
        Optional<SyncPlan.FullRebuildReason> fullRebuildReason,
        Optional<String> unattachedRevision,
        int sourceCount,
        int requirementCount,
        int traceabilityLinkCount,
        int archivedChangesLeftOut,
        List<Diagnostic> diagnostics,
        boolean published) {

    public ProjectSynchronizationReceipt {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(fullRebuildReason, "fullRebuildReason");
        Objects.requireNonNull(unattachedRevision, "unattachedRevision");
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        if (archivedChangesLeftOut < 0) {
            throw new IllegalArgumentException("archivedChangesLeftOut must be >= 0");
        }
        if (published != (mode == SyncPlan.SyncMode.FULL_REBUILD) || published != fullRebuildReason.isPresent()) {
            throw new IllegalArgumentException("a receipt is published exactly when it is a full rebuild with its reason");
        }
        if (published && unattachedRevision.isPresent()) {
            throw new IllegalArgumentException("a published receipt attached the requested revision to its snapshot");
        }
        if (!published && !diagnostics.isEmpty()) {
            throw new IllegalArgumentException("a receipt that publishes nothing has read nothing to diagnose");
        }
    }
}
