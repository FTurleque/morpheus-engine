package com.morpheus.application.orchestration;

import com.morpheus.domain.change.lifecycle.ChangeLifecycleBlocker;
import com.morpheus.domain.change.lifecycle.ChangeLifecyclePolicy;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleTransitionDecision;
import com.morpheus.application.quality.ChangeCompletenessAssessment;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.ChangeLifecycleQualityAssessment;
import com.morpheus.application.quality.ChangeLifecycleQualityService;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeAbandonmentReason;
import com.morpheus.domain.change.lifecycle.ChangeLifecycle;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.ConstraintEvaluation;
import com.morpheus.domain.constraint.ConstraintEvaluationState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Read-only lifecycle evaluation enriched by explicit M16 constraint policy. */
public final class ChangeTransitionEvaluationService {
    private final SpecificationKnowledgeStore snapshotStore;
    private final SnapshotBusinessContentStore contentStore;
    private final ChangeCompletenessService completenessService;
    private final ChangeLifecycleQualityService lifecycleQuality;

    public ChangeTransitionEvaluationService(
            SpecificationKnowledgeStore snapshotStore,
            SnapshotBusinessContentStore contentStore,
            VersionedRequirementStore requirementStore,
            TraceabilityStore traceabilityStore) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.contentStore = Objects.requireNonNull(contentStore, "contentStore");
        this.completenessService = new ChangeCompletenessService(
                snapshotStore,
                contentStore,
                Objects.requireNonNull(requirementStore, "requirementStore"),
                Objects.requireNonNull(traceabilityStore, "traceabilityStore"));
        this.lifecycleQuality = new ChangeLifecycleQualityService(snapshotStore, completenessService);
    }

    public Optional<ChangeTransitionEvaluation> evaluateActive(
            ProjectSpecificationId projectId,
            ChangeLifecycle source,
            ChangeLifecycleState targetState,
            ChangeLifecyclePolicy policy,
            Optional<ChangeAbandonmentReason> targetAbandonmentReason) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(targetState, "targetState");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(targetAbandonmentReason, "targetAbandonmentReason");

        return activeSnapshot(projectId)
                .map(snapshot -> onSnapshot(snapshot).evaluate(source, targetState, policy, targetAbandonmentReason));
    }

    public Optional<KnowledgeSnapshotMetadata> activeSnapshot(ProjectSpecificationId projectId) {
        Objects.requireNonNull(projectId, "projectId");
        return snapshotStore.activeSnapshot(projectId);
    }

    /**
     * Refuses a change the ACTIVE snapshot does not hold, from a read of that change alone, so that a mutation names what
     * is missing before it weighs any of its guards. A project without an ACTIVE snapshot is left to the evaluation.
     */
    public void requireChangeOfActiveSnapshot(ProjectSpecificationId projectId, ChangeId changeId) {
        activeSnapshot(projectId)
                .filter(snapshot -> contentStore.standingOf(snapshot.id(), changeId) == NamedChangeStanding.ABSENT)
                .ifPresent(snapshot -> {
                    throw ProjectEntityNotFoundException.change(changeId, contentStore, snapshot.id());
                });
    }

    /**
     * Opens the evaluations of one published snapshot: the content, the current requirements and the completeness of
     * each change are read once, however many transitions the caller evaluates.
     */
    public SnapshotTransitionEvaluations onSnapshot(KnowledgeSnapshotMetadata snapshot) {
        return new SnapshotTransitionEvaluations(this, completenessService, contentStore, snapshot);
    }

    /**
     * Evaluates one target state from the snapshot, its business content and the completeness of the source change
     * that the caller has already read, so that evaluating every target state reads and assesses them once.
     */
    public ChangeTransitionEvaluation evaluate(
            KnowledgeSnapshotMetadata snapshot,
            SnapshotBusinessContent content,
            ChangeCompletenessAssessment completeness,
            ChangeLifecycle source,
            ChangeLifecycleState targetState,
            ChangeLifecyclePolicy policy,
            Optional<ChangeAbandonmentReason> targetAbandonmentReason) {
        Objects.requireNonNull(content, "content");
        return toEvaluation(
                lifecycleQuality.assessDerived(
                        snapshot, completeness, source, targetState, policy, targetAbandonmentReason),
                content);
    }

    private ChangeTransitionEvaluation toEvaluation(
            ChangeLifecycleQualityAssessment assessment,
            SnapshotBusinessContent content) {
        List<ConstraintEvaluation> constraintEvaluations = constraintEvaluations(assessment, content);
        List<ConstraintEvaluation> blocking = constraintEvaluations.stream()
                .filter(item -> item.state() == ConstraintEvaluationState.BLOCKING)
                .toList();
        List<ConstraintEvaluation> unknown = constraintEvaluations.stream()
                .filter(item -> item.state() == ConstraintEvaluationState.UNKNOWN)
                .toList();
        List<ConstraintEvaluationView> constraintViews = constraintEvaluations.stream()
                .map(ConstraintEvaluationView::from)
                .toList();

        if (!blocking.isEmpty()) {
            List<ChangeLifecycleBlocker> blockers =
                    ChangeLifecycleTransitionDecision.blockedByAConstraint(assessment.decision()).blockers();
            String ids = blocking.stream()
                    .map(item -> item.constraintId().toString())
                    .sorted()
                    .reduce((left, right) -> left + "," + right)
                    .orElseThrow();
            return new ChangeTransitionEvaluation(
                    assessment.source().state(),
                    assessment.targetState(),
                    ChangeTransitionEvaluationState.BLOCKED,
                    blockers,
                    assessment.requiredFacts(),
                    assessment.unavailableRequiredFacts(),
                    assessment.factSource().name(),
                    "Transition is blocked by explicit constraint policy: " + ids,
                    constraintViews);
        }

        if (assessment.decision().isEmpty()) {
            List<String> unavailable = withConstraintAvailability(
                    assessment.unavailableRequiredFacts(), !unknown.isEmpty());
            return new ChangeTransitionEvaluation(
                    assessment.source().state(),
                    assessment.targetState(),
                    ChangeTransitionEvaluationState.UNKNOWN,
                    List.of(),
                    assessment.requiredFacts(),
                    unavailable,
                    assessment.factSource().name(),
                    !unknown.isEmpty()
                            ? "Required lifecycle facts and constraint blocking semantics are unavailable"
                            : "Required lifecycle facts are unavailable in the normalized snapshot",
                    constraintViews);
        }

        var decision = assessment.decision().orElseThrow();
        if (!decision.allowed()) {
            ChangeTransitionEvaluationState state = decision.awaitsAnAbandonmentReason()
                    ? ChangeTransitionEvaluationState.REQUIRES_INPUT
                    : ChangeTransitionEvaluationState.BLOCKED;
            String reason = state == ChangeTransitionEvaluationState.REQUIRES_INPUT
                    ? "Transition requires an explicit abandonment reason"
                    : "Transition is blocked by MORPHEUS lifecycle rules";
            return new ChangeTransitionEvaluation(
                    assessment.source().state(),
                    assessment.targetState(),
                    state,
                    decision.blockers(),
                    assessment.requiredFacts(),
                    List.of(),
                    assessment.factSource().name(),
                    reason,
                    constraintViews);
        }

        if (!unknown.isEmpty()) {
            return new ChangeTransitionEvaluation(
                    assessment.source().state(),
                    assessment.targetState(),
                    ChangeTransitionEvaluationState.UNKNOWN,
                    List.of(),
                    assessment.requiredFacts(),
                    List.of("blockingConstraints"),
                    assessment.factSource().name(),
                    "Transition cannot be asserted ALLOWED because constraint blocking semantics are unknown",
                    constraintViews);
        }

        return new ChangeTransitionEvaluation(
                assessment.source().state(),
                assessment.targetState(),
                ChangeTransitionEvaluationState.ALLOWED,
                List.of(),
                assessment.requiredFacts(),
                List.of(),
                assessment.factSource().name(),
                "Transition is allowed by MORPHEUS lifecycle and explicit constraint rules",
                constraintViews);
    }

    private List<ConstraintEvaluation> constraintEvaluations(
            ChangeLifecycleQualityAssessment assessment,
            SnapshotBusinessContent content) {
        return content.constraints().stream()
                .filter(item -> item.changeId().equals(assessment.source().changeId()))
                .sorted(Comparator.comparing(item -> item.id().toString()))
                .map(item -> item.evaluateFor(assessment.targetState()))
                .toList();
    }

    private List<String> withConstraintAvailability(List<String> unavailable, boolean constraintUnknown) {
        if (!constraintUnknown || unavailable.contains("blockingConstraints")) {
            return unavailable;
        }
        List<String> copy = new ArrayList<>(unavailable);
        copy.add("blockingConstraints");
        return List.copyOf(copy);
    }
}
