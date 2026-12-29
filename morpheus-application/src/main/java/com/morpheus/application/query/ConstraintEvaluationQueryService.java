package com.morpheus.application.query;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintEvaluation;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;

/** Deterministic snapshot-scoped query for explicit M16 constraint-policy evaluations. */
public final class ConstraintEvaluationQueryService {
    private final SpecificationKnowledgeStore snapshotStore;
    private final SnapshotBusinessContentStore contentStore;
    private final BiFunction<Constraint, ChangeLifecycleState, ConstraintEvaluation> evaluator;

    public ConstraintEvaluationQueryService(
            SpecificationKnowledgeStore snapshotStore,
            SnapshotBusinessContentStore contentStore) {
        this(snapshotStore, contentStore, Constraint::evaluateFor);
    }

    ConstraintEvaluationQueryService(
            SpecificationKnowledgeStore snapshotStore,
            SnapshotBusinessContentStore contentStore,
            BiFunction<Constraint, ChangeLifecycleState, ConstraintEvaluation> evaluator) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.contentStore = Objects.requireNonNull(contentStore, "contentStore");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
    }

    public Optional<ChangeConstraintEvaluations> activeEvaluations(
            ProjectSpecificationId projectId,
            ChangeId changeId,
            ChangeLifecycleState targetState,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> evaluations(snapshot, changeId, targetState, pageRequest));
    }

    /**
     * The page and the standing of the change in the given published snapshot. A caller that walks the pages hands the same
     * snapshot to each: an offset means nothing in another one.
     */
    public ChangeConstraintEvaluations evaluations(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId,
            ChangeLifecycleState targetState,
            PageRequest pageRequest) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(targetState, "targetState");
        Objects.requireNonNull(pageRequest, "pageRequest");
        requirePublished(snapshot);
        var content = contentStore.findUnarchivedContent(snapshot.id())
                .orElseThrow(() -> new KnowledgeStoreException(
                        "published snapshot has no business-content projection: " + snapshot.id()));
        List<Constraint> matches = content.constraints().stream()
                .filter(item -> item.changeId().equals(changeId))
                .sorted(java.util.Comparator.comparing(item -> item.id().toString()))
                .toList();
        int from = Math.min(pageRequest.offset(), matches.size());
        int to = Math.min(from + pageRequest.limit(), matches.size());
        List<ConstraintEvaluation> items = matches.subList(from, to).stream()
                .map(item -> evaluator.apply(item, targetState))
                .toList();
        return new ChangeConstraintEvaluations(
                NamedChangeStanding.of(changeId, content, contentStore),
                content.archivedChangesLeftOut(),
                new SnapshotPage<>(snapshot, items, pageRequest, matches.size(), to < matches.size()));
    }

    private static void requirePublished(KnowledgeSnapshotMetadata snapshot) {
        if (snapshot.state() != KnowledgeSnapshotState.ACTIVE
                && snapshot.state() != KnowledgeSnapshotState.RETIRED) {
            throw new KnowledgeStoreException(
                    "constraint evaluation requires an ACTIVE or RETIRED snapshot: "
                            + snapshot.id() + " is " + snapshot.state());
        }
    }
}
