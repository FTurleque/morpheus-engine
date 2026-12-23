package com.morpheus.application.quality;

import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.task.ImplementationTask;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a snapshot's content attaches to each change, indexed in one pass so that assessing every change does not walk
 * every constraint, decision, task and criterion of the snapshot once per change.
 */
record ChangeOwnedContent(
        Map<ChangeId, List<Constraint>> constraints,
        Map<ChangeId, Long> designDecisions,
        Map<ChangeId, Long> tasks,
        Set<ChangeId> changesWithCriterion,
        Set<DomainIdentity> requirementsWithCriterion) {

    static ChangeOwnedContent of(SnapshotBusinessContent content) {
        return new ChangeOwnedContent(
                content.constraints().stream().collect(Collectors.groupingBy(Constraint::changeId)),
                content.designDecisions().stream()
                        .collect(Collectors.groupingBy(DesignDecision::changeId, Collectors.counting())),
                content.tasks().stream()
                        .collect(Collectors.groupingBy(ImplementationTask::changeId, Collectors.counting())),
                content.acceptanceCriteria().stream()
                        .flatMap(criterion -> criterion.changeId().stream())
                        .collect(Collectors.toUnmodifiableSet()),
                content.acceptanceCriteria().stream()
                        .flatMap(criterion -> criterion.requirementId().stream())
                        .map(requirementId -> requirementId.value())
                        .collect(Collectors.toUnmodifiableSet()));
    }

    /** The constraints of one change, in the order of the content. */
    List<Constraint> constraintsOf(ChangeId changeId) {
        return constraints.getOrDefault(changeId, List.of());
    }

    int designDecisionCountOf(ChangeId changeId) {
        return designDecisions.getOrDefault(changeId, 0L).intValue();
    }

    int taskCountOf(ChangeId changeId) {
        return tasks.getOrDefault(changeId, 0L).intValue();
    }

    /** Whether a criterion is attached to the change or to one of the requirements it affects. */
    boolean hasAcceptanceCriterion(ChangeId changeId, Set<DomainIdentity> affectedRequirements) {
        return changesWithCriterion.contains(changeId)
                || affectedRequirements.stream().anyMatch(requirementsWithCriterion::contains);
    }
}
