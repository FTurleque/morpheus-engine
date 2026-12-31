package com.morpheus.application.store;

import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.version.SpecificationVersionId;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Immutable snapshot-owned projection for non-Requirement normalized business content. {@code archivedChangesLeftOut}
 * counts the archived changes the source held at the publication and this content does not, because they exceeded the
 * read budget of the archive. {@code requirementHistory} holds what its archived changes declare to have written.
 */
public record SnapshotBusinessContent(
        KnowledgeSnapshotId snapshotId,
        SpecificationVersionId specificationVersionId,
        List<Specification> specifications,
        List<Scenario> scenarios,
        List<ChangeProposal> changes,
        List<Constraint> constraints,
        List<DesignDecision> designDecisions,
        List<ImplementationTask> tasks,
        List<AcceptanceCriterion> acceptanceCriteria,
        List<Evidence> evidence,
        int archivedChangesLeftOut,
        RequirementHistory requirementHistory) {

    public SnapshotBusinessContent {
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(specificationVersionId, "specificationVersionId");
        specifications = canonical(specifications, item -> item.id().toString(), "specifications");
        scenarios = canonical(scenarios, item -> item.id().toString(), "scenarios");
        changes = canonical(changes, item -> item.id().toString(), "changes");
        constraints = canonical(constraints, item -> item.id().toString(), "constraints");
        designDecisions = canonical(designDecisions, item -> item.id().toString(), "designDecisions");
        tasks = canonical(tasks, item -> item.id().toString(), "tasks");
        acceptanceCriteria = canonical(
                acceptanceCriteria, item -> item.id().toString(), "acceptanceCriteria");
        evidence = canonical(evidence, item -> item.id().toString(), "evidence");
        if (archivedChangesLeftOut < 0) {
            throw new IllegalArgumentException("archivedChangesLeftOut must be >= 0");
        }

        Set<EvidenceId> evidenceIds = new HashSet<>();
        evidence.forEach(item -> evidenceIds.add(item.id()));
        specifications.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        scenarios.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        changes.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        constraints.forEach(item -> {
            requireEvidence(item.provenance().evidenceId(), evidenceIds);
            item.supportingEvidenceIds().forEach(evidenceId -> requireEvidence(evidenceId, evidenceIds));
        });
        designDecisions.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        tasks.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        acceptanceCriteria.forEach(item -> {
            requireEvidence(item.provenance().evidenceId(), evidenceIds);
            item.verificationEvidenceIds().forEach(evidenceId -> requireEvidence(evidenceId, evidenceIds));
        });

        Set<ChangeId> changeIds = new HashSet<>();
        changes.forEach(item -> changeIds.add(item.id()));
        constraints.forEach(item -> requireKnownChange(item.changeId(), changeIds, "constraint", item.id()));
        designDecisions.forEach(item -> requireKnownChange(item.changeId(), changeIds, "design decision", item.id()));
        tasks.forEach(item -> requireKnownChange(item.changeId(), changeIds, "task", item.id()));
        acceptanceCriteria.forEach(item -> item.changeId().ifPresent(changeId ->
                requireKnownChange(changeId, changeIds, "acceptance criterion", item.id())));

        Set<ChangeId> archivedIds = new HashSet<>();
        changes.stream().filter(change -> change.filing().archived()).forEach(change -> archivedIds.add(change.id()));
        Objects.requireNonNull(requirementHistory, "requirementHistory").writings().forEach(writing -> {
            requireKnownChange(writing.changeId(), changeIds, "requirement writing", writing.title());
            if (!archivedIds.contains(writing.changeId())) {
                throw new IllegalArgumentException(
                        "requirement writing belongs to a change that is not archived: " + writing.changeId());
            }
        });
    }

    /**
     * This content without the changes the source keeps as archived, the constraints, design decisions, tasks and
     * acceptance criteria those changes own, the evidence that only they cite, and the requirement writings they declare.
     * The count of the archived changes the publication left out and the history coverage of each provider are kept: they
     * say what the publication read, not what this copy sets aside.
     */
    public SnapshotBusinessContent withoutArchivedChanges() {
        Set<ChangeId> archived = new HashSet<>();
        changes.stream().filter(change -> change.filing().archived()).forEach(change -> archived.add(change.id()));
        if (archived.isEmpty()) {
            return this;
        }
        Set<EvidenceId> citedByArchived = citedEvidence(archived::contains);
        citedByArchived.removeAll(citedEvidence(changeId -> !archived.contains(changeId)));
        return new SnapshotBusinessContent(
                snapshotId,
                specificationVersionId,
                specifications,
                scenarios,
                changes.stream().filter(item -> !archived.contains(item.id())).toList(),
                constraints.stream().filter(item -> !archived.contains(item.changeId())).toList(),
                designDecisions.stream().filter(item -> !archived.contains(item.changeId())).toList(),
                tasks.stream().filter(item -> !archived.contains(item.changeId())).toList(),
                acceptanceCriteria.stream()
                        .filter(item -> item.changeId().filter(archived::contains).isEmpty())
                        .toList(),
                evidence.stream().filter(item -> !citedByArchived.contains(item.id())).toList(),
                archivedChangesLeftOut,
                new RequirementHistory(List.of(), requirementHistory.coverageByProvider()));
    }

    /** The evidence cited by the matching changes and by what they own. */
    private Set<EvidenceId> citedEvidence(Predicate<ChangeId> ofChange) {
        Set<EvidenceId> cited = new HashSet<>();
        changes.stream().filter(item -> ofChange.test(item.id()))
                .forEach(item -> cited.add(item.provenance().evidenceId()));
        constraints.stream().filter(item -> ofChange.test(item.changeId())).forEach(item -> {
            cited.add(item.provenance().evidenceId());
            cited.addAll(item.supportingEvidenceIds());
        });
        designDecisions.stream().filter(item -> ofChange.test(item.changeId()))
                .forEach(item -> cited.add(item.provenance().evidenceId()));
        tasks.stream().filter(item -> ofChange.test(item.changeId()))
                .forEach(item -> cited.add(item.provenance().evidenceId()));
        acceptanceCriteria.stream().filter(item -> item.changeId().filter(ofChange).isPresent()).forEach(item -> {
            cited.add(item.provenance().evidenceId());
            cited.addAll(item.verificationEvidenceIds());
        });
        return cited;
    }

    /** The version the snapshot of this content is bound to, read by the store. */
    public void requireBoundTo(SpecificationVersionId boundVersion) {
        if (!boundVersion.equals(specificationVersionId)) {
            throw new KnowledgeStoreException("business content does not match snapshot specification version");
        }
    }

    /** Every specification and change of the content belongs to the project of its snapshot, read by the store. */
    public void requireOwnedBy(ProjectSpecificationId projectId) {
        specifications.forEach(specification -> {
            if (!specification.projectId().equals(projectId)) {
                throw new KnowledgeStoreException("specification belongs to another project: " + specification.id());
            }
        });
        changes.forEach(change -> {
            if (!change.projectId().equals(projectId)) {
                throw new KnowledgeStoreException("change belongs to another project: " + change.id());
            }
        });
    }

    private static <T> List<T> canonical(
            List<T> source,
            java.util.function.Function<T, String> identity,
            String name) {
        Objects.requireNonNull(source, name);
        List<T> copy = source.stream()
                .peek(item -> Objects.requireNonNull(item, name + " item"))
                .sorted(Comparator.comparing(identity))
                .toList();
        Set<String> seen = new HashSet<>();
        for (T item : copy) {
            String id = identity.apply(item);
            if (!seen.add(id)) {
                throw new IllegalArgumentException("duplicate " + name + " identity: " + id);
            }
        }
        return List.copyOf(copy);
    }

    private static void requireEvidence(EvidenceId evidenceId, Set<EvidenceId> knownEvidence) {
        if (!knownEvidence.contains(evidenceId)) {
            throw new IllegalArgumentException("provenance references unknown evidence: " + evidenceId);
        }
    }

    private static void requireKnownChange(ChangeId changeId, Set<ChangeId> knownChanges, String type, Object id) {
        if (!knownChanges.contains(changeId)) {
            throw new IllegalArgumentException(type + " references unknown change: " + id);
        }
    }
}
