package com.morpheus.application.quality;

import com.morpheus.application.store.ArchivedChangeException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.RegisteredProjects;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintEvaluationState;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityRelationType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Deterministic snapshot-derived completeness analysis for normalized change proposals. */
public final class ChangeCompletenessService {
    private static final Comparator<ChangeProposal> CHANGE_ORDER =
            Comparator.comparing(change -> change.id().toString());

    private final SpecificationKnowledgeStore snapshotStore;
    private final SnapshotBusinessContentStore contentStore;
    private final VersionedRequirementStore requirementStore;
    private final TraceabilityStore traceabilityStore;
    private final RegisteredProjects projects;

    public ChangeCompletenessService(
            SpecificationKnowledgeStore snapshotStore,
            SnapshotBusinessContentStore contentStore,
            VersionedRequirementStore requirementStore,
            TraceabilityStore traceabilityStore) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.contentStore = Objects.requireNonNull(contentStore, "contentStore");
        this.requirementStore = Objects.requireNonNull(requirementStore, "requirementStore");
        this.traceabilityStore = Objects.requireNonNull(traceabilityStore, "traceabilityStore");
        this.projects = new RegisteredProjects(snapshotStore);
    }

    public ChangeCompletenessReport assessSnapshot(KnowledgeSnapshotId snapshotId) {
        Objects.requireNonNull(snapshotId, "snapshotId");
        KnowledgeSnapshotMetadata snapshot = snapshotStore.findSnapshot(snapshotId)
                .orElseThrow(() -> new KnowledgeStoreException("unknown knowledge snapshot: " + snapshotId));
        requirePublished(snapshot);
        return assessPublished(snapshot);
    }

    /**
     * Assesses one change of the current work on the snapshot that is ACTIVE when it is read, and names that snapshot:
     * one published meanwhile changes neither. No other change is assessed.
     *
     * @throws ProjectEntityNotFoundException when the project does not exist, or its ACTIVE snapshot does not hold the
     *                                        change
     * @throws ArchivedChangeException        when its ACTIVE snapshot holds the change as archived
     * @throws KnowledgeStoreException        when the project has no ACTIVE snapshot
     */
    public ActiveChangeCompleteness assessActiveChange(ProjectSpecificationId projectId, ChangeId changeId) {
        KnowledgeSnapshotMetadata snapshot = projects.requireActiveSnapshot(projectId);
        SnapshotBusinessContent content = unarchivedContent(snapshot);
        NamedChangeStanding.of(changeId, content, contentStore)
                .requireUnarchived(changeId, content.archivedChangesLeftOut());
        return assessChange(snapshot, content, changeId)
                .map(assessment -> new ActiveChangeCompleteness(snapshot.id(), assessment))
                .orElseThrow();
    }

    /**
     * Assesses one change of a published snapshot whose business content the caller has already read, so that a caller
     * which evaluates the same change many times reads that content once. The assessment equals the one
     * {@link #assessSnapshot} gives for the change; the traceability read is that of the requested change alone. A
     * change the content does not hold is answered empty, before any requirement is listed.
     */
    public Optional<ChangeCompletenessAssessment> assessChange(
            KnowledgeSnapshotMetadata snapshot,
            SnapshotBusinessContent content,
            ChangeId changeId) {
        return assessChange(snapshot, content, changeId, () -> currentRequirementIdentities(snapshot));
    }

    /**
     * As {@link #assessChange(KnowledgeSnapshotMetadata, SnapshotBusinessContent, ChangeId)}, the current requirements
     * coming from the caller's supplier, asked for only once the change is found, so that a caller which assesses
     * several changes of one snapshot lists them once.
     */
    public Optional<ChangeCompletenessAssessment> assessChange(
            KnowledgeSnapshotMetadata snapshot,
            SnapshotBusinessContent content,
            ChangeId changeId,
            Supplier<Set<DomainIdentity>> currentRequirementIdentities) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(currentRequirementIdentities, "currentRequirementIdentities");
        requirePublished(snapshot);
        if (!content.snapshotId().equals(snapshot.id())) {
            throw new IllegalArgumentException(
                    "business content of snapshot " + content.snapshotId() + " cannot assess snapshot " + snapshot.id());
        }
        return content.changes().stream()
                .filter(change -> change.id().equals(changeId))
                .findFirst()
                .map(change -> {
                    Set<DomainIdentity> current = currentRequirementIdentities.get();
                    return assessChange(
                            snapshot, ChangeOwnedContent.of(content), change, affectedBy(snapshot, change, current));
                });
    }

    /** The refusal of a change the current work of the snapshot does not hold. */
    ProjectEntityNotFoundException absent(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
        return ProjectEntityNotFoundException.change(changeId, contentStore, snapshotId);
    }

    private ChangeCompletenessReport assessPublished(KnowledgeSnapshotMetadata snapshot) {
        return assess(snapshot, unarchivedContent(snapshot), currentRequirementIdentities(snapshot));
    }

    private SnapshotBusinessContent unarchivedContent(KnowledgeSnapshotMetadata snapshot) {
        return contentStore.findUnarchivedContent(snapshot.id())
                .orElseThrow(() -> new KnowledgeStoreException(
                        "published snapshot has no business-content projection: " + snapshot.id()));
    }

    /** Assesses every change of a published snapshot whose content and current requirements the caller has read. */
    ChangeCompletenessReport assess(
            KnowledgeSnapshotMetadata snapshot,
            SnapshotBusinessContent content,
            Set<DomainIdentity> currentRequirementIdentities) {
        ChangeOwnedContent owned = ChangeOwnedContent.of(content);
        Map<DomainIdentity, Set<DomainIdentity>> affectedByChange =
                ChangeAffectedRequirements.byChange(traceabilityStore, snapshot.id());

        List<ChangeCompletenessAssessment> assessments = content.changes().stream()
                .sorted(CHANGE_ORDER)
                .map(change -> assessChange(
                        snapshot,
                        owned,
                        change,
                        affectedByChange.getOrDefault(change.id().value(), Set.of()).stream()
                                .filter(currentRequirementIdentities::contains)
                                .collect(Collectors.toUnmodifiableSet())))
                .toList();
        return new ChangeCompletenessReport(snapshot, assessments);
    }

    public Set<DomainIdentity> currentRequirementIdentities(KnowledgeSnapshotMetadata snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        return PublishedSnapshotReadings.identitiesOf(
                requirementStore.listCurrentRequirementVersions(snapshot.id()));
    }

    /** The current requirements one change affects, from the links of that change alone. */
    private Set<DomainIdentity> affectedBy(
            KnowledgeSnapshotMetadata snapshot,
            ChangeProposal change,
            Set<DomainIdentity> currentRequirementIdentities) {
        return traceabilityStore
                .outgoing(
                        snapshot.id(),
                        new TraceabilityEntityRef(TraceabilityEntityKind.CHANGE, change.id().value()),
                        Set.of(TraceabilityRelationType.AFFECTS))
                .stream()
                .map(link -> link.target())
                .filter(target -> target.kind() == TraceabilityEntityKind.REQUIREMENT)
                .map(TraceabilityEntityRef::identity)
                .filter(currentRequirementIdentities::contains)
                .collect(Collectors.toUnmodifiableSet());
    }

    private ChangeCompletenessAssessment assessChange(
            KnowledgeSnapshotMetadata snapshot,
            ChangeOwnedContent owned,
            ChangeProposal change,
            Set<DomainIdentity> affectedRequirements) {
        TraceabilityEntityRef changeRef = new TraceabilityEntityRef(
                TraceabilityEntityKind.CHANGE,
                change.id().value());

        int currentRequirementCount = affectedRequirements.size();

        List<Constraint> changeConstraints = owned.constraintsOf(change.id());
        int constraintCount = changeConstraints.size();
        int designDecisionCount = owned.designDecisionCountOf(change.id());
        int implementationTaskCount = owned.taskCountOf(change.id());

        ChangeLifecycleFactAssessment facts = new ChangeLifecycleFactAssessment(
                QualityFactValue.of(currentRequirementCount > 0),
                criticalConstraintsKnown(changeConstraints),
                acceptanceCriteriaDefined(
                        owned.hasAcceptanceCriterion(change.id(), affectedRequirements), currentRequirementCount),
                QualityFactValue.UNAVAILABLE,
                QualityFactValue.of(designDecisionCount > 0),
                implementationTaskCount > 0 ? QualityFactValue.TRUE : QualityFactValue.UNAVAILABLE,
                knownBlocker(changeConstraints),
                QualityFactValue.UNAVAILABLE,
                QualityFactValue.UNAVAILABLE);

        return new ChangeCompletenessAssessment(
                change,
                facts,
                currentRequirementCount,
                constraintCount,
                designDecisionCount,
                implementationTaskCount,
                findings(snapshot, change, changeRef, currentRequirementCount, facts));
    }

    private static QualityFactValue criticalConstraintsKnown(List<Constraint> changeConstraints) {
        // allMatch is true of an empty stream: a change with no ingested constraint has observed none, which is not
        // the same as having observed that all of them are known.
        if (changeConstraints.isEmpty()) {
            return QualityFactValue.UNAVAILABLE;
        }
        return changeConstraints.stream().allMatch(Constraint::hasKnownApplicabilityAndSeverity)
                ? QualityFactValue.TRUE
                : QualityFactValue.UNAVAILABLE;
    }

    private static QualityFactValue acceptanceCriteriaDefined(boolean criterionPresent, int currentRequirementCount) {
        // Criteria attach to a change or to a requirement. Without any requirement link resolved for the change,
        // the requirement-attached ones cannot be enumerated, so an empty count is not an observation of absence.
        return criterionPresent
                ? QualityFactValue.TRUE
                : currentRequirementCount > 0 ? QualityFactValue.FALSE : QualityFactValue.UNAVAILABLE;
    }

    private static QualityFactValue knownBlocker(List<Constraint> changeConstraints) {
        var implementationEvaluations = changeConstraints.stream()
                .map(item -> item.evaluateFor(ChangeLifecycleState.IMPLEMENTING))
                .toList();
        if (implementationEvaluations.stream().anyMatch(item -> item.state() == ConstraintEvaluationState.BLOCKING)) {
            return QualityFactValue.TRUE;
        }
        return implementationEvaluations.stream().anyMatch(item -> item.state() == ConstraintEvaluationState.UNKNOWN)
                ? QualityFactValue.UNAVAILABLE
                : QualityFactValue.FALSE;
    }

    private static List<QualityFinding> findings(
            KnowledgeSnapshotMetadata snapshot,
            ChangeProposal change,
            TraceabilityEntityRef changeRef,
            int currentRequirementCount,
            ChangeLifecycleFactAssessment facts) {
        List<QualityFinding> findings = new ArrayList<>();
        if (currentRequirementCount == 0) {
            findings.add(new QualityFinding(
                    QualityFindingCode.CHANGE_WITHOUT_CURRENT_REQUIREMENT,
                    DiagnosticSeverity.WARNING,
                    QualityEvidenceKind.DETERMINISTIC,
                    changeRef,
                    "Change has no AFFECTS link resolving to a CURRENT requirement in this published snapshot",
                    Map.of(
                            "changeId", change.id().toString(),
                            "snapshotId", snapshot.id().toString()),
                    Optional.empty(),
                    List.of(change.provenance().evidenceId())));
        }

        List<String> unavailableFacts = facts.unavailableFacts();
        if (!unavailableFacts.isEmpty()) {
            findings.add(new QualityFinding(
                    QualityFindingCode.CHANGE_COMPLETENESS_PARTIALLY_OBSERVABLE,
                    DiagnosticSeverity.INFO,
                    QualityEvidenceKind.DETERMINISTIC,
                    changeRef,
                    "Change lifecycle completeness is only partially observable from normalized snapshot data",
                    Map.of(
                            "changeId", change.id().toString(),
                            "snapshotId", snapshot.id().toString(),
                            "unavailableFacts", String.join(",", unavailableFacts)),
                    Optional.empty(),
                    List.of(change.provenance().evidenceId())));
        }
        return findings;
    }

    private void requirePublished(KnowledgeSnapshotMetadata snapshot) {
        if (snapshot.state() != KnowledgeSnapshotState.ACTIVE
                && snapshot.state() != KnowledgeSnapshotState.RETIRED) {
            throw new KnowledgeStoreException(
                    "quality analysis requires an ACTIVE or RETIRED snapshot: "
                            + snapshot.id() + " is " + snapshot.state());
        }
    }
}
