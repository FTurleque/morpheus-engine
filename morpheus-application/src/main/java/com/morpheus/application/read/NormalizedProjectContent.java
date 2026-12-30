package com.morpheus.application.read;

import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.acceptance.AcceptanceCriterionId;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementDelta;
import com.morpheus.domain.requirement.RequirementDeltaId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Coherent provider-neutral content produced by one normalization pass. {@code archivedChangesLeftOut} counts the
 * archived changes the source holds and this content does not, because they exceed the budget of the archive: zero for a
 * source without archive or whose archive was read whole. For a request without archived changes it says nothing of the
 * archive, which was not read. {@code requirementHistory} holds what the archived changes declare to have written.
 */
public record NormalizedProjectContent(
        ProjectSpecification project,
        List<Specification> specifications,
        List<Requirement> requirements,
        List<Scenario> scenarios,
        List<ChangeProposal> changes,
        List<RequirementDelta> requirementDeltas,
        List<Constraint> constraints,
        List<DesignDecision> designDecisions,
        List<ImplementationTask> tasks,
        List<AcceptanceCriterion> acceptanceCriteria,
        List<Evidence> evidence,
        List<Diagnostic> diagnostics,
        int archivedChangesLeftOut,
        RequirementHistory requirementHistory) {

    public NormalizedProjectContent {
        Objects.requireNonNull(project, "project");
        specifications = List.copyOf(Objects.requireNonNull(specifications, "specifications"));
        requirements = List.copyOf(Objects.requireNonNull(requirements, "requirements"));
        scenarios = List.copyOf(Objects.requireNonNull(scenarios, "scenarios"));
        changes = List.copyOf(Objects.requireNonNull(changes, "changes"));
        requirementDeltas = List.copyOf(Objects.requireNonNull(requirementDeltas, "requirementDeltas"));
        constraints = List.copyOf(Objects.requireNonNull(constraints, "constraints"));
        designDecisions = List.copyOf(Objects.requireNonNull(designDecisions, "designDecisions"));
        tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        acceptanceCriteria = List.copyOf(Objects.requireNonNull(acceptanceCriteria, "acceptanceCriteria"));
        evidence = List.copyOf(Objects.requireNonNull(evidence, "evidence"));
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        if (archivedChangesLeftOut < 0) {
            throw new IllegalArgumentException("archivedChangesLeftOut must be >= 0");
        }
        Objects.requireNonNull(requirementHistory, "requirementHistory");

        Set<SpecificationId> specificationIds = new HashSet<>();
        for (Specification specification : specifications) {
            if (!specification.projectId().equals(project.id())) {
                throw new IllegalArgumentException("specification belongs to another project: " + specification.id());
            }
            if (!specificationIds.add(specification.id())) {
                throw new IllegalArgumentException("duplicate specification identity: " + specification.id());
            }
        }

        Set<RequirementId> requirementIds = new HashSet<>();
        for (Requirement requirement : requirements) {
            if (!specificationIds.contains(requirement.specificationId())) {
                throw new IllegalArgumentException("requirement references unknown specification: " + requirement.id());
            }
            if (!requirementIds.add(requirement.id())) {
                throw new IllegalArgumentException("duplicate requirement identity: " + requirement.id());
            }
        }

        scenarios.forEach(scenario -> scenario.requirementId().ifPresent(requirementId -> {
            if (!requirementIds.contains(requirementId)) {
                throw new IllegalArgumentException("scenario references unknown requirement: " + scenario.id());
            }
        }));

        Set<ChangeId> changeIds = new HashSet<>();
        Set<ChangeId> archivedChangeIds = new HashSet<>();
        for (ChangeProposal change : changes) {
            if (!change.projectId().equals(project.id())) {
                throw new IllegalArgumentException("change belongs to another project: " + change.id());
            }
            if (!changeIds.add(change.id())) {
                throw new IllegalArgumentException("duplicate change identity: " + change.id());
            }
            if (change.filing().archived()) {
                archivedChangeIds.add(change.id());
            }
        }

        for (RequirementWriting writing : requirementHistory.writings()) {
            requireKnownChange(writing.changeId(), changeIds, "requirement writing", writing.title());
            if (!archivedChangeIds.contains(writing.changeId())) {
                throw new IllegalArgumentException(
                        "requirement writing belongs to a change that is not archived: " + writing.changeId());
            }
        }

        Set<RequirementDeltaId> requirementDeltaIds = new HashSet<>();
        for (RequirementDelta delta : requirementDeltas) {
            requireKnownChange(delta.changeId(), changeIds, "requirement delta", delta.id());
            if (archivedChangeIds.contains(delta.changeId())) {
                throw new IllegalArgumentException("requirement delta belongs to an archived change: " + delta.id());
            }
            if (!requirementDeltaIds.add(delta.id())) {
                throw new IllegalArgumentException("duplicate requirement delta identity: " + delta.id());
            }
        }

        Set<ConstraintId> constraintIds = new HashSet<>();
        for (Constraint constraint : constraints) {
            requireKnownChange(constraint.changeId(), changeIds, "constraint", constraint.id());
            if (!constraintIds.add(constraint.id())) {
                throw new IllegalArgumentException("duplicate constraint identity: " + constraint.id());
            }
        }

        Set<DesignDecisionId> decisionIds = new HashSet<>();
        for (DesignDecision decision : designDecisions) {
            requireKnownChange(decision.changeId(), changeIds, "design decision", decision.id());
            if (!decisionIds.add(decision.id())) {
                throw new IllegalArgumentException("duplicate design decision identity: " + decision.id());
            }
        }

        Set<TaskId> taskIds = new HashSet<>();
        for (ImplementationTask task : tasks) {
            requireKnownChange(task.changeId(), changeIds, "task", task.id());
            if (!taskIds.add(task.id())) {
                throw new IllegalArgumentException("duplicate task identity: " + task.id());
            }
        }

        Set<AcceptanceCriterionId> acceptanceCriterionIds = new HashSet<>();
        for (AcceptanceCriterion criterion : acceptanceCriteria) {
            criterion.requirementId().ifPresent(requirementId -> requireKnownRequirement(
                    requirementId, requirementIds, "acceptance criterion", criterion.id()));
            criterion.changeId().ifPresent(changeId -> requireKnownChange(
                    changeId, changeIds, "acceptance criterion", criterion.id()));
            if (!acceptanceCriterionIds.add(criterion.id())) {
                throw new IllegalArgumentException("duplicate acceptance criterion identity: " + criterion.id());
            }
        }

        Set<EvidenceId> evidenceIds = new HashSet<>();
        evidence.forEach(item -> {
            if (!evidenceIds.add(item.id())) {
                throw new IllegalArgumentException("duplicate evidence identity: " + item.id());
            }
        });

        specifications.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        requirements.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        scenarios.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        changes.forEach(item -> requireEvidence(item.provenance().evidenceId(), evidenceIds));
        requirementDeltas.forEach(item -> {
            requireEvidence(item.provenance().evidenceId(), evidenceIds);
            item.scenarios().forEach(scenario -> requireEvidence(scenario.provenance().evidenceId(), evidenceIds));
        });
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
    }

    /**
     * Content that carries current specifications alone: no change, requirement delta, constraint, design decision,
     * task or acceptance criterion.
     */
    public static NormalizedProjectContent currentSpecificationsOnly(
            ProjectSpecification project,
            List<Specification> specifications,
            List<Requirement> requirements,
            List<Scenario> scenarios,
            List<Evidence> evidence,
            List<Diagnostic> diagnostics) {
        return new NormalizedProjectContent(
                project,
                specifications,
                requirements,
                scenarios,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                evidence,
                diagnostics,
                0,
                RequirementHistory.none());
    }

    /** This content with other diagnostics: every entity and the count of the archived changes left out are kept. */
    public NormalizedProjectContent withDiagnostics(List<Diagnostic> replacement) {
        return new NormalizedProjectContent(
                project,
                specifications,
                requirements,
                scenarios,
                changes,
                requirementDeltas,
                constraints,
                designDecisions,
                tasks,
                acceptanceCriteria,
                evidence,
                replacement,
                archivedChangesLeftOut,
                requirementHistory);
    }

    /** Content of a source that states no acceptance criterion, with no archived change left out. */
    public static NormalizedProjectContent withoutAcceptanceCriteria(
            ProjectSpecification project,
            List<Specification> specifications,
            List<Requirement> requirements,
            List<Scenario> scenarios,
            List<ChangeProposal> changes,
            List<RequirementDelta> requirementDeltas,
            List<Constraint> constraints,
            List<DesignDecision> designDecisions,
            List<ImplementationTask> tasks,
            List<Evidence> evidence,
            List<Diagnostic> diagnostics) {
        return new NormalizedProjectContent(
                project,
                specifications,
                requirements,
                scenarios,
                changes,
                requirementDeltas,
                constraints,
                designDecisions,
                tasks,
                List.of(),
                evidence,
                diagnostics,
                0,
                RequirementHistory.none());
    }

    private static void requireKnownChange(ChangeId changeId, Set<ChangeId> changeIds, String type, Object id) {
        if (!changeIds.contains(changeId)) {
            throw new IllegalArgumentException(type + " references unknown change: " + id);
        }
    }

    private static void requireKnownRequirement(
            RequirementId requirementId,
            Set<RequirementId> requirementIds,
            String type,
            Object id) {
        if (!requirementIds.contains(requirementId)) {
            throw new IllegalArgumentException(type + " references unknown requirement: " + id);
        }
    }

    private static void requireEvidence(EvidenceId evidenceId, Set<EvidenceId> evidenceIds) {
        if (!evidenceIds.contains(evidenceId)) {
            throw new IllegalArgumentException("provenance references unknown evidence: " + evidenceId);
        }
    }
}
