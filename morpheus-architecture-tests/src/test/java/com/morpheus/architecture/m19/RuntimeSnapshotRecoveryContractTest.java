package com.morpheus.architecture.m19;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.snapshot.RuntimeSnapshotRecovery;
import com.morpheus.application.snapshot.SnapshotLifecycleService;
import com.morpheus.application.snapshot.SnapshotRecoveryPolicy;
import com.morpheus.application.snapshot.SnapshotRecoveryService;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RuntimeSnapshotRecoveryContractTest {

    @Test
    void recoversStaleTechnicalCandidatesAcrossProjectsInDeterministicProjectOrder() {
        MemorySpecificationKnowledgeStore store = new MemorySpecificationKnowledgeStore();
        ProjectSpecificationId projectA = new ProjectSpecificationId(
                M19LargeFixtureSupport.deterministicIdentity(1960, 1));
        ProjectSpecificationId projectB = new ProjectSpecificationId(
                M19LargeFixtureSupport.deterministicIdentity(1960, 2));
        store.putProject(new ProjectStoreEntry(projectB, SourceLocator.file("m19/recovery-b"), new ProviderId("openspec")));
        store.putProject(new ProjectStoreEntry(projectA, SourceLocator.file("m19/recovery-a"), new ProviderId("openspec")));

        Instant now = Instant.parse("2026-07-26T21:00:00Z");
        KnowledgeSnapshotMetadata staleA = building(projectA, now.minus(Duration.ofMinutes(30)));
        KnowledgeSnapshotMetadata staleB = building(projectB, now.minus(Duration.ofMinutes(20)));
        KnowledgeSnapshotMetadata freshB = building(projectB, now.minus(Duration.ofMinutes(2)));
        store.putSnapshot(staleA);
        store.putSnapshot(staleB);
        store.putSnapshot(freshB);

        SnapshotRecoveryPolicy policy = new SnapshotRecoveryPolicy(Duration.ofMinutes(10));
        RuntimeSnapshotRecovery runtime = new RuntimeSnapshotRecovery(
                store,
                new SnapshotRecoveryService(store, OperationalRecorder.noop()),
                policy);

        var reports = runtime.recoverAll(now);

        assertEquals(List.of(projectA, projectB), List.copyOf(reports.keySet()));
        assertEquals(List.of(staleA.id()), reports.get(projectA).recoveredCandidates());
        assertEquals(List.of(staleB.id()), reports.get(projectB).recoveredCandidates());
        assertEquals(KnowledgeSnapshotState.FAILED, store.findSnapshot(staleA.id()).orElseThrow().state());
        assertEquals(KnowledgeSnapshotState.FAILED, store.findSnapshot(staleB.id()).orElseThrow().state());
        assertEquals(KnowledgeSnapshotState.BUILDING, store.findSnapshot(freshB.id()).orElseThrow().state());
    }

    @Test
    void aProjectWithoutAnUnfinishedSnapshotIsReportedAsRecoveringNothing() {
        MemorySpecificationKnowledgeStore store = new MemorySpecificationKnowledgeStore();
        ProjectSpecificationId project = new ProjectSpecificationId(
                M19LargeFixtureSupport.deterministicIdentity(1960, 3));
        store.putProject(new ProjectStoreEntry(project, SourceLocator.file("m19/recovery-published"), new ProviderId("openspec")));
        Instant now = Instant.parse("2026-07-26T21:00:00Z");
        SnapshotLifecycleService lifecycle = new SnapshotLifecycleService(store);
        KnowledgeSnapshotMetadata retired = published(lifecycle, store, project, Optional.empty(), now.minus(Duration.ofHours(3)));
        KnowledgeSnapshotMetadata active = published(
                lifecycle, store, project, Optional.of(retired.id()), now.minus(Duration.ofHours(2)));

        var reports = new RuntimeSnapshotRecovery(
                store,
                new SnapshotRecoveryService(store, OperationalRecorder.noop()),
                new SnapshotRecoveryPolicy(Duration.ofMinutes(10))).recoverAll(now);

        assertEquals(List.of(project), List.copyOf(reports.keySet()));
        assertEquals(List.of(), reports.get(project).recoveredCandidates());
        assertEquals(List.of(), reports.get(project).racedCandidates());
        assertEquals(KnowledgeSnapshotState.RETIRED, store.findSnapshot(retired.id()).orElseThrow().state());
        assertEquals(active.id(), store.activeSnapshot(project).orElseThrow().id());
    }

    private KnowledgeSnapshotMetadata published(
            SnapshotLifecycleService lifecycle,
            MemorySpecificationKnowledgeStore store,
            ProjectSpecificationId projectId,
            Optional<KnowledgeSnapshotId> predecessor,
            Instant createdAt) {
        KnowledgeSnapshotMetadata candidate = new KnowledgeSnapshotMetadata(
                KnowledgeSnapshotId.generate(),
                projectId,
                predecessor,
                KnowledgeSnapshotState.BUILDING,
                Optional.empty(),
                createdAt);
        lifecycle.registerBuilding(candidate);
        store.transitionSnapshotState(candidate.id(), KnowledgeSnapshotState.BUILDING, KnowledgeSnapshotState.VALIDATING);
        store.transitionSnapshotState(candidate.id(), KnowledgeSnapshotState.VALIDATING, KnowledgeSnapshotState.READY);
        return lifecycle.activate(candidate.id());
    }

    private KnowledgeSnapshotMetadata building(ProjectSpecificationId projectId, Instant createdAt) {
        return new KnowledgeSnapshotMetadata(
                KnowledgeSnapshotId.generate(),
                projectId,
                Optional.empty(),
                KnowledgeSnapshotState.BUILDING,
                Optional.empty(),
                createdAt);
    }
}
