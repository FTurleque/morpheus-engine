package com.morpheus.application.query;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/** Deterministic business-content queries over published snapshot projections. */
public final class BusinessContentQueryService {
    private static final Comparator<ChangeProposal> CHANGE_ORDER = Comparator.comparing(ChangeProposal::id);
    private static final Comparator<Constraint> CONSTRAINT_ORDER = Comparator.comparing(Constraint::id);
    private static final Comparator<DesignDecision> DECISION_ORDER = Comparator.comparing(DesignDecision::id);
    private static final Comparator<ImplementationTask> TASK_ORDER = Comparator.comparing(ImplementationTask::id);
    private static final Comparator<AcceptanceCriterion> ACCEPTANCE_ORDER = Comparator.comparing(AcceptanceCriterion::id);

    private final SpecificationKnowledgeStore snapshotStore;
    private final SnapshotBusinessContentStore contentStore;

    public BusinessContentQueryService(
            SpecificationKnowledgeStore snapshotStore,
            SnapshotBusinessContentStore contentStore) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.contentStore = Objects.requireNonNull(contentStore, "contentStore");
    }

    public Optional<SnapshotItemResult<Specification>> activeSpecification(
            ProjectSpecificationId projectId,
            SpecificationId specificationId) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(specificationId, "specificationId");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> specification(snapshot, specificationId));
    }

    public SnapshotItemResult<Specification> snapshotSpecification(
            KnowledgeSnapshotId snapshotId,
            SpecificationId specificationId) {
        Objects.requireNonNull(specificationId, "specificationId");
        return specification(requirePublished(snapshotId), specificationId);
    }

    public Optional<SnapshotItemResult<ChangeProposal>> activeChange(
            ProjectSpecificationId projectId,
            ChangeId changeId) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(changeId, "changeId");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> change(snapshot, changeId));
    }

    /** The changes of the ACTIVE snapshot: those the source keeps as archived when {@code archived}, the others otherwise. */
    public Optional<SnapshotPage<ChangeProposal>> listActiveChanges(
            ProjectSpecificationId projectId,
            boolean archived,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> changes(snapshot, archived, pageRequest));
    }

    public Optional<NamedChangePage<Constraint>> activeConstraints(
            ProjectSpecificationId projectId,
            ChangeId changeId,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> constraints(snapshot, changeId, pageRequest));
    }

    public Optional<NamedChangePage<DesignDecision>> activeDesignDecisions(
            ProjectSpecificationId projectId,
            ChangeId changeId,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> designDecisions(snapshot, changeId, pageRequest));
    }

    public Optional<NamedChangePage<ImplementationTask>> activeImplementationTasks(
            ProjectSpecificationId projectId,
            ChangeId changeId,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> implementationTasks(snapshot, changeId, pageRequest));
    }

    public Optional<SnapshotPage<AcceptanceCriterion>> activeAcceptanceCriteria(
            ProjectSpecificationId projectId,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> acceptanceCriteria(snapshot, pageRequest));
    }

    public Optional<NamedChangePage<AcceptanceCriterion>> activeAcceptanceCriteriaForChange(
            ProjectSpecificationId projectId,
            ChangeId changeId,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> acceptanceCriteriaForChange(snapshot, changeId, pageRequest));
    }

    public Optional<SnapshotPage<AcceptanceCriterion>> activeAcceptanceCriteriaForRequirement(
            ProjectSpecificationId projectId,
            RequirementId requirementId,
            PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(requirementId, "requirementId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        return snapshotStore.activeSnapshot(projectId)
                .map(snapshot -> acceptanceCriteriaForRequirement(snapshot, requirementId, pageRequest));
    }

    private SnapshotItemResult<Specification> specification(
            KnowledgeSnapshotMetadata snapshot,
            SpecificationId specificationId) {
        Optional<Specification> item = content(snapshot).specifications().stream()
                .filter(candidate -> candidate.id().equals(specificationId))
                .findFirst();
        return new SnapshotItemResult<>(snapshot, item);
    }

    private SnapshotItemResult<ChangeProposal> change(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId) {
        Optional<ChangeProposal> item = everyContent(snapshot).changes().stream()
                .filter(candidate -> candidate.id().equals(changeId))
                .findFirst();
        return new SnapshotItemResult<>(snapshot, item);
    }

    private SnapshotPage<ChangeProposal> changes(
            KnowledgeSnapshotMetadata snapshot,
            boolean archived,
            PageRequest pageRequest) {
        Stream<ChangeProposal> matches = archived
                ? everyContent(snapshot).changes().stream().filter(candidate -> candidate.filing().archived())
                : content(snapshot).changes().stream();
        return page(snapshot, matches.sorted(CHANGE_ORDER).toList(), pageRequest);
    }

    private NamedChangePage<Constraint> constraints(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId,
            PageRequest pageRequest) {
        return ownedBy(snapshot, changeId, content -> content.constraints().stream()
                .filter(candidate -> candidate.changeId().equals(changeId))
                .sorted(CONSTRAINT_ORDER), pageRequest);
    }

    private NamedChangePage<DesignDecision> designDecisions(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId,
            PageRequest pageRequest) {
        return ownedBy(snapshot, changeId, content -> content.designDecisions().stream()
                .filter(candidate -> candidate.changeId().equals(changeId))
                .sorted(DECISION_ORDER), pageRequest);
    }

    private NamedChangePage<ImplementationTask> implementationTasks(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId,
            PageRequest pageRequest) {
        return ownedBy(snapshot, changeId, content -> content.tasks().stream()
                .filter(candidate -> candidate.changeId().equals(changeId))
                .sorted(TASK_ORDER), pageRequest);
    }

    private SnapshotPage<AcceptanceCriterion> acceptanceCriteria(
            KnowledgeSnapshotMetadata snapshot,
            PageRequest pageRequest) {
        return page(snapshot, content(snapshot).acceptanceCriteria().stream().sorted(ACCEPTANCE_ORDER).toList(), pageRequest);
    }

    private NamedChangePage<AcceptanceCriterion> acceptanceCriteriaForChange(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId,
            PageRequest pageRequest) {
        return ownedBy(snapshot, changeId, content -> content.acceptanceCriteria().stream()
                .filter(candidate -> candidate.changeId().filter(changeId::equals).isPresent())
                .sorted(ACCEPTANCE_ORDER), pageRequest);
    }

    private SnapshotPage<AcceptanceCriterion> acceptanceCriteriaForRequirement(
            KnowledgeSnapshotMetadata snapshot,
            RequirementId requirementId,
            PageRequest pageRequest) {
        List<AcceptanceCriterion> matches = content(snapshot).acceptanceCriteria().stream()
                .filter(candidate -> candidate.requirementId().filter(requirementId::equals).isPresent())
                .sorted(ACCEPTANCE_ORDER)
                .toList();
        return page(snapshot, matches, pageRequest);
    }

    /** The page and the standing of the change come from the same content, read once with its archived changes. */
    private <T> NamedChangePage<T> ownedBy(
            KnowledgeSnapshotMetadata snapshot,
            ChangeId changeId,
            Function<SnapshotBusinessContent, Stream<T>> owned,
            PageRequest pageRequest) {
        SnapshotBusinessContent content = everyContent(snapshot);
        return new NamedChangePage<>(
                changeId,
                NamedChangeStanding.heldBy(content, changeId).orElse(NamedChangeStanding.ABSENT),
                content.archivedChangesLeftOut(),
                page(snapshot, owned.apply(content).toList(), pageRequest));
    }

    private SnapshotBusinessContent content(KnowledgeSnapshotMetadata snapshot) {
        return projected(snapshot, contentStore.findUnarchivedContent(snapshot.id()));
    }

    /** The content with its archived changes: for a page of them, and for a read that designates one change. */
    private SnapshotBusinessContent everyContent(KnowledgeSnapshotMetadata snapshot) {
        return projected(snapshot, contentStore.findSnapshotContent(snapshot.id()));
    }

    private static SnapshotBusinessContent projected(
            KnowledgeSnapshotMetadata snapshot, Optional<SnapshotBusinessContent> found) {
        return found.orElseThrow(() -> new KnowledgeStoreException(
                "published snapshot has no business-content projection: " + snapshot.id()));
    }

    private KnowledgeSnapshotMetadata requirePublished(KnowledgeSnapshotId snapshotId) {
        Objects.requireNonNull(snapshotId, "snapshotId");
        KnowledgeSnapshotMetadata snapshot = snapshotStore.findSnapshot(snapshotId)
                .orElseThrow(() -> new KnowledgeStoreException("unknown knowledge snapshot: " + snapshotId));
        if (snapshot.state() != KnowledgeSnapshotState.ACTIVE
                && snapshot.state() != KnowledgeSnapshotState.RETIRED) {
            throw new KnowledgeStoreException(
                    "business-content query requires an ACTIVE or RETIRED snapshot: "
                            + snapshot.id() + " is " + snapshot.state());
        }
        return snapshot;
    }

    private <T> SnapshotPage<T> page(
            KnowledgeSnapshotMetadata snapshot,
            List<T> matches,
            PageRequest pageRequest) {
        int totalMatches = matches.size();
        int from = Math.min(pageRequest.offset(), totalMatches);
        long requestedEnd = (long) from + pageRequest.limit();
        int to = (int) Math.min(requestedEnd, totalMatches);
        List<T> items = matches.subList(from, to);
        return new SnapshotPage<>(snapshot, items, pageRequest, totalMatches, to < totalMatches);
    }
}
