package com.morpheus.application.orchestration;

import com.morpheus.application.quality.ChangeCompletenessAssessment;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.store.AbsentChange;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeAbandonmentReason;
import com.morpheus.domain.change.lifecycle.ChangeLifecycle;
import com.morpheus.domain.change.lifecycle.ChangeLifecyclePolicy;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Transition evaluations of the changes of one published snapshot. The business content, the current requirements, and
 * the standing and completeness of each change are read when first needed and kept, so that a caller which evaluates
 * many transitions of the snapshot reads each of them once. It lives as long as the operation that opened it and is not
 * shared between threads.
 */
public final class SnapshotTransitionEvaluations {
    private final ChangeTransitionEvaluationService evaluations;
    private final ChangeCompletenessService completeness;
    private final SnapshotBusinessContentStore contentStore;
    private final KnowledgeSnapshotMetadata snapshot;
    private final Map<ChangeId, ChangeCompletenessAssessment> assessed = new HashMap<>();
    private final Map<ChangeId, NamedChangeStanding> standings = new HashMap<>();
    private SnapshotBusinessContent content;
    private Set<DomainIdentity> currentRequirements;

    SnapshotTransitionEvaluations(
            ChangeTransitionEvaluationService evaluations,
            ChangeCompletenessService completeness,
            SnapshotBusinessContentStore contentStore,
            KnowledgeSnapshotMetadata snapshot) {
        this.evaluations = Objects.requireNonNull(evaluations, "evaluations");
        this.completeness = Objects.requireNonNull(completeness, "completeness");
        this.contentStore = Objects.requireNonNull(contentStore, "contentStore");
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
    }

    public ChangeTransitionEvaluation evaluate(
            ChangeLifecycle source,
            ChangeLifecycleState targetState,
            ChangeLifecyclePolicy policy,
            Optional<ChangeAbandonmentReason> targetAbandonmentReason) {
        Objects.requireNonNull(source, "source");
        SnapshotBusinessContent snapshotContent = content();
        return evaluations.evaluate(
                snapshot, snapshotContent, completenessOf(snapshotContent, source.changeId()), source, targetState,
                policy, targetAbandonmentReason);
    }

    /** Where the change stands in this snapshot, for a caller that names a change it does not know to be held. */
    public NamedChangeStanding standingOf(ChangeId changeId) {
        NamedChangeStanding known = standings.get(changeId);
        if (known != null) {
            return known;
        }
        NamedChangeStanding standing = NamedChangeStanding.of(changeId, content(), contentStore);
        standings.put(changeId, standing);
        return standing;
    }

    /** How many archived changes the publication of this snapshot left out: an absent change may be one of them. */
    public int archivedChangesLeftOut() {
        return content().archivedChangesLeftOut();
    }

    private SnapshotBusinessContent content() {
        if (content == null) {
            content = contentStore.findUnarchivedContent(snapshot.id())
                    .orElseThrow(() -> new KnowledgeStoreException(
                            "published snapshot has no business-content projection: " + snapshot.id()));
        }
        return content;
    }

    private ChangeCompletenessAssessment completenessOf(SnapshotBusinessContent snapshotContent, ChangeId changeId) {
        ChangeCompletenessAssessment known = assessed.get(changeId);
        if (known != null) {
            return known;
        }
        ChangeCompletenessAssessment assessment = completeness
                .assessChange(snapshot, snapshotContent, changeId, this::currentRequirements)
                .orElseThrow(() -> new KnowledgeStoreException(AbsentChange.refusal(
                        "change lifecycle references a change absent from snapshot " + snapshot.id() + ": " + changeId,
                        contentStore, snapshot.id())));
        assessed.put(changeId, assessment);
        return assessment;
    }

    private Set<DomainIdentity> currentRequirements() {
        if (currentRequirements == null) {
            currentRequirements = completeness.currentRequirementIdentities(snapshot);
        }
        return currentRequirements;
    }
}
