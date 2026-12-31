package com.morpheus.architecture;

import com.morpheus.application.quality.AcceptanceQualityService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.QualityFindingCode;
import com.morpheus.application.quality.QualityReport;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.store.ExternalReferenceStore;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.version.EntityVersion;
import com.morpheus.domain.version.EntityVersionId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import com.morpheus.store.memory.MemoryExternalReferenceStore;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemoryTraceabilityStore;
import com.morpheus.store.sqlite.adapter.SqliteExternalReferenceStore;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteTraceabilityStore;
import com.morpheus.store.sqlite.adapter.SqliteVersionedRequirementStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two reads of the traceability of a snapshot by set, and the quality report built on them, on the memory store
 * and on the SQLite store over the same snapshot: both return the same identities and the same links with the whole
 * of their evidence, in the same order, never the links of another snapshot; both refuse an unknown snapshot with the
 * same message; and the quality report of a snapshot is the same on both, finding for finding.
 */
class TraceabilitySetReadParityTest {
    private static final Instant T1 = Instant.parse("2026-12-17T10:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void bothStoresAnswerTheSameIdentitiesAndTheSameLinksInTheSameOrder() {
        QualityReportPopulation population = QualityReportPopulation.of(12);

        onBothStores(population, stores -> {
            TraceabilityStore traceability = stores.traceability();
            KnowledgeSnapshotId snapshot = population.snapshotId();

            Set<DomainIdentity> linkedRequirements =
                    traceability.identitiesWithAnyLink(snapshot, TraceabilityEntityKind.REQUIREMENT);
            Set<DomainIdentity> expected = new java.util.TreeSet<>();
            population.links().forEach(link -> {
                if (link.source().kind() == TraceabilityEntityKind.REQUIREMENT) {
                    expected.add(link.source().identity());
                }
                if (link.target().kind() == TraceabilityEntityKind.REQUIREMENT) {
                    expected.add(link.target().identity());
                }
            });
            assertEquals(List.copyOf(expected), List.copyOf(linkedRequirements));

            List<TraceabilityLink> affects = traceability.linksBetweenKinds(
                    snapshot,
                    Set.of(TraceabilityEntityKind.CHANGE),
                    Set.of(TraceabilityRelationType.AFFECTS),
                    Set.of(TraceabilityEntityKind.REQUIREMENT));
            assertEquals(ordered(population.links().stream()
                    .filter(link -> link.source().kind() == TraceabilityEntityKind.CHANGE
                            && link.relationType() == TraceabilityRelationType.AFFECTS
                            && link.target().kind() == TraceabilityEntityKind.REQUIREMENT)
                    .toList()), affects);
            assertEquals(ordered(population.links()), traceability.linksBetweenKinds(
                    snapshot, Set.of(), Set.of(), Set.of()));
        });
    }

    @Test
    void anUnknownSnapshotIsRefusedWithTheSameMessageAndAnotherSnapshotsLinksDoNotCount() {
        QualityReportPopulation population = QualityReportPopulation.of(4);
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();

        onBothStores(population, stores -> {
            String expected = "snapshot not found for traceability link: " + unknown;
            assertEquals(expected, assertThrows(KnowledgeStoreException.class, () -> stores.traceability()
                    .identitiesWithAnyLink(unknown, TraceabilityEntityKind.REQUIREMENT)).getMessage());
            assertEquals(expected, assertThrows(KnowledgeStoreException.class, () -> stores.traceability()
                    .linksBetweenKinds(unknown, Set.of(), Set.of(), Set.of())).getMessage());

            KnowledgeSnapshotId later = publishWithoutLinks(stores, population);
            assertEquals(Set.of(), stores.traceability().identitiesWithAnyLink(later, TraceabilityEntityKind.REQUIREMENT));
            assertEquals(List.of(), stores.traceability().linksBetweenKinds(later, Set.of(), Set.of(), Set.of()));
        });
    }

    @Test
    void theQualityReportIsTheSameOnBothStoresAndIsTheOneTheLinksEstablish() {
        QualityReportPopulation population = QualityReportPopulation.of(12);
        List<QualityReport> reports = new ArrayList<>();

        onBothStores(population, stores -> reports.add(service(stores).assessSnapshot(population.snapshotId())));

        assertEquals(2, reports.size());
        assertEquals(reports.get(0), reports.get(1));
        assertEquals(population.orphanRequirements().size(), reports.get(0).metrics().orphanRequirements());
        assertEquals(population.uncoveredTasks().size(), reports.get(0).metrics().uncoveredTasks());
        assertEquals(population.untracedDecisions().size(),
                reports.get(0).metrics().findingsByCode().get(QualityFindingCode.DESIGN_DECISION_WITHOUT_TRACE));
    }

