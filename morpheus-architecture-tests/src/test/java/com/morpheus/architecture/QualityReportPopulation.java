package com.morpheus.architecture;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import com.morpheus.domain.version.EntityVersion;
import com.morpheus.domain.version.EntityVersionId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A published snapshot of {@code size} requirements, changes, tasks and decisions, every kind with linked and unlinked
 * members: a requirement is orphan, the source of a link only, the target of a link only, or affected by its change;
 * a decision is traced by its change or not, or by the change of another decision; a few changes point to a reference
 * the snapshot does not hold. The members the links leave unlinked are named, so that a test can compare a report with
 * what the links establish.
 */
record QualityReportPopulation(
        KnowledgeSnapshotId snapshotId,
        ProjectSpecificationId projectId,
        SpecificationVersionId versionId,
        Evidence evidence,
        Specification specification,
        List<Requirement> requirements,
        List<ChangeProposal> changes,
        List<ImplementationTask> tasks,
        List<DesignDecision> decisions,
        List<TraceabilityLink> links,
        Set<DomainIdentity> orphanRequirements,
        Set<DomainIdentity> uncoveredTasks,
        Set<DomainIdentity> changesWithoutCurrentRequirement,
        Set<DomainIdentity> untracedDecisions,
        Set<DomainIdentity> brokenReferences) {

    private static final Instant T0 = Instant.parse("2026-12-17T09:00:00Z");

    static QualityReportPopulation of(int size) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("specs/cost.md"), Optional.empty(), Optional.of("sha256:cost"));
        Provenance provenance = new Provenance(
                new ProviderId("cost"), Optional.of("1"), evidence.source(), Optional.of("COST"),
                Optional.of("revision-1"), evidence.id());
        Specification specification = new Specification(
                SpecificationId.generate(), projectId, "cost", "Cost", Optional.empty(), provenance);
        List<Requirement> requirements = new ArrayList<>();
        List<ChangeProposal> changes = new ArrayList<>();
        List<ImplementationTask> tasks = new ArrayList<>();
        List<DesignDecision> decisions = new ArrayList<>();
        List<TraceabilityLink> links = new ArrayList<>();
        Set<DomainIdentity> orphanRequirements = new HashSet<>();
        Set<DomainIdentity> uncoveredTasks = new HashSet<>();
        Set<DomainIdentity> changesWithoutCurrentRequirement = new HashSet<>();
        Set<DomainIdentity> untracedDecisions = new HashSet<>();
        Set<DomainIdentity> brokenReferences = new HashSet<>();

        for (int index = 0; index < size; index++) {
            requirements.add(new Requirement(
                    RequirementId.generate(), specification.id(), Optional.of("REQ-" + index),
                    "Requirement " + index, "MORPHEUS SHALL satisfy requirement " + index + ".", provenance));
            ChangeProposal change = ChangeProposal.notArchived(
                    ChangeId.generate(), projectId, Optional.of("change-" + index), "Change " + index,
                    "Change " + index + ".", List.of(), List.of(), List.of(), provenance);
            changes.add(change);
            tasks.add(new ImplementationTask(
                    TaskId.generate(), change.id(), Optional.of("TASK-" + index), "Task " + index, false, provenance));
            decisions.add(new DesignDecision(
                    DesignDecisionId.generate(), change.id(), "Decision " + index, "Decide " + index, provenance));
        }

        for (int index = 0; index < size; index++) {
            Requirement requirement = requirements.get(index);
            TraceabilityEntityRef requirementRef = ref(TraceabilityEntityKind.REQUIREMENT, requirement.id().value());
            TraceabilityEntityRef changeRef = ref(TraceabilityEntityKind.CHANGE, changes.get(index).id().value());
            TraceabilityEntityRef taskRef = ref(
                    TraceabilityEntityKind.IMPLEMENTATION_TASK, tasks.get(index).id().value());
            TraceabilityEntityRef decisionRef = ref(
                    TraceabilityEntityKind.DESIGN_DECISION, decisions.get(index).id().value());
            boolean changeCoversItsTask = false;

            switch (index % 4) {
                case 0 -> orphanRequirements.add(requirement.id().value());
                case 1 -> links.add(link(requirementRef, TraceabilityRelationType.SATISFIES,
                        ref(TraceabilityEntityKind.SCENARIO, DomainIdentity.generate()), evidence));
                case 2 -> {
                    links.add(link(taskRef, TraceabilityRelationType.IMPLEMENTS, requirementRef, evidence));
                    links.add(link(changeRef, TraceabilityRelationType.AFFECTS,
                            ref(TraceabilityEntityKind.REQUIREMENT, DomainIdentity.generate()), evidence));
                }
                default -> {
                    links.add(link(changeRef, TraceabilityRelationType.AFFECTS, requirementRef, evidence));
                    changeCoversItsTask = true;
                }
            }
            if (!changeCoversItsTask) {
                uncoveredTasks.add(tasks.get(index).id().value());
                changesWithoutCurrentRequirement.add(changes.get(index).id().value());
            }

            if (index % 2 == 0) {
                links.add(link(changeRef, TraceabilityRelationType.DECIDED_BY, decisionRef, evidence));
            } else {
                untracedDecisions.add(decisions.get(index).id().value());
                if (index % 4 == 1) {
                    links.add(link(changeRef, TraceabilityRelationType.DECIDED_BY, ref(
                            TraceabilityEntityKind.DESIGN_DECISION, decisions.get((index + 2) % size).id().value()),
                            evidence));
                }
            }

            if (index % 5 == 0) {
                TraceabilityEntityRef reference = ref(TraceabilityEntityKind.EXTERNAL_REFERENCE, DomainIdentity.generate());
                links.add(link(changeRef, TraceabilityRelationType.LINKS_TO_CODE, reference, evidence));
                brokenReferences.add(reference.identity());
            }
        }
        links.add(link(
                ref(TraceabilityEntityKind.REQUIREMENT, DomainIdentity.generate()),
                TraceabilityRelationType.LINKS_TO_CODE,
                ref(TraceabilityEntityKind.EXTERNAL_REFERENCE, DomainIdentity.generate()),
                evidence));

        return new QualityReportPopulation(
                KnowledgeSnapshotId.generate(), projectId, SpecificationVersionId.generate(), evidence, specification,
                requirements, changes, tasks, decisions, links, orphanRequirements, uncoveredTasks,
                changesWithoutCurrentRequirement, untracedDecisions, brokenReferences);
    }

    void seed(
            SpecificationKnowledgeStore core,
            VersionedRequirementStore versions,
            SnapshotBusinessContentStore content,
            TraceabilityStore traceability) {
        core.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-cost"), new ProviderId("openspec")));
        versions.putSpecificationVersion(new SpecificationVersion(
                versionId, projectId, Optional.of(1L), Optional.of("provider-v1"), Optional.of("revision-1"), T0,
                Optional.empty()));
        core.putSnapshot(new KnowledgeSnapshotMetadata(
                snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY, Optional.of("revision-1"), T0));
        versions.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshotId, versionId));
        for (Requirement requirement : requirements) {
            versions.putRequirementVersion(new RequirementVersionRecord(
                    snapshotId,
                    new EntityVersion<>(
                            EntityVersionId.generate(), requirement.id().value(), versionId, TemporalState.CURRENT,
                            requirement)));
        }
        content.putSnapshotContent(new SnapshotBusinessContent(
                snapshotId, versionId, List.of(specification), List.of(), changes, List.of(), decisions, tasks,
                List.of(), List.of(evidence), 0, RequirementHistory.none()));
        traceability.putLinks(snapshotId, links);
        core.activateSnapshot(snapshotId, Optional.empty());
    }

    private static TraceabilityEntityRef ref(TraceabilityEntityKind kind, DomainIdentity identity) {
        return new TraceabilityEntityRef(kind, identity);
    }

    private static TraceabilityLink link(
            TraceabilityEntityRef source,
            TraceabilityRelationType relation,
            TraceabilityEntityRef target,
            Evidence evidence) {
        return new TraceabilityLink(
                TraceabilityLinkId.generate(), source, relation, target, TraceabilityLinkOrigin.DERIVED,
                TraceabilityResolutionState.RESOLVED, Optional.empty(), Set.of(evidence.id()), T0);
    }
}
