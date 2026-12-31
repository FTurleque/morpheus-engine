package com.morpheus.architecture;

import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.RequirementQueryService;
import com.morpheus.application.query.RequirementSearchPage;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.version.EntityVersion;
import com.morpheus.domain.version.EntityVersionId;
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
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A requirement is found by what its scenarios say, on the memory store and on the SQLite store: the title, the action
 * and the expected outcome of the scenarios of the same snapshot that reference it, and of no other.
 */
class RequirementScenarioSearchContractTest {
    private static final Instant T0 = Instant.parse("2026-12-25T10:00:00Z");
    private static final ProjectSpecificationId PROJECT = new ProjectSpecificationId(identity(1));
    private static final KnowledgeSnapshotId RETIRED = new KnowledgeSnapshotId(identity(2));
    private static final KnowledgeSnapshotId ACTIVE = new KnowledgeSnapshotId(identity(3));
    private static final SpecificationVersionId RETIRED_VERSION = new SpecificationVersionId(identity(4));
    private static final SpecificationVersionId ACTIVE_VERSION = new SpecificationVersionId(identity(5));
    private static final SpecificationId SPECIFICATION = new SpecificationId(identity(6));
    private static final Evidence EVIDENCE = new Evidence(new EvidenceId(identity(7)),
            SourceLocator.file("specs/headers.md"), Optional.empty(), Optional.of("sha256:headers"));
    private static final Provenance PROVENANCE = new Provenance(new ProviderId("scenario-fixture"), Optional.of("1"),
            EVIDENCE.source(), Optional.empty(), Optional.of("revision-1"), EVIDENCE.id());
    private static final RequirementId HEADERS = new RequirementId(identity(10));
    private static final RequirementId QUOTA = new RequirementId(identity(11));

    @TempDir
    Path tempDir;

    @Test
    void aTermWrittenOnlyInAScenarioFindsItsRequirement() {
        onBothStores(service -> {
            assertFinds(service, "enregistree", List.of(HEADERS));
            assertFinds(service, "loopback", List.of(HEADERS));
            assertFinds(service, "429", List.of(QUOTA));
        });
    }

    @Test
    void theTermsMayBeSpreadOverTheRequirementAndItsScenarios() {
        onBothStores(service -> {
            assertFinds(service, "en-tetes loopback", List.of(HEADERS));
            assertFinds(service, "enregistree durcies", List.of(HEADERS));
            assertFinds(service, "en-tetes 429", List.of());
        });
    }

    @Test
    void aTermNeverSpansTwoScenariosNorTwoFieldsOfOne() {
        onBothStores(service -> {
            assertFinds(service, "enregistreela", List.of());
            assertFinds(service, "loopbackrien", List.of());
            assertFinds(service, "rienautre", List.of());
            assertFinds(service, "durciesreponse", List.of());
        });
    }

    @Test
    void aScenarioThatReferencesNoRequirementFindsNone() {
        onBothStores(service -> assertFinds(service, "orphelin", List.of()));
    }

    @Test
    void aScenarioOfAnotherSnapshotIsNotSearched() {
        onBothStores(service -> {
            assertFinds(service, "obsolete", List.of());
            RequirementSearchPage retired = service.findSnapshot(
                    RETIRED, new RequirementSearchQuery("obsolete"), PageRequest.first(10));
            assertEquals(List.of(HEADERS), ids(retired));
            assertEquals(0, service.findSnapshot(
                    RETIRED, new RequirementSearchQuery("loopback"), PageRequest.first(10)).totalMatches());
        });
    }

    @Test
    void aWildcardWrittenOnlyInAScenarioMatchesOnlyItself() {
        onBothStores(service -> assertFinds(service, "%", List.of(QUOTA)));
    }

    @Test
    void theRequirementFoundThroughAScenarioKeepsItsText() {
        onBothStores(service -> assertEquals("Les en-têtes de réponse sont durcies",
                service.findActive(PROJECT, new RequirementSearchQuery("enregistrée"), PageRequest.first(10))
                        .orElseThrow().items().getFirst().entityVersion().content().statement()));
    }

