package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.reference.ExternalReferenceId;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

/**
 * The request names a project, or an entity its ACTIVE snapshot should hold, and there is none. The message says the
 * nature of the entity and repeats the identifier the caller gave, and nothing else but the count of the archived
 * changes the snapshot lacks when an absent change may be one of them.
 *
 * <p>It is told apart from the other {@link EntityNotFoundException}: the HTTP adapter answers it 404, and keeps its
 * published answer for a policy pack, a portfolio or a saved view.</p>
 */
public class ProjectEntityNotFoundException extends EntityNotFoundException {
    protected ProjectEntityNotFoundException(String message) {
        super(message);
    }

    static ProjectEntityNotFoundException project(ProjectSpecificationId projectId) {
        return new ProjectEntityNotFoundException("project not found: " + projectId);
    }

    /** A change the given snapshot does not hold, the count of its missing archived changes being read from the store. */
    public static ProjectEntityNotFoundException change(
            ChangeId changeId, SnapshotBusinessContentStore contentStore, KnowledgeSnapshotId snapshotId) {
        return change(changeId, contentStore.findArchivedChangesLeftOut(snapshotId));
    }

    /** The same refusal for a caller that has already read the count with the content of the snapshot. */
    public static ProjectEntityNotFoundException change(ChangeId changeId, int archivedChangesLeftOut) {
        return new ProjectEntityNotFoundException(
                AbsentChange.refusal("change not found: " + changeId, archivedChangesLeftOut));
    }

    public static ProjectEntityNotFoundException requirement(RequirementId requirementId) {
        return new ProjectEntityNotFoundException("requirement not found: " + requirementId);
    }

    public static ProjectEntityNotFoundException externalReference(ExternalReferenceId referenceId) {
        return new ProjectEntityNotFoundException("external reference not found: " + referenceId);
    }
}
