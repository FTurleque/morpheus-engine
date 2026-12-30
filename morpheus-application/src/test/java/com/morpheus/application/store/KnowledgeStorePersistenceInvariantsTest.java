package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The rules a knowledge write obeys whatever the storage: both stores ask the types and the ports, none writes them. */
class KnowledgeStorePersistenceInvariantsTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final ProjectSpecificationId project = ProjectSpecificationId.generate();
    private final ProjectSpecificationId otherProject = ProjectSpecificationId.generate();

    @Test
    void aSnapshotIsStoredBuildingNeverPublished() {
        assertDoesNotThrow(() -> SpecificationKnowledgeStore.requireStorableSnapshot(
                snapshot(project, KnowledgeSnapshotState.READY, Optional.empty())));
        for (KnowledgeSnapshotState published : List.of(KnowledgeSnapshotState.ACTIVE, KnowledgeSnapshotState.RETIRED)) {
            KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                    () -> SpecificationKnowledgeStore.requireStorableSnapshot(
                            snapshot(project, published, Optional.empty())));
            assertEquals("ACTIVE/RETIRED snapshots must be produced by activation lifecycle", refusal.getMessage());
        }
    }

    @Test
    void aTransitionNeverTargetsAPublishedState() {
        assertDoesNotThrow(() -> SpecificationKnowledgeStore.requireTransitionTarget(KnowledgeSnapshotState.READY));
        for (KnowledgeSnapshotState published : List.of(KnowledgeSnapshotState.ACTIVE, KnowledgeSnapshotState.RETIRED)) {
            SnapshotConflictException refusal = assertThrows(SnapshotConflictException.class,
                    () -> SpecificationKnowledgeStore.requireTransitionTarget(published));
            assertEquals("ACTIVE/RETIRED states are owned by snapshot activation", refusal.getMessage());
        }
    }

    @Test
    void onlyAReadySnapshotCanBeActivated() {
        KnowledgeSnapshotMetadata ready = snapshot(project, KnowledgeSnapshotState.READY, Optional.empty());
        KnowledgeSnapshotMetadata building = snapshot(project, KnowledgeSnapshotState.BUILDING, Optional.empty());

        assertDoesNotThrow(() -> SpecificationKnowledgeStore.requireReadyToActivate(ready));
        SnapshotConflictException refusal = assertThrows(SnapshotConflictException.class,
                () -> SpecificationKnowledgeStore.requireReadyToActivate(building));
        assertEquals("only READY snapshots can be activated: " + building.id(), refusal.getMessage());
    }

    @Test
    void aSnapshotPredecessorMustBelongToTheSameProject() {
        KnowledgeSnapshotMetadata predecessor = snapshot(project, KnowledgeSnapshotState.READY, Optional.empty());
        KnowledgeSnapshotMetadata next = snapshot(project, KnowledgeSnapshotState.BUILDING, Optional.of(predecessor.id()));
        KnowledgeSnapshotMetadata foreign = snapshot(otherProject, KnowledgeSnapshotState.READY, Optional.empty());

        assertDoesNotThrow(() -> SpecificationKnowledgeStore.requirePredecessorInSameProject(next, predecessor));
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> SpecificationKnowledgeStore.requirePredecessorInSameProject(next, foreign));
        assertEquals("snapshot predecessor belongs to another project", refusal.getMessage());
    }

    @Test
    void aSpecificationVersionPredecessorMustBelongToTheSameProject() {
        SpecificationVersion predecessor = version(project, Optional.empty());
        SpecificationVersion next = version(project, Optional.of(predecessor.id()));

        assertDoesNotThrow(() -> VersionedRequirementStore.requirePredecessorInSameProject(next, predecessor));
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> VersionedRequirementStore.requirePredecessorInSameProject(next, version(otherProject, Optional.empty())));
        assertEquals("specification version predecessor belongs to another project", refusal.getMessage());
    }

    @Test
    void aSnapshotIsBoundOnlyToAVersionOfItsOwnProject() {
        assertDoesNotThrow(() -> VersionedRequirementStore.requireSnapshotAndVersionInSameProject(
                project, version(project, Optional.empty())));
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> VersionedRequirementStore.requireSnapshotAndVersionInSameProject(
                        project, version(otherProject, Optional.empty())));
        assertEquals("snapshot and specification version belong to different projects", refusal.getMessage());
    }

    @Test
    void aRequirementVersionMustBelongToTheVersionTheSnapshotIsBoundTo() {
        SpecificationVersionId bound = SpecificationVersionId.generate();
        SnapshotSpecificationVersionBinding binding =
                new SnapshotSpecificationVersionBinding(KnowledgeSnapshotId.generate(), bound);

        assertDoesNotThrow(() -> binding.requireRequirementVersionOfBoundVersion(bound));
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> binding.requireRequirementVersionOfBoundVersion(SpecificationVersionId.generate()));
        assertEquals("requirement version does not match snapshot specification version", refusal.getMessage());
    }

    @Test
    void businessContentMustBelongToTheVersionTheSnapshotIsBoundTo() {
        SpecificationVersionId bound = SpecificationVersionId.generate();
        SnapshotBusinessContent content = content(bound, List.of(), List.of(), List.of());

        assertDoesNotThrow(() -> content.requireBoundTo(bound));
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> content.requireBoundTo(SpecificationVersionId.generate()));
        assertEquals("business content does not match snapshot specification version", refusal.getMessage());
    }

    @Test
    void businessContentMustBelongToTheProjectOfItsSnapshot() {
        Evidence evidence = evidence();
        Provenance provenance = provenance(evidence);
        Specification own = specification(project, provenance);
        Specification foreignSpecification = specification(otherProject, provenance);
        ChangeProposal foreignChange = change(otherProject, provenance);
        SpecificationVersionId bound = SpecificationVersionId.generate();

        assertDoesNotThrow(() -> content(bound, List.of(own), List.of(change(project, provenance)), List.of(evidence))
                .requireOwnedBy(project));
        assertEquals("specification belongs to another project: " + foreignSpecification.id(),
                assertThrows(KnowledgeStoreException.class, () -> content(
                        bound, List.of(own, foreignSpecification), List.of(), List.of(evidence))
                        .requireOwnedBy(project)).getMessage());
        assertEquals("change belongs to another project: " + foreignChange.id(),
                assertThrows(KnowledgeStoreException.class, () -> content(
                        bound, List.of(own), List.of(foreignChange), List.of(evidence))
                        .requireOwnedBy(project)).getMessage());
    }

    private KnowledgeSnapshotMetadata snapshot(
            ProjectSpecificationId owner,
            KnowledgeSnapshotState state,
            Optional<KnowledgeSnapshotId> predecessor) {
        return new KnowledgeSnapshotMetadata(
                KnowledgeSnapshotId.generate(), owner, predecessor, state, Optional.empty(), NOW);
    }

    private SpecificationVersion version(ProjectSpecificationId owner, Optional<SpecificationVersionId> predecessor) {
        return new SpecificationVersion(
                SpecificationVersionId.generate(), owner, Optional.empty(), Optional.empty(), Optional.empty(), NOW,
                predecessor);
    }

    private SnapshotBusinessContent content(
            SpecificationVersionId bound,
            List<Specification> specifications,
            List<ChangeProposal> changes,
            List<Evidence> evidence) {
        return new SnapshotBusinessContent(
                KnowledgeSnapshotId.generate(), bound, specifications, List.of(), changes, List.of(), List.of(),
                List.of(), List.of(), evidence, 0, RequirementHistory.none());
    }

    private Evidence evidence() {
        return new Evidence(EvidenceId.generate(), SourceLocator.file("specs/a.md"), Optional.empty(), Optional.empty());
    }

    private Provenance provenance(Evidence evidence) {
        return new Provenance(new ProviderId("openspec"), Optional.of("1"), SourceLocator.file("specs/a.md"),
                Optional.of("A-1"), Optional.of("rev"), evidence.id());
    }

    private Specification specification(ProjectSpecificationId owner, Provenance provenance) {
        return new Specification(
                SpecificationId.generate(), owner, "spec-" + owner, "Specification", Optional.empty(), provenance);
    }

    private ChangeProposal change(ProjectSpecificationId owner, Provenance provenance) {
        return ChangeProposal.notArchived(ChangeId.generate(), owner, Optional.of("C-1"), "Change", "Intent",
                List.of(), List.of(), List.of(), provenance);
    }
}