    private void onBothStores(java.util.function.Consumer<RequirementQueryService> expectations) {
        MemorySpecificationKnowledgeStore memory = new MemorySpecificationKnowledgeStore();
        seed(memory, memory, new MemorySnapshotBusinessContentStore(memory, memory));
        expectations.accept(new RequirementQueryService(memory, memory));

        Path database = tempDir.resolve("scenario-search.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var requirements = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, requirements, content);
            expectations.accept(new RequirementQueryService(snapshots, requirements));
        }
    }

    private static void assertFinds(RequirementQueryService service, String text, List<RequirementId> expected) {
        RequirementSearchPage page = service.findActive(
                PROJECT, new RequirementSearchQuery(text), PageRequest.first(10)).orElseThrow();
        assertEquals(expected, ids(page), text);
        assertEquals(expected.size(), page.totalMatches(), text);
    }

    private static List<RequirementId> ids(RequirementSearchPage page) {
        return page.items().stream().map(record -> record.entityVersion().content().id()).toList();
    }

    private static void seed(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements,
            SnapshotBusinessContentStore content) {
        snapshots.putProject(new ProjectStoreEntry(
                PROJECT, SourceLocator.file("workspace-scenarios"), new ProviderId("openspec")));
        publish(snapshots, requirements, content, RETIRED, RETIRED_VERSION, Optional.empty(), 1, List.of(
                scenario(20, Optional.of(HEADERS), "Cas obsolète", "Rien", "Rien")));
        publish(snapshots, requirements, content, ACTIVE, ACTIVE_VERSION, Optional.of(RETIRED), 2, List.of(
                scenario(21, Optional.of(HEADERS), "Réponse enregistrée", "La requête vient du loopback", "Rien"),
                scenario(22, Optional.of(HEADERS), "Autre cas", "Rien", "Rien"),
                scenario(23, Optional.of(QUOTA), "Budget épuisé", "50% des requêtes", "Le serveur répond 429"),
                scenario(24, Optional.empty(), "Cas orphelin", "Rien", "Rien")));
    }

    private static void publish(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements,
            SnapshotBusinessContentStore content,
            KnowledgeSnapshotId snapshot,
            SpecificationVersionId version,
            Optional<KnowledgeSnapshotId> previous,
            int sequence,
            List<Scenario> scenarios) {
        requirements.putSpecificationVersion(new SpecificationVersion(version, PROJECT, Optional.of((long) sequence),
                Optional.of("provider-v1"), Optional.of("revision-" + sequence), T0.plusSeconds(sequence),
                previous.map(ignored -> RETIRED_VERSION)));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(snapshot, PROJECT, previous, KnowledgeSnapshotState.READY,
                Optional.of("revision-" + sequence), T0.plusSeconds(sequence)));
        requirements.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshot, version));
        requirements.putRequirementVersion(record(snapshot, version, 100 * sequence, HEADERS,
                "HTTP-HEADERS", "En-têtes", "Les en-têtes de réponse sont durcies"));
        requirements.putRequirementVersion(record(snapshot, version, 100 * sequence + 1, QUOTA,
                "QUOTA", "Budget de requêtes", "Le budget de chaque client est borné"));
        content.putSnapshotContent(new SnapshotBusinessContent(snapshot, version, List.of(), scenarios, List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(EVIDENCE), 0, RequirementHistory.none()));
        snapshots.activateSnapshot(snapshot, previous);
    }

    private static Scenario scenario(
            int number, Optional<RequirementId> requirement, String title, String action, String outcome) {
        return new Scenario(new ScenarioId(identity(number)), requirement, title, List.of(), action, outcome, PROVENANCE);
    }

    private static RequirementVersionRecord record(
            KnowledgeSnapshotId snapshot, SpecificationVersionId version, int entityVersion, RequirementId id,
            String key, String title, String statement) {
        return new RequirementVersionRecord(snapshot, new EntityVersion<>(
                new EntityVersionId(identity(entityVersion)), id.value(), version, TemporalState.CURRENT,
                new Requirement(id, SPECIFICATION, Optional.of(key), title, statement, PROVENANCE)));
    }

    private static DomainIdentity identity(int number) {
        return DomainIdentity.parse("00000000-0000-7000-8000-%012d".formatted(number));
    }
}
