package com.morpheus.architecture;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.acceptance.AcceptanceCriterionId;
import com.morpheus.domain.acceptance.VerificationStatus;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintApplicability;
import com.morpheus.domain.constraint.ConstraintBlockingMode;
import com.morpheus.domain.constraint.ConstraintBlockingPolicy;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.constraint.ConstraintSatisfaction;
import com.morpheus.domain.constraint.ConstraintSeverity;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.evidence.SourceRange;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteVersionedRequirementStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnapshotBusinessContentPersistenceTest {
    private static final Instant T0 = Instant.parse("2026-07-23T14:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void memoryAndSqliteProduceSameCanonicalProjection() {
        Fixture fixture = fixture();

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, fixture);
        memoryContent.putSnapshotContent(fixture.content());
        SnapshotBusinessContent memoryResult = memoryContent.findSnapshotContent(fixture.snapshotId()).orElseThrow();

        Path database = tempDir.resolve("same-projection.db");
        SnapshotBusinessContent sqliteResult;
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            content.putSnapshotContent(fixture.content());
            sqliteResult = content.findSnapshotContent(fixture.snapshotId()).orElseThrow();
        }

        assertEquals(fixture.content(), memoryResult);
        assertEquals(memoryResult, sqliteResult);
        assertEquals(2, sqliteResult.acceptanceCriteria().size());
        assertEquals(
                List.of(VerificationStatus.NOT_VERIFIED, VerificationStatus.VERIFIED),
                sqliteResult.acceptanceCriteria().stream()
                        .map(AcceptanceCriterion::verificationStatus)
                        .sorted()
                        .toList());
    }

    @Test
    void ownershipAndBindingRulesAreEquivalentAcrossBackends() {
        Fixture fixture = fixture();
        ProjectSpecificationId foreignProject = ProjectSpecificationId.generate();
        SpecificationVersionId foreignVersion = SpecificationVersionId.generate();

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, fixture);
        memoryCore.putSpecificationVersion(specificationVersion(
                foreignVersion, fixture.projectId(), 2L, Optional.of(fixture.versionId())));
        verifyOwnershipFailures(memoryContent, fixture, foreignProject, foreignVersion);

        Path database = tempDir.resolve("ownership.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            versions.putSpecificationVersion(specificationVersion(
                    foreignVersion, fixture.projectId(), 2L, Optional.of(fixture.versionId())));
            verifyOwnershipFailures(content, fixture, foreignProject, foreignVersion);
        }
    }

    @Test
    void projectionRejectsDuplicateIdentitiesBrokenChangeLinksAndUnknownEvidence() {
        Fixture fixture = fixture();
        SnapshotBusinessContent content = fixture.content();

        IllegalArgumentException duplicateFailure = assertThrows(IllegalArgumentException.class, () -> new SnapshotBusinessContent(
                fixture.snapshotId(), fixture.versionId(),
                List.of(content.specifications().get(0), content.specifications().get(0)),
                content.scenarios(), content.changes(), content.constraints(), content.designDecisions(), content.tasks(),
                content.acceptanceCriteria(), content.evidence(), 0, RequirementHistory.none()));
        assertEquals("duplicate specifications identity: " + content.specifications().get(0).id(),
                duplicateFailure.getMessage());

        Constraint broken = Constraint.withUnknownSemantics(
                ConstraintId.generate(), ChangeId.generate(), "must remain auditable", content.constraints().get(0).provenance());
        IllegalArgumentException brokenChangeFailure = assertThrows(IllegalArgumentException.class, () -> new SnapshotBusinessContent(
                fixture.snapshotId(), fixture.versionId(), content.specifications(), content.scenarios(), content.changes(),
                List.of(broken), content.designDecisions(), content.tasks(), content.acceptanceCriteria(), content.evidence(), 0, RequirementHistory.none()));
        assertEquals("constraint references unknown change: " + broken.id(), brokenChangeFailure.getMessage());

        Specification unknownEvidence = new Specification(
                SpecificationId.generate(), fixture.projectId(), "unknown-evidence", "Unknown evidence", Optional.empty(),
                provenance(EvidenceId.generate(), "specs/unknown.md", "SPEC-UNKNOWN"));
        IllegalArgumentException unknownEvidenceFailure = assertThrows(IllegalArgumentException.class, () -> new SnapshotBusinessContent(
                fixture.snapshotId(), fixture.versionId(), List.of(unknownEvidence), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), content.evidence(), 0, RequirementHistory.none()));
        assertEquals("provenance references unknown evidence: " + unknownEvidence.provenance().evidenceId(),
                unknownEvidenceFailure.getMessage());

        AcceptanceCriterion brokenVerificationEvidence = new AcceptanceCriterion(
                AcceptanceCriterionId.generate(),
                Optional.of(fixture.requirementId()),
                Optional.empty(),
                "Broken evidence",
                "Verification proof must exist in the snapshot evidence set",
                VerificationStatus.VERIFIED,
                List.of(EvidenceId.generate()),
                content.acceptanceCriteria().getFirst().provenance());
        IllegalArgumentException brokenVerificationFailure = assertThrows(IllegalArgumentException.class, () -> new SnapshotBusinessContent(
                fixture.snapshotId(), fixture.versionId(), content.specifications(), content.scenarios(), content.changes(),
                content.constraints(), content.designDecisions(), content.tasks(), List.of(brokenVerificationEvidence), content.evidence(), 0, RequirementHistory.none()));
        assertEquals("provenance references unknown evidence: "
                + brokenVerificationEvidence.verificationEvidenceIds().getFirst(),
                brokenVerificationFailure.getMessage());
    }

    @Test
    void repeatedProjectionIsIdempotentAndMutationCollidesAcrossBackends() {
        Fixture fixture = fixture();

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, fixture);
        verifyIdempotenceAndCollision(memoryContent, fixture);

        Path database = tempDir.resolve("collision.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            verifyIdempotenceAndCollision(content, fixture);
        }
    }

    @Test
    void orderedListsScenarioRequirementAndVerificationEvidenceArePreserved() {
        Fixture fixture = fixture();
        Path database = tempDir.resolve("ordered.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            content.putSnapshotContent(fixture.content());
            SnapshotBusinessContent result = content.findSnapshotContent(fixture.snapshotId()).orElseThrow();

            Scenario scenario = result.scenarios().get(0);
            assertEquals(List.of("account exists", "invoice is open", "user is authenticated"), scenario.preconditions());
            assertEquals(Optional.of(fixture.requirementId()), scenario.requirementId());

            ChangeProposal change = result.changes().get(0);
            assertEquals(List.of("billing", "api"), change.scope());
            assertEquals(List.of("reporting", "mobile"), change.outOfScope());
            assertEquals(List.of("migration", "compatibility"), change.risks());

            AcceptanceCriterion verified = result.acceptanceCriteria().stream()
                    .filter(item -> item.verificationStatus() == VerificationStatus.VERIFIED)
                    .findFirst()
                    .orElseThrow();
            assertEquals(Optional.of(fixture.requirementId()), verified.requirementId());
            assertEquals(List.of(fixture.verificationEvidenceId()), verified.verificationEvidenceIds());
        }
    }

    @Test
    void sqliteReopenPreservesExactProjection() {
        Fixture fixture = fixture();
        Path database = tempDir.resolve("reopen-business-content.db");

        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            content.putSnapshotContent(fixture.content());
        }

        try (var reopened = new SqliteSnapshotBusinessContentStore(database)) {
            SnapshotBusinessContent reopenedContent = reopened.findSnapshotContent(fixture.snapshotId()).orElseThrow();
            assertEquals(fixture.content(), reopenedContent);
            assertEquals(2, reopenedContent.acceptanceCriteria().size());
            assertTrue(reopened.findSnapshotContent(KnowledgeSnapshotId.generate()).isEmpty());
        }
    }

    @Test
    void theCountOfTheArchivedChangesLeftOutIsReadBackAlikeFromMemoryAndFromAReopenedDatabase() {
        Fixture fixture = fixture();
        SnapshotBusinessContent truncated = leavingOut(3, fixture.content());

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, fixture);
        memoryContent.putSnapshotContent(truncated);
        verifyCount(memoryContent, fixture, truncated);

        Path database = tempDir.resolve("left-out.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            content.putSnapshotContent(truncated);
        }
        try (var reopened = new SqliteSnapshotBusinessContentStore(database)) {
            verifyCount(reopened, fixture, truncated);
        }
    }

    /**
     * The archived evidence each citing element holds alone goes; the one a current element of the same kind also cites,
     * the one nothing cites and the one a criterion without change cites stay.
     */
    @Test
    void theCurrentContentOfBothStoresIsTheWholeOneWithoutItsArchivedChanges() {
        Fixture fixture = fixture();
        ArchivedContent archived = new ArchivedContent(fixture.content());
        SnapshotBusinessContent whole = archived.content();
        SnapshotBusinessContent expected = whole.withoutArchivedChanges();
        assertEquals(archived.keptEvidence, expected.evidence().stream().map(Evidence::id).collect(Collectors.toSet()));
        assertEquals(1 + ArchivedContent.CITING_KINDS, expected.changes().size());

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, fixture);
        memoryContent.putSnapshotContent(whole);
        assertEquals(expected, memoryContent.findUnarchivedContent(fixture.snapshotId()).orElseThrow());

        Path database = tempDir.resolve("current-content.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            content.putSnapshotContent(whole);
            assertEquals(expected, content.findUnarchivedContent(fixture.snapshotId()).orElseThrow());
            assertEquals(whole, content.findSnapshotContent(fixture.snapshotId()).orElseThrow());
            assertEquals(Optional.empty(), content.findUnarchivedContent(KnowledgeSnapshotId.generate()));
        }
    }

    @Test
    void theEvidenceOfASnapshotIsReadByIdentityAlikeFromBothStores() {
        Fixture fixture = fixture();
        List<Evidence> evidence = new ArrayList<>(fixture.content().evidence());
        for (int index = 0; index < 450; index++) {
            evidence.add(new Evidence(EvidenceId.generate(), SourceLocator.file("specs/" + index + ".md"),
                    index % 2 == 0 ? Optional.empty() : Optional.of(new SourceRange(index, index + 1)), Optional.empty()));
        }
        SnapshotBusinessContent base = fixture.content();
        SnapshotBusinessContent stored = new SnapshotBusinessContent(
                base.snapshotId(), base.specificationVersionId(), base.specifications(), base.scenarios(), base.changes(),
                base.constraints(), base.designDecisions(), base.tasks(), base.acceptanceCriteria(), evidence, 0, RequirementHistory.none());

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, fixture);
        memoryContent.putSnapshotContent(stored);
        verifyEvidenceByIdentity(memoryContent, stored);

        Path database = tempDir.resolve("evidence.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, fixture);
            content.putSnapshotContent(stored);
            verifyEvidenceByIdentity(content, stored);
        }
    }

    private void verifyEvidenceByIdentity(SnapshotBusinessContentStore store, SnapshotBusinessContent stored) {
        KnowledgeSnapshotId snapshotId = stored.snapshotId();
        Set<EvidenceId> every = stored.evidence().stream().map(Evidence::id).collect(Collectors.toSet());
        Evidence one = stored.evidence().get(7);

        assertEquals(Optional.of(stored.evidence()), store.findEvidence(snapshotId, every));
        assertEquals(Optional.of(List.of(one)), store.findEvidence(snapshotId, Set.of(one.id(), EvidenceId.generate())));
        assertEquals(Optional.of(List.of()), store.findEvidence(snapshotId, Set.of(EvidenceId.generate())));
        assertEquals(Optional.of(List.of()), store.findEvidence(snapshotId, Set.of()));
        assertEquals(Optional.empty(), store.findEvidence(KnowledgeSnapshotId.generate(), every));
        assertEquals(Optional.empty(), store.findEvidence(KnowledgeSnapshotId.generate(), Set.of()));
    }

    /** What an archived change and a current one cite, once by each kind of citing element. */
    private static final class ArchivedContent {
        static final int CITING_KINDS = 7;

        private final SnapshotBusinessContent base;
        private final List<ChangeProposal> changes;
        private final List<Constraint> constraints;
        private final List<DesignDecision> decisions;
        private final List<ImplementationTask> tasks;
        private final List<AcceptanceCriterion> criteria;
        private final List<Evidence> evidence;
        private final Set<EvidenceId> keptEvidence = new HashSet<>();

        ArchivedContent(SnapshotBusinessContent base) {
            this.base = base;
            this.changes = new ArrayList<>(base.changes());
            this.constraints = new ArrayList<>(base.constraints());
            this.decisions = new ArrayList<>(base.designDecisions());
            this.tasks = new ArrayList<>(base.tasks());
            this.criteria = new ArrayList<>(base.acceptanceCriteria());
            this.evidence = new ArrayList<>(base.evidence());
            base.evidence().forEach(item -> keptEvidence.add(item.id()));
            keptEvidence.add(evidence("uncited"));
            for (int kind = 0; kind < CITING_KINDS; kind++) {
                EvidenceId shared = evidence("shared-" + kind);
                cite(kind, true, evidence("archived-" + kind));
                cite(kind, true, shared);
                cite(kind, false, shared);
                keptEvidence.add(shared);
            }
        }

        SnapshotBusinessContent content() {
            return new SnapshotBusinessContent(
                    base.snapshotId(), base.specificationVersionId(), base.specifications(), base.scenarios(), changes,
                    constraints, decisions, tasks, criteria, evidence, 2, RequirementHistory.none());
        }

        private EvidenceId evidence(String name) {
            Evidence item = new Evidence(
                    EvidenceId.generate(), SourceLocator.file(name + ".md"), Optional.empty(), Optional.empty());
            evidence.add(item);
            return item.id();
        }

        /** A change whose element of the given kind cites {@code cited}; the rest of it cites its own evidence. */
        private void cite(int kind, boolean archived, EvidenceId cited) {
            EvidenceId own = kind == 0 ? cited : evidence("own");
            if (!archived) {
                keptEvidence.add(own);
            }
            Provenance ofChange = provenance(own, "change.md", "CHANGE");
            Provenance ofCited = provenance(cited, "cited.md", "CITED");
            ChangeProposal change = new ChangeProposal(
                    ChangeId.generate(), base.changes().getFirst().projectId(), Optional.of("KIND-" + kind), "Change",
                    "Intent", List.of("scope"), List.of("out of scope"), List.of("risk"),
                    archived ? ChangeSourceFiling.archived(Optional.empty()) : ChangeSourceFiling.notArchived(), ofChange);
            changes.add(change);
            constraints.add(new Constraint(
                    ConstraintId.generate(), change.id(), "Constraint", ConstraintApplicability.APPLICABLE,
                    ConstraintSeverity.ERROR, ConstraintSatisfaction.UNKNOWN,
                    new ConstraintBlockingPolicy(
                            ConstraintBlockingMode.BLOCK_WHEN_VIOLATED, List.of(ChangeLifecycleState.SPECIFIED)),
                    kind == 1 ? List.of(cited) : List.of(own), kind == 2 ? ofCited : ofChange));
            decisions.add(new DesignDecision(
                    DesignDecisionId.generate(), change.id(), "Decision", "Because", kind == 3 ? ofCited : ofChange));
            tasks.add(new ImplementationTask(
                    TaskId.generate(), change.id(), Optional.empty(), "Task", false, kind == 4 ? ofCited : ofChange));
            criteria.add(new AcceptanceCriterion(
                    AcceptanceCriterionId.generate(), Optional.empty(), Optional.of(change.id()), "Criterion", "Condition",
                    VerificationStatus.VERIFIED, kind == 5 ? List.of(cited) : List.of(own),
                    kind == 6 ? ofCited : ofChange));
        }
    }

    private void verifyCount(SnapshotBusinessContentStore store, Fixture fixture, SnapshotBusinessContent truncated) {
        assertEquals(3, store.findArchivedChangesLeftOut(fixture.snapshotId()));
        assertEquals(truncated, store.findSnapshotContent(fixture.snapshotId()).orElseThrow());
        assertEquals(3, store.findUnarchivedContent(fixture.snapshotId()).orElseThrow().archivedChangesLeftOut());
        assertEquals(0, store.findArchivedChangesLeftOut(KnowledgeSnapshotId.generate()),
                "a snapshot without content lacks nothing");
        SnapshotBusinessContent otherCount = leavingOut(4, truncated);
        assertThrows(KnowledgeStoreException.class, () -> store.putSnapshotContent(otherCount),
                "the count is part of the immutable content");
    }

    private void verifyOwnershipFailures(
            SnapshotBusinessContentStore store,
            Fixture fixture,
            ProjectSpecificationId foreignProject,
            SpecificationVersionId foreignVersion) {
        SnapshotBusinessContent wrongVersion = copyWith(
                fixture.content(), fixture.snapshotId(), foreignVersion, fixture.content().specifications(), fixture.content().changes());
        assertThrows(KnowledgeStoreException.class, () -> store.putSnapshotContent(wrongVersion));

        Specification wrongSpecification = new Specification(
                SpecificationId.generate(), foreignProject, "foreign", "Foreign", Optional.empty(),
                fixture.content().specifications().get(0).provenance());
        SnapshotBusinessContent wrongProject = copyWith(
                fixture.content(), fixture.snapshotId(), fixture.versionId(), List.of(wrongSpecification), fixture.content().changes());
        assertThrows(KnowledgeStoreException.class, () -> store.putSnapshotContent(wrongProject));
    }

    private void verifyIdempotenceAndCollision(SnapshotBusinessContentStore store, Fixture fixture) {
        store.putSnapshotContent(fixture.content());
        store.putSnapshotContent(fixture.content());
        assertEquals(fixture.content(), store.findSnapshotContent(fixture.snapshotId()).orElseThrow());

        ChangeProposal changed = ChangeProposal.notArchived(
                fixture.content().changes().get(0).id(),
                fixture.projectId(),
                fixture.content().changes().get(0).key(),
                "Changed title",
                fixture.content().changes().get(0).intent(),
                fixture.content().changes().get(0).scope(),
                fixture.content().changes().get(0).outOfScope(),
                fixture.content().changes().get(0).risks(),
                fixture.content().changes().get(0).provenance());
        SnapshotBusinessContent collision = copyWith(
                fixture.content(), fixture.snapshotId(), fixture.versionId(), fixture.content().specifications(), List.of(changed));
        assertThrows(KnowledgeStoreException.class, () -> store.putSnapshotContent(collision));
    }

    private SnapshotBusinessContent copyWith(
            SnapshotBusinessContent base,
            KnowledgeSnapshotId snapshotId,
            SpecificationVersionId versionId,
            List<Specification> specifications,
            List<ChangeProposal> changes) {
        return new SnapshotBusinessContent(
                snapshotId,
                versionId,
                specifications,
                base.scenarios(),
                changes,
                base.constraints(),
                base.designDecisions(),
                base.tasks(),
                base.acceptanceCriteria(),
                base.evidence(),
                base.archivedChangesLeftOut(), RequirementHistory.none());
    }

    private SnapshotBusinessContent leavingOut(int archivedChanges, SnapshotBusinessContent base) {
        return new SnapshotBusinessContent(
                base.snapshotId(), base.specificationVersionId(), base.specifications(), base.scenarios(), base.changes(),
                base.constraints(), base.designDecisions(), base.tasks(), base.acceptanceCriteria(), base.evidence(),
                archivedChanges, RequirementHistory.none());
    }

    private void seed(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore versions,
            Fixture fixture) {
        snapshots.putProject(new ProjectStoreEntry(fixture.projectId(), SourceLocator.file("workspace"), new ProviderId("openspec")));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                fixture.snapshotId(),
                fixture.projectId(),
                Optional.empty(),
                KnowledgeSnapshotState.READY,
                Optional.of("revision-1"),
                T0));
        versions.putSpecificationVersion(specificationVersion(
                fixture.versionId(), fixture.projectId(), 1L, Optional.empty()));
        versions.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(fixture.snapshotId(), fixture.versionId()));
    }

    private SpecificationVersion specificationVersion(
            SpecificationVersionId id,
            ProjectSpecificationId projectId,
            long sequence,
            Optional<SpecificationVersionId> predecessor) {
        return new SpecificationVersion(
                id,
                projectId,
                Optional.of(sequence),
                Optional.of("provider-v1"),
                Optional.of("revision-" + sequence),
                T0.plusSeconds(sequence),
                predecessor);
    }

    private Fixture fixture() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        SpecificationVersionId versionId = SpecificationVersionId.generate();
        RequirementId requirementId = RequirementId.generate();
        Evidence evidence = new Evidence(
                EvidenceId.generate(),
                SourceLocator.file("specs/billing.md"),
                Optional.of(new SourceRange(10, 18)),
                Optional.of("sha256:billing"));
        Evidence verificationEvidence = new Evidence(
                EvidenceId.generate(),
                SourceLocator.file("tests/billing-retention.txt"),
                Optional.of(new SourceRange(1, 3)),
                Optional.of("sha256:billing-test"));
        Provenance provenance = provenance(evidence.id(), "specs/billing.md", "SOURCE-1");
        Specification specification = new Specification(
                SpecificationId.generate(), projectId, "billing", "Billing", Optional.of("Billing rules"), provenance);
        Scenario scenario = new Scenario(
                ScenarioId.generate(),
                Optional.of(requirementId),
                "Pay invoice",
                List.of("account exists", "invoice is open", "user is authenticated"),
                "user pays invoice",
                "invoice becomes paid",
                provenance);
        ChangeProposal change = ChangeProposal.notArchived(
                ChangeId.generate(),
                projectId,
                Optional.of("CHG-BILLING"),
                "Harden billing flow",
                "Make billing deterministic",
                List.of("billing", "api"),
                List.of("reporting", "mobile"),
                List.of("migration", "compatibility"),
                provenance);
        Constraint constraint = Constraint.withUnknownSemantics(
                ConstraintId.generate(), change.id(), "must preserve audit history", provenance);
        DesignDecision decision = new DesignDecision(
                DesignDecisionId.generate(), change.id(), "Use explicit state", "Persist explicit state transitions", provenance);
        ImplementationTask task = new ImplementationTask(
                TaskId.generate(), change.id(), Optional.of("TASK-BILLING"), "Implement billing state", false, provenance);
        AcceptanceCriterion verified = new AcceptanceCriterion(
                AcceptanceCriterionId.generate(),
                Optional.of(requirementId),
                Optional.empty(),
                "Retention period honored",
                "Invoices remain available for the configured legal period",
                VerificationStatus.VERIFIED,
                List.of(verificationEvidence.id()),
                provenance);
        AcceptanceCriterion notVerified = new AcceptanceCriterion(
                AcceptanceCriterionId.generate(),
                Optional.empty(),
                Optional.of(change.id()),
                "New flow is verified",
                "The hardened billing flow passes acceptance verification",
                VerificationStatus.NOT_VERIFIED,
                List.of(),
                provenance);

        SnapshotBusinessContent content = new SnapshotBusinessContent(
                snapshotId,
                versionId,
                List.of(specification),
                List.of(scenario),
                List.of(change),
                List.of(constraint),
                List.of(decision),
                List.of(task),
                List.of(verified, notVerified),
                List.of(evidence, verificationEvidence),
                0, RequirementHistory.none());
        return new Fixture(
                projectId,
                snapshotId,
                versionId,
                requirementId,
                verificationEvidence.id(),
                content);
    }

    private static Provenance provenance(EvidenceId evidenceId, String path, String externalId) {
        return new Provenance(
                new ProviderId("test-provider"),
                Optional.of("1"),
                SourceLocator.file(path),
                Optional.of(externalId),
                Optional.of("source-revision"),
                evidenceId);
    }

    private record Fixture(
            ProjectSpecificationId projectId,
            KnowledgeSnapshotId snapshotId,
            SpecificationVersionId versionId,
            RequirementId requirementId,
            EvidenceId verificationEvidenceId,
            SnapshotBusinessContent content) {
    }
}
