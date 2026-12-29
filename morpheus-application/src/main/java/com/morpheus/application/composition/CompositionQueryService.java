package com.morpheus.application.composition;

import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Objects;
import java.util.Optional;

/** Reads the persisted composition metadata attached to the ACTIVE snapshot. */
public final class CompositionQueryService {
    private final SpecificationKnowledgeStore snapshots;
    private final SnapshotBusinessContentStore content;
    private final CompositionStateStore compositions;

    public CompositionQueryService(
            SpecificationKnowledgeStore snapshots,
            SnapshotBusinessContentStore content,
            CompositionStateStore compositions) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.content = Objects.requireNonNull(content, "content");
        this.compositions = Objects.requireNonNull(compositions, "compositions");
    }

    public Optional<CompositionStateView> findActive(ProjectSpecificationId projectId) {
        Objects.requireNonNull(projectId, "projectId");
        return snapshots.activeSnapshot(projectId)
                .flatMap(snapshot -> findFor(snapshot.id()));
    }

    /** The composition state of a snapshot the caller already holds. */
    public Optional<CompositionStateView> findFor(KnowledgeSnapshotId snapshotId) {
        Objects.requireNonNull(snapshotId, "snapshotId");
        return compositions.find(snapshotId)
                .map(state -> CompositionStateView.from(state, content.findArchivedChangesLeftOut(snapshotId)));
    }
}
