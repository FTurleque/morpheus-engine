package com.morpheus.architecture;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.policy.PolicyEvaluation;
import com.morpheus.application.policy.PolicyIds;
import com.morpheus.application.policy.PolicyRule;
import com.morpheus.application.policy.PolicyScope;
import com.morpheus.application.query.BusinessContentQueryService;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.SnapshotPage;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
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
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteVersionedRequirementStore;
import com.morpheus.store.sqlite.runtime.SqliteOperationRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BusinessContentQueryBackendParityTest {
    private static final Instant T0 = Instant.parse("2026-07-23T16:15:00Z");

    @TempDir
    Path tempDir;

    @Test
    void memoryAndSqliteProduceExactlySameBoundedChangePage() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        SpecificationVersionId versionId = SpecificationVersionId.generate();
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("specs/changes.md"), Optional.empty(), Optional.of("sha256:changes"));
        Provenance provenance = new Provenance(
                new ProviderId("test-provider"),
                Optional.of("1"),
                evidence.source(),
                Optional.of("changes"),
                Optional.of("revision-1"),
                evidence.id());
        ChangeProposal first = change(projectId, provenance, "CHG-1", "First");
        ChangeProposal second = change(projectId, provenance, "CHG-2", "Second");
        ChangeProposal third = change(projectId, provenance, "CHG-3", "Third");
        SnapshotBusinessContent projection = new SnapshotBusinessContent(
                snapshotId,
                versionId,
                List.of(),
                List.of(),
                List.of(third, first, second),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(evidence),
                0, RequirementHistory.none());

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, memoryContent, projectId, snapshotId, versionId, projection);
        SnapshotPage<ChangeProposal> memoryPage = new BusinessContentQueryService(memoryCore, memoryContent)
                .listActiveChanges(projectId, false, new PageRequest(1, 1))
                .orElseThrow();

        Path database = tempDir.resolve("backend-parity.db");
        SnapshotPage<ChangeProposal> sqlitePage;
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, content, projectId, snapshotId, versionId, projection);
            sqlitePage = new BusinessContentQueryService(snapshots, content)
                    .listActiveChanges(projectId, false, new PageRequest(1, 1))
                    .orElseThrow();
        }

        assertEquals(memoryPage, sqlitePage);
        assertEquals(projection.changes().subList(1, 2), memoryPage.items());
        assertEquals(3, memoryPage.totalMatches());
        assertEquals(true, memoryPage.hasMore());
    }

    @Test
    void memoryAndSqliteKeepWhetherAndWhenTheSourceArchivedAChange() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        SpecificationVersionId versionId = SpecificationVersionId.generate();
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("specs/changes.md"), Optional.empty(), Optional.of("sha256:changes"));
        Provenance provenance = new Provenance(new ProviderId("test-provider"), Optional.empty(), evidence.source(),
                Optional.empty(), Optional.empty(), evidence.id());
        ChangeProposal current = change(projectId, provenance, "CHG-1", "Current");
        ChangeProposal dated = filed(projectId, provenance, "CHG-2",
                ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 3, 1))));
        ChangeProposal undated = filed(projectId, provenance, "CHG-3", ChangeSourceFiling.archived(Optional.empty()));
        SnapshotBusinessContent projection = new SnapshotBusinessContent(snapshotId, versionId, List.of(), List.of(),
                List.of(undated, current, dated), List.of(), List.of(), List.of(), List.of(), List.of(evidence), 0, RequirementHistory.none());

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent = new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, memoryContent, projectId, snapshotId, versionId, projection);
        Path database = tempDir.resolve("backend-parity-archived.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, content, projectId, snapshotId, versionId, projection);

            assertEquals(memoryContent.findSnapshotContent(snapshotId), content.findSnapshotContent(snapshotId));
            assertEquals(projection.changes(), content.findSnapshotContent(snapshotId).orElseThrow().changes());
            assertEquals(memoryContent.findUnarchivedContent(snapshotId), content.findUnarchivedContent(snapshotId));
            Map<ChangeId, NamedChangeStanding> standings = Map.of(
                    current.id(), NamedChangeStanding.UNARCHIVED,
                    dated.id(), NamedChangeStanding.ARCHIVED,
                    undated.id(), NamedChangeStanding.ARCHIVED,
                    ChangeId.generate(), NamedChangeStanding.ABSENT);
            standings.forEach((changeId, standing) -> {
                assertEquals(standing, memoryContent.standingOf(snapshotId, changeId));
                assertEquals(standing, content.standingOf(snapshotId, changeId));
            });
            KnowledgeSnapshotId unknownSnapshot = KnowledgeSnapshotId.generate();
            for (SnapshotBusinessContentStore store : List.of(memoryContent, content)) {
                KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                        () -> store.standingOf(unknownSnapshot, current.id()));
                assertEquals("published snapshot has no business-content projection: " + unknownSnapshot,
                        refusal.getMessage());
            }
            for (boolean archived : List.of(false, true)) {
                assertEquals(
                        new BusinessContentQueryService(memoryCore, memoryContent)
                                .listActiveChanges(projectId, archived, PageRequest.first(1)),
                        new BusinessContentQueryService(snapshots, content)
                                .listActiveChanges(projectId, archived, PageRequest.first(1)));
            }
        }
    }

    @Test
    void aGuardOnAnArchivedChangeThatHoldsAConstraintIsUnknownOnSqlite() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        SpecificationVersionId versionId = SpecificationVersionId.generate();
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("specs/changes.md"), Optional.empty(), Optional.of("sha256:changes"));
        Provenance provenance = new Provenance(new ProviderId("test-provider"), Optional.empty(), evidence.source(),
                Optional.empty(), Optional.empty(), evidence.id());
        ChangeProposal archived =
                filed(projectId, provenance, "CHG-1", ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 3, 1))));
        Constraint blocking = new Constraint(ConstraintId.generate(), archived.id(), "Violated and blocking",
                ConstraintApplicability.APPLICABLE, ConstraintSeverity.CRITICAL, ConstraintSatisfaction.VIOLATED,
                new ConstraintBlockingPolicy(
                        ConstraintBlockingMode.BLOCK_WHEN_VIOLATED, List.of(ChangeLifecycleState.VERIFYING)),
                List.of(evidence.id()), provenance);
        SnapshotBusinessContent projection = new SnapshotBusinessContent(snapshotId, versionId, List.of(), List.of(),
                List.of(archived), List.of(blocking), List.of(), List.of(), List.of(), List.of(evidence), 0, RequirementHistory.none());
        PolicyScope scope = new PolicyScope.Project(projectId);

        try (SqliteOperationRuntime runtime = SqliteOperationRuntime.open(
                tempDir.resolve("guard-archived.db"), OperationalRecorder.noop())) {
            seed(runtime.snapshots(), runtime.requirements(), runtime.content(), projectId, snapshotId, versionId, projection);
            PolicyIds.PackId packId = runtime.registry().create("Guards", List.of(
                    new PolicyRule(PolicyIds.RuleId.generate(), "constraints", PolicyRule.Kind.CONSTRAINT_GUARD,
                            PolicyRule.Severity.BLOCKER,
                            new PolicyRule.ConstraintGuard(archived.id(), ChangeLifecycleState.VERIFYING)),
                    new PolicyRule(PolicyIds.RuleId.generate(), "transition", PolicyRule.Kind.LIFECYCLE_GUARD,
                            PolicyRule.Severity.BLOCKER, new PolicyRule.LifecycleGuard(archived.id(),
                                    ChangeLifecycleState.PROPOSED, ChangeLifecycleState.SPECIFIED))),
                    "operator", "baseline").id();
            PolicyIds.VersionId packVersion = runtime.registry().versions(packId).getFirst().versionId();

            PolicyEvaluation.Report report = runtime.evaluation().dryRun(scope, packId, packVersion);

            assertEquals(2, report.rules().size());
            for (PolicyEvaluation.RuleResult result : report.rules()) {
                assertEquals(PolicyEvaluation.Decision.UNKNOWN, result.originalDecision());
                assertEquals("change " + archived.id() + " is archived in the ACTIVE snapshot: an archived change is not"
                        + " evaluated as current work", result.reason());
                assertEquals(List.of(), result.evidence());
            }
        }
    }

    private static ChangeProposal filed(
            ProjectSpecificationId projectId, Provenance provenance, String key, ChangeSourceFiling filing) {
        return new ChangeProposal(ChangeId.generate(), projectId, Optional.of(key), key, "Deliver " + key,
                List.of("scope"), List.of(), List.of(), filing, provenance);
    }

    private void seed(
            com.morpheus.application.store.SpecificationKnowledgeStore snapshots,
            com.morpheus.application.store.VersionedRequirementStore versions,
            com.morpheus.application.store.SnapshotBusinessContentStore content,
            ProjectSpecificationId projectId,
            KnowledgeSnapshotId snapshotId,
            SpecificationVersionId versionId,
            SnapshotBusinessContent projection) {
        snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY, Optional.of("revision-1"), T0));
        versions.putSpecificationVersion(new SpecificationVersion(
                versionId,
                projectId,
                Optional.of(1L),
                Optional.of("provider-v1"),
                Optional.of("revision-1"),
                T0,
                Optional.empty()));
        versions.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshotId, versionId));
        content.putSnapshotContent(projection);
        snapshots.activateSnapshot(snapshotId, Optional.empty());
    }

    private ChangeProposal change(
            ProjectSpecificationId projectId,
            Provenance provenance,
            String key,
            String title) {
        return ChangeProposal.notArchived(
                ChangeId.generate(),
                projectId,
                Optional.of(key),
                title,
                "Deliver " + title,
                List.of("scope"),
                List.of(),
                List.of(),
                provenance);
    }
}
