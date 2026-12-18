package com.morpheus.application.store;

import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;

import java.util.List;
import java.util.Optional;

/** Technology-neutral storage port for projects and knowledge snapshot lifecycle metadata. */
public interface SpecificationKnowledgeStore {
    /**
     * Stores a project. A project already stored under the same identity and root is left as it is, with the provider
     * it was registered with; another root for the same identity, or another identity for the same root, is refused.
     */
    void putProject(ProjectStoreEntry project);

    Optional<ProjectStoreEntry> findProject(ProjectSpecificationId projectId);

    Optional<ProjectStoreEntry> findProjectByRoot(SourceLocator rootLocator);

    List<ProjectStoreEntry> listProjects();

    void putSnapshot(KnowledgeSnapshotMetadata snapshot);

    Optional<KnowledgeSnapshotMetadata> findSnapshot(KnowledgeSnapshotId snapshotId);

    /**
     * Lists all technical and published snapshots for one project, in a deterministic order. The default throws:
     * a store that serves the whole history overrides it.
     */
    default List<KnowledgeSnapshotMetadata> listSnapshots(ProjectSpecificationId projectId) {
        throw new UnsupportedOperationException("snapshot listing is not supported by this store adapter");
    }

    /**
     * Lists the snapshots of one project that are still {@code BUILDING} or {@code VALIDATING}, ordered by creation
     * instant then identity: the candidates the recovery of interrupted publications reads, without the published,
     * retired or failed history. The default filters {@link #listSnapshots}; a store that ships with the product
     * overrides it so that the read does not grow with the history.
     */
    default List<KnowledgeSnapshotMetadata> listUnfinishedSnapshots(ProjectSpecificationId projectId) {
        return listSnapshots(projectId).stream()
                .filter(snapshot -> snapshot.state() == KnowledgeSnapshotState.BUILDING
                        || snapshot.state() == KnowledgeSnapshotState.VALIDATING)
                .toList();
    }

    Optional<KnowledgeSnapshotMetadata> activeSnapshot(ProjectSpecificationId projectId);

    KnowledgeSnapshotMetadata transitionSnapshotState(
            KnowledgeSnapshotId snapshotId,
            KnowledgeSnapshotState expectedState,
            KnowledgeSnapshotState targetState);

    KnowledgeSnapshotMetadata activateSnapshot(
            KnowledgeSnapshotId snapshotId,
            Optional<KnowledgeSnapshotId> expectedActiveSnapshotId);

    /** A snapshot is stored before its publication: only an activation makes one {@code ACTIVE} or {@code RETIRED}. */
    static void requireStorableSnapshot(KnowledgeSnapshotMetadata snapshot) {
        if (snapshot.state() == KnowledgeSnapshotState.ACTIVE
                || snapshot.state() == KnowledgeSnapshotState.RETIRED) {
            throw new KnowledgeStoreException("ACTIVE/RETIRED snapshots must be produced by activation lifecycle");
        }
    }

    /** The predecessor a snapshot names, read by the store, is a snapshot of the same project. */
    static void requirePredecessorInSameProject(KnowledgeSnapshotMetadata snapshot, KnowledgeSnapshotMetadata predecessor) {
        if (!predecessor.projectId().equals(snapshot.projectId())) {
            throw new KnowledgeStoreException("snapshot predecessor belongs to another project");
        }
    }

    /** A state transition never reaches a state that only an activation produces. */
    static void requireTransitionTarget(KnowledgeSnapshotState targetState) {
        if (targetState == KnowledgeSnapshotState.ACTIVE || targetState == KnowledgeSnapshotState.RETIRED) {
            throw new SnapshotConflictException("ACTIVE/RETIRED states are owned by snapshot activation");
        }
    }

    static void requireReadyToActivate(KnowledgeSnapshotMetadata target) {
        if (target.state() != KnowledgeSnapshotState.READY) {
            throw new SnapshotConflictException("only READY snapshots can be activated: " + target.id());
        }
    }
}
