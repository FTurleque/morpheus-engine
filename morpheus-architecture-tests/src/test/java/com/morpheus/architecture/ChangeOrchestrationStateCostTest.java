package com.morpheus.architecture;

import com.morpheus.application.orchestration.ChangeLifecycleObservation;
import com.morpheus.application.orchestration.ChangeOrchestrationState;
import com.morpheus.application.orchestration.ChangeOrchestrationStateService;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RequirementPage;
import com.morpheus.application.store.RequirementPageCriteria;
import com.morpheus.application.store.RequirementPageOrder;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintId;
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
import com.morpheus.store.memory.MemoryExternalReferenceStore;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemoryTraceabilityStore;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The orchestration state of one change costs the reads of that change, not those of its snapshot (AUD-PRF-21): the
 * business content is read once, the current requirements are listed once and only the requested change is assessed,
 * whatever the number of changes beside it and the number of target states evaluated. The proof is a count over the
 * content, requirement and traceability ports, so it needs neither a clock nor SQLite.
 *
 * <p>Rule broken once to prove it holds: putting the completeness report of the whole snapshot back in front of each
 * evaluated transition (a call of {@code assessSnapshot} in the loop of {@code transitionEvaluations}) turns
 * {@link #moreChangesInTheSnapshotCostNoMoreReads} and {@link #everyTransitionIsEvaluatedOnOneContentRead} red,
 * each naming the counts it compared; the call was then reverted.</p>
 */
class ChangeOrchestrationStateCostTest {
    private static final Instant T0 = Instant.parse("2026-12-17T08:00:00Z");
    private static final int OTHER_CHANGES = 24;
    private static final ChangeLifecycleObservation PROPOSED =
            ChangeLifecycleObservation.callerSupplied(ChangeLifecycleState.PROPOSED, Optional.empty());
    private static final int TARGET_STATES = ChangeLifecycleState.values().length - 1;

    private final Target target = Target.build();

    @Test
    void moreChangesInTheSnapshotCostNoMoreReads() {
        Built alone = build(0);
        Built crowded = build(OTHER_CHANGES);

        ChangeOrchestrationState aloneState = alone.state();
        ChangeOrchestrationState crowdedState = crowded.state();

        assertFalse(aloneState.persisted());
        assertFalse(crowdedState.persisted());
        assertEquals(TARGET_STATES, aloneState.transitionEvaluations().size(), "every other state is evaluated");
        assertEquals(alone.counts(), crowded.counts(),
                "the reads of one orchestration state must not grow with the changes of the snapshot: "
                        + alone.counts() + " with the change alone, " + crowded.counts() + " beside "
                        + OTHER_CHANGES + " others");
    }

    @Test
    void everyTransitionIsEvaluatedOnOneContentRead() {
        Built built = build(OTHER_CHANGES);

        ChangeOrchestrationState state = built.state();

        assertEquals(TARGET_STATES, state.transitionEvaluations().size(), "every other state is evaluated");
        assertEquals(1, built.counts().contentReads(),
                "the business content must be read once for " + TARGET_STATES + " evaluated transitions: "
                        + built.counts());
        assertEquals(1, built.counts().requirementReads(),
                "the current requirements must be listed once for " + TARGET_STATES + " evaluated transitions: "
                        + built.counts());
    }

    @Test
    void theStateOfAChangeDoesNotDependOnItsNeighbours() {
        ChangeOrchestrationState alone = build(0).state();
        ChangeOrchestrationState crowded = build(OTHER_CHANGES).state();

        assertEquals(alone.change(), crowded.change());
        assertEquals(alone.lifecycle(), crowded.lifecycle());
        assertEquals(alone.observableFacts(), crowded.observableFacts());
        assertEquals(alone.missingArtifacts(), crowded.missingArtifacts());
        assertEquals(alone.unavailableFacts(), crowded.unavailableFacts());
        assertEquals(alone.acceptanceCriteria(), crowded.acceptanceCriteria());
        assertEquals(alone.applicableConstraints(), crowded.applicableConstraints());
        assertEquals(alone.blockingConstraints(), crowded.blockingConstraints());
        assertEquals(alone.unresolvedLinks(), crowded.unresolvedLinks());
        assertEquals(withoutSnapshotIdentity(alone), withoutSnapshotIdentity(crowded),
                "the findings of a change differ between the snapshots by the snapshot they name and nothing else");
        assertEquals(alone.nextAllowedTransitions(), crowded.nextAllowedTransitions());
        assertEquals(alone.transitionEvaluations(), crowded.transitionEvaluations());
        assertEquals(alone.persisted(), crowded.persisted());
        assertFalse(alone.unresolvedLinks().isEmpty(), "the equality is proven on a change that has links");
        assertFalse(alone.applicableConstraints().isEmpty(), "the equality is proven on a change that has constraints");
    }

    @Test
    void aChangeAbsentFromTheSnapshotIsRefusedBeforeAnyTransitionIsEvaluated() {
        Built built = build(OTHER_CHANGES);

        ChangeId absent = ChangeId.generate();
        ProjectEntityNotFoundException refusal = assertThrows(ProjectEntityNotFoundException.class,
                () -> built.service().active(built.projectId(), absent, PROPOSED));

        assertEquals("change not found: " + absent, refusal.getMessage());
        assertEquals(0, built.counts().requirementReads(),
                "no transition is evaluated for a change the snapshot does not hold: " + built.counts());
    }

    private static List<List<Object>> withoutSnapshotIdentity(ChangeOrchestrationState state) {
        String snapshotId = state.snapshot().id();
        return state.qualityFindings().stream()
                .map(finding -> List.<Object>of(
                        finding.code(),
                        finding.severity(),
                        finding.evidenceKind(),
                        finding.message(),
                        finding.details().entrySet().stream()
                                .map(entry -> entry.getKey() + "=" + entry.getValue().replace(snapshotId, "<snapshot>"))
                                .sorted()
                                .toList(),
                        finding.confidence(),
                        finding.evidenceIds()))
                .toList();
    }

    private Built build(int otherChanges) {
        var core = new MemorySpecificationKnowledgeStore();
        var memoryContent = new MemorySnapshotBusinessContentStore(core, core);
        var memoryTraceability = new MemoryTraceabilityStore(core);
        var externalReferences = new MemoryExternalReferenceStore(core);
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        SpecificationVersionId versionId = SpecificationVersionId.generate();
        SpecificationId specificationId = SpecificationId.generate();
        EvidenceId evidenceId = target.evidenceId();
        Provenance provenance = new Provenance(
                new ProviderId("prf-21-test"), Optional.of("1"), SourceLocator.file("specs/core.md"),
                Optional.of("PRF-21"), Optional.of("revision-1"), evidenceId);

        core.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-prf-21"), new ProviderId("openspec")));
        core.putSpecificationVersion(new SpecificationVersion(
                versionId, projectId, Optional.of(1L), Optional.of("provider-v1"), Optional.of("revision-1"), T0,
                Optional.empty()));
        core.putSnapshot(new KnowledgeSnapshotMetadata(
                snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY, Optional.of("revision-1"), T0));
        core.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshotId, versionId));

        List<ChangeProposal> changes = new ArrayList<>();
        List<ImplementationTask> tasks = new ArrayList<>();
        ChangeProposal requested = ChangeProposal.notArchived(
                target.changeId(), projectId, Optional.of("CHG-PRF-21"), "Requested change", "Read its state",
                List.of("requirements"), List.of(), List.of(), provenance);
        changes.add(requested);
        tasks.add(new ImplementationTask(
                target.taskId(), requested.id(), Optional.of("TASK-PRF-21"), "Count the reads", false, provenance));
        requirement(core, snapshotId, versionId, specificationId, target.requirementId(), provenance);
        memoryTraceability.putLink(snapshotId, link(
                target.affectsLinkId(), requested.id(), TraceabilityRelationType.AFFECTS,
                target.requirementId().value(), TraceabilityResolutionState.RESOLVED, evidenceId));
        memoryTraceability.putLink(snapshotId, link(
                target.unresolvedLinkId(), requested.id(), TraceabilityRelationType.LINKS_TO_TEST,
                target.unresolvedTarget(), TraceabilityResolutionState.UNRESOLVED, evidenceId));

        for (int index = 0; index < otherChanges; index++) {
            ChangeProposal other = ChangeProposal.notArchived(
                    ChangeId.generate(), projectId, Optional.of("CHG-OTHER-" + index), "Other change " + index,
                    "Another change of the snapshot", List.of("requirements"), List.of(), List.of(), provenance);
            changes.add(other);
            RequirementId otherRequirement = RequirementId.generate();
            requirement(core, snapshotId, versionId, specificationId, otherRequirement, provenance);
            memoryTraceability.putLink(snapshotId, link(
                    TraceabilityLinkId.generate(), other.id(), TraceabilityRelationType.AFFECTS,
                    otherRequirement.value(), TraceabilityResolutionState.RESOLVED, evidenceId));
            memoryTraceability.putLink(snapshotId, link(
                    TraceabilityLinkId.generate(), other.id(), TraceabilityRelationType.LINKS_TO_TEST,
                    DomainIdentity.generate(), TraceabilityResolutionState.UNRESOLVED, evidenceId));
        }

        Constraint constraint = Constraint.withUnknownSemantics(
                target.constraintId(), requested.id(), "Preserve auditability", provenance);
        memoryContent.putSnapshotContent(new SnapshotBusinessContent(
                snapshotId, versionId,
                List.of(new Specification(specificationId, projectId, "prf-21", "PRF-21", Optional.empty(), provenance)),
                List.of(), changes, List.of(constraint), List.of(), tasks, List.of(),
                List.of(new Evidence(evidenceId, SourceLocator.file("specs/core.md"), Optional.empty(),
                        Optional.of("sha256:prf-21"))),
                        0, RequirementHistory.none()));
        core.activateSnapshot(snapshotId, Optional.empty());

        var content = new CountingContentStore(memoryContent);
        var requirements = new CountingRequirementStore(core);
        var traceability = new CountingTraceabilityStore(memoryTraceability);
        var service = new ChangeOrchestrationStateService(core, content, requirements, traceability, externalReferences);
        return new Built(projectId, service, content, requirements, traceability, target.changeId());
    }

    private void requirement(
            MemorySpecificationKnowledgeStore core,
            KnowledgeSnapshotId snapshotId,
            SpecificationVersionId versionId,
            SpecificationId specificationId,
            RequirementId requirementId,
            Provenance provenance) {
        Requirement requirement = new Requirement(
                requirementId, specificationId, Optional.of("REQ-" + requirementId), "Requirement",
                "Requirement statement", provenance);
        core.putRequirementVersion(new RequirementVersionRecord(
                snapshotId,
                new EntityVersion<>(
                        EntityVersionId.generate(), requirementId.value(), versionId, TemporalState.CURRENT,
                        requirement)));
    }

    private TraceabilityLink link(
            TraceabilityLinkId id,
            ChangeId changeId,
            TraceabilityRelationType relation,
            DomainIdentity targetIdentity,
            TraceabilityResolutionState resolution,
            EvidenceId evidenceId) {
        return new TraceabilityLink(
                id,
                new TraceabilityEntityRef(TraceabilityEntityKind.CHANGE, changeId.value()),
                relation,
                new TraceabilityEntityRef(
                        relation == TraceabilityRelationType.AFFECTS
                                ? TraceabilityEntityKind.REQUIREMENT
                                : TraceabilityEntityKind.EXTERNAL_REFERENCE,
                        targetIdentity),
                TraceabilityLinkOrigin.EXPLICIT,
                resolution,
                Optional.empty(),
                Set.of(evidenceId),
                T0);
    }

    /** What the requested change holds, written once and put in every snapshot, so that two states can be equal. */
    private record Target(
            ChangeId changeId,
            EvidenceId evidenceId,
            TaskId taskId,
            ConstraintId constraintId,
            RequirementId requirementId,
            TraceabilityLinkId affectsLinkId,
            TraceabilityLinkId unresolvedLinkId,
            DomainIdentity unresolvedTarget) {
        static Target build() {
            return new Target(
                    ChangeId.generate(), EvidenceId.generate(), TaskId.generate(), ConstraintId.generate(), RequirementId.generate(),
                    TraceabilityLinkId.generate(), TraceabilityLinkId.generate(), DomainIdentity.generate());
        }
    }

    private record Counts(int contentReads, int requirementReads, int traceabilityReads) {
        @Override
        public String toString() {
            return "content=" + contentReads + ", requirements=" + requirementReads
                    + ", traceability=" + traceabilityReads;
        }
    }

    private record Built(
            ProjectSpecificationId projectId,
            ChangeOrchestrationStateService service,
            CountingContentStore content,
            CountingRequirementStore requirements,
            CountingTraceabilityStore traceability,
            ChangeId changeId) {
        ChangeOrchestrationState state() {
            return service.active(projectId, changeId, PROPOSED).orElseThrow();
        }

        Counts counts() {
            return new Counts(content.reads.get(), requirements.reads.get(), traceability.reads.get());
        }
    }

    private static final class CountingContentStore implements SnapshotBusinessContentStore {
        private final SnapshotBusinessContentStore delegate;
        private final AtomicInteger reads = new AtomicInteger();

        private CountingContentStore(SnapshotBusinessContentStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public void putSnapshotContent(SnapshotBusinessContent content) {
            delegate.putSnapshotContent(content);
        }

        @Override
        public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.findSnapshotContent(snapshotId);
        }
    }

    private static final class CountingRequirementStore implements VersionedRequirementStore {
        private final VersionedRequirementStore delegate;
        private final AtomicInteger reads = new AtomicInteger();

        private CountingRequirementStore(VersionedRequirementStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public void putSpecificationVersion(SpecificationVersion version) {
            delegate.putSpecificationVersion(version);
        }

        @Override
        public Optional<SpecificationVersion> findSpecificationVersion(SpecificationVersionId versionId) {
            return delegate.findSpecificationVersion(versionId);
        }

        @Override
        public void bindSnapshotVersion(SnapshotSpecificationVersionBinding binding) {
            delegate.bindSnapshotVersion(binding);
        }

        @Override
        public Optional<SnapshotSpecificationVersionBinding> findSnapshotVersion(KnowledgeSnapshotId snapshotId) {
            return delegate.findSnapshotVersion(snapshotId);
        }

        @Override
        public void putRequirementVersion(RequirementVersionRecord record) {
            delegate.putRequirementVersion(record);
        }

        @Override
        public Optional<RequirementVersionRecord> findRequirementVersion(EntityVersionId entityVersionId) {
            reads.incrementAndGet();
            return delegate.findRequirementVersion(entityVersionId);
        }

        @Override
        public List<RequirementVersionRecord> listRequirementVersions(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.listRequirementVersions(snapshotId);
        }

        @Override
        public List<RequirementVersionRecord> listCurrentRequirementVersions(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.listCurrentRequirementVersions(snapshotId);
        }

        @Override
        public List<RequirementVersionRecord> listCurrentRequirementVersions(
                KnowledgeSnapshotId snapshotId, int limit) {
            reads.incrementAndGet();
            return delegate.listCurrentRequirementVersions(snapshotId, limit);
        }

        @Override
        public RequirementPage pageCurrentRequirementVersions(
                KnowledgeSnapshotId snapshotId,
                RequirementPageCriteria criteria,
                RequirementPageOrder order,
                int offset,
                int limit) {
            reads.incrementAndGet();
            return delegate.pageCurrentRequirementVersions(snapshotId, criteria, order, offset, limit);
        }

        @Override
        public int countCurrentRequirementVersions(KnowledgeSnapshotId snapshotId) {
            reads.incrementAndGet();
            return delegate.countCurrentRequirementVersions(snapshotId);
        }

        @Override
        public Optional<RequirementVersionRecord> currentRequirement(
                KnowledgeSnapshotId snapshotId, DomainIdentity entityIdentity) {
            reads.incrementAndGet();
            return delegate.currentRequirement(snapshotId, entityIdentity);
        }
    }

    private static final class CountingTraceabilityStore implements TraceabilityStore {
        private final TraceabilityStore delegate;
        private final AtomicInteger reads = new AtomicInteger();

        private CountingTraceabilityStore(TraceabilityStore delegate) {
            this.delegate = delegate;
        }

        @Override
        public SortedSet<DomainIdentity> identitiesWithAnyLink(KnowledgeSnapshotId snapshotId, TraceabilityEntityKind kind) {
            reads.incrementAndGet();
            return delegate.identitiesWithAnyLink(snapshotId, kind);
        }

        @Override
        public List<TraceabilityLink> linksBetweenKinds(
                KnowledgeSnapshotId snapshotId,
                Set<TraceabilityEntityKind> sourceKinds,
                Set<TraceabilityRelationType> relationTypes,
                Set<TraceabilityEntityKind> targetKinds) {
            reads.incrementAndGet();
            return delegate.linksBetweenKinds(snapshotId, sourceKinds, relationTypes, targetKinds);
        }

        @Override
        public void putLink(KnowledgeSnapshotId snapshotId, TraceabilityLink link) {
            delegate.putLink(snapshotId, link);
        }

        @Override
        public void putLinks(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> links) {
            delegate.putLinks(snapshotId, links);
        }

        @Override
        public Optional<TraceabilityLink> findLink(KnowledgeSnapshotId snapshotId, TraceabilityLinkId linkId) {
            reads.incrementAndGet();
            return delegate.findLink(snapshotId, linkId);
        }

        @Override
        public List<TraceabilityLink> outgoing(
                KnowledgeSnapshotId snapshotId, TraceabilityEntityRef source, Set<TraceabilityRelationType> types) {
            reads.incrementAndGet();
            return delegate.outgoing(snapshotId, source, types);
        }

        @Override
        public List<TraceabilityLink> incoming(
                KnowledgeSnapshotId snapshotId, TraceabilityEntityRef target, Set<TraceabilityRelationType> types) {
            reads.incrementAndGet();
            return delegate.incoming(snapshotId, target, types);
        }
    }
}