    @Test
    void aRequirementLinkedInAnEarlierSnapshotIsOrphanInThePublishedOneOnBothStores() {
        QualityReportPopulation population = QualityReportPopulation.of(4);
        List<Integer> orphans = new ArrayList<>();

        onBothStores(population, stores -> {
            KnowledgeSnapshotId later = publishWithoutLinks(stores, population);
            QualityReport report = service(stores).assessSnapshot(later);
            orphans.add(report.metrics().orphanRequirements());
            assertEquals(population.requirements().size(), report.metrics().totalRequirements());
            assertTrue(report.metrics().linkedRequirements() == 0,
                    "the links of the earlier snapshot are not the links of this one");
        });

        assertEquals(List.of(4, 4), orphans);
    }

    private static List<TraceabilityLink> ordered(List<TraceabilityLink> links) {
        return links.stream().sorted(Comparator.comparing(link -> link.id().toString())).toList();
    }

    /** A second snapshot that holds the requirements and the business content of the first, and no link. */
    private static KnowledgeSnapshotId publishWithoutLinks(Stores stores, QualityReportPopulation population) {
        KnowledgeSnapshotId later = KnowledgeSnapshotId.generate();
        SpecificationVersionId version = SpecificationVersionId.generate();
        stores.versions().putSpecificationVersion(new SpecificationVersion(
                version, population.projectId(), Optional.of(2L), Optional.of("provider-v1"), Optional.of("revision-2"),
                T1, Optional.of(population.versionId())));
        stores.snapshots().putSnapshot(new KnowledgeSnapshotMetadata(
                later, population.projectId(), Optional.of(population.snapshotId()), KnowledgeSnapshotState.READY,
                Optional.of("revision-2"), T1));
        stores.versions().bindSnapshotVersion(new SnapshotSpecificationVersionBinding(later, version));
        for (Requirement requirement : population.requirements()) {
            stores.versions().putRequirementVersion(new RequirementVersionRecord(
                    later,
                    new EntityVersion<>(
                            EntityVersionId.generate(), requirement.id().value(), version, TemporalState.CURRENT,
                            requirement)));
        }
        stores.content().putSnapshotContent(new SnapshotBusinessContent(
                later, version, List.of(population.specification()), List.of(), population.changes(), List.of(),
                population.decisions(), population.tasks(), List.of(), List.of(population.evidence()), 0, RequirementHistory.none()));
        stores.snapshots().activateSnapshot(later, Optional.of(population.snapshotId()));
        return later;
    }

    private static QualityReportService service(Stores stores) {
        SpecificationKnowledgeStore snapshots = stores.snapshots();
        return new QualityReportService(
                snapshots,
                new RequirementQualityService(snapshots, stores.versions(), stores.traceability()),
                new TaskQualityService(snapshots, stores.content(), stores.versions(), stores.traceability()),
                new AcceptanceQualityService(snapshots, stores.content()),
                new ChangeCompletenessService(snapshots, stores.content(), stores.versions(), stores.traceability()),
                new DecisionReferenceQualityService(
                        snapshots, stores.content(), stores.versions(), stores.traceability(), stores.references()));
    }

    private record Stores(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore versions,
            SnapshotBusinessContentStore content,
            TraceabilityStore traceability,
            ExternalReferenceStore references) {
    }

    /** Each store holds the same published snapshot, then runs the same case. */
    private void onBothStores(QualityReportPopulation population, Consumer<Stores> scenario) {
        MemorySpecificationKnowledgeStore core = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore content = new MemorySnapshotBusinessContentStore(core, core);
        MemoryTraceabilityStore traceability = new MemoryTraceabilityStore(core);
        population.seed(core, core, content, traceability);
        scenario.accept(new Stores(core, core, content, traceability, new MemoryExternalReferenceStore(core)));

        Path database = tempDir.resolve("traceability-set-read-parity-" + System.nanoTime() + ".db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var sqliteContent = new SqliteSnapshotBusinessContentStore(database);
             var sqliteTraceability = new SqliteTraceabilityStore(database);
             var references = new SqliteExternalReferenceStore(database)) {
            population.seed(snapshots, versions, sqliteContent, sqliteTraceability);
            scenario.accept(new Stores(snapshots, versions, sqliteContent, sqliteTraceability, references));
        }
    }
}
