package com.morpheus.application.store;

import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.Objects;

/**
 * Whether the project a caller names exists, and whether it published anything: the one place that asks, and the one
 * that words the two refusals. A surface calls it before any other read, so that nothing is answered or persisted for a
 * project that does not exist.
 */
public final class RegisteredProjects {
    private final SpecificationKnowledgeStore snapshots;

    public RegisteredProjects(SpecificationKnowledgeStore snapshots) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
    }

    /** @throws ProjectEntityNotFoundException when no project carries the identifier */
    public ProjectStoreEntry requireProject(ProjectSpecificationId projectId) {
        Objects.requireNonNull(projectId, "projectId");
        return snapshots.findProject(projectId)
                .orElseThrow(() -> ProjectEntityNotFoundException.project(projectId));
    }

    /**
     * @throws ProjectEntityNotFoundException when no project carries the identifier
     * @throws KnowledgeStoreException        when the project exists and has no ACTIVE snapshot
     */
    public KnowledgeSnapshotMetadata requireActiveSnapshot(ProjectSpecificationId projectId) {
        requireProject(projectId);
        return snapshots.activeSnapshot(projectId)
                .orElseThrow(() -> new KnowledgeStoreException("project has no ACTIVE snapshot: " + projectId));
    }
}
