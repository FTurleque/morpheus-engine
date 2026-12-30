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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The order of a requirement search, on the memory store and on the SQLite store: the requirements that hold every term
 * in their title or key, then those that need their statement, then those that need their scenarios, each group in the
 * order of the identities. The fixture gives the least relevant requirements the smallest identities, so the identity
 * order alone never gives the expected answer.
 */
class RequirementSearchRelevanceContractTest {
    private static final Instant T0 = Instant.parse("2026-12-25T10:00:00Z");
    private static final ProjectSpecificationId PROJECT = new ProjectSpecificationId(identity("0", 1));
    private static final KnowledgeSnapshotId SNAPSHOT = new KnowledgeSnapshotId(identity("0", 2));
    private static final SpecificationVersionId VERSION = new SpecificationVersionId(identity("0", 3));
    private static final SpecificationId SPECIFICATION = new SpecificationId(identity("0", 4));
    private static final Evidence EVIDENCE = new Evidence(new EvidenceId(identity("0", 5)),
            SourceLocator.file("specs/refusals.md"), Optional.empty(), Optional.of("sha256:refusals"));
    private static final Provenance PROVENANCE = new Provenance(new ProviderId("relevance-fixture"), Optional.of("1"),
            EVIDENCE.source(), Optional.empty(), Optional.of("revision-1"), EVIDENCE.id());
    private static final RequirementId JOURNAL = new RequirementId(identity("1", 10));
    private static final RequirementId HEADERS = new RequirementId(identity("1", 11));
    private static final RequirementId LONG_REQUEST = new RequirementId(identity("1", 12));
    private static final RequirementId KEYED = new RequirementId(identity("1", 13));
    private static final RequirementId REFUSED_REQUEST = new RequirementId(identity("1", 14));
    /** A negative most significant half: the smallest identity of the domain, the greatest text. */
    private static final RequirementId REFUSED_SESSION = new RequirementId(identity("f", 15));

    @TempDir
    Path tempDir;

    @Test
    void aTitleOrAKeyComesBeforeAStatementAndAStatementBeforeAScenario() {
        onBothStores(service -> assertEquals(
                List.of(REFUSED_SESSION, KEYED, REFUSED_REQUEST, HEADERS, LONG_REQUEST, JOURNAL),
                search(service, "refusée", 0, 10)));
    }

    @Test
    void aRequirementThatHoldsEveryTermInItsTitleComesBeforeOneThatSpreadsThem() {
        onBothStores(service -> {
            assertEquals(List.of(REFUSED_REQUEST, HEADERS, LONG_REQUEST), search(service, "requete refusee", 0, 10));
            assertEquals(List.of(KEYED), search(service, "refusee-1 quota", 0, 10),
                    "the key and the title are one place");
            assertEquals(List.of(JOURNAL), search(service, "journal refusee", 0, 10),
                    "a title and a scenario together are the last rank, and still a match");
        });
    }

    @Test
    void theRequirementsOfOneRankFollowEachOtherByIdentityOnePerPage() {
        onBothStores(service -> {
            assertEquals(List.of(REFUSED_SESSION), search(service, "refusee", 0, 1));
            assertEquals(List.of(KEYED), search(service, "refusee", 1, 1));
            assertEquals(List.of(REFUSED_REQUEST), search(service, "refusee", 2, 1));
            assertEquals(List.of(), search(service, "refusee", 6, 1));
        });
    }

    @Test
    void thePagesOfASearchPartitionItsMatchesAndShareItsTotal() {
        onBothStores(service -> {
            for (int limit = 1; limit <= 7; limit++) {
                List<RequirementId> pages = new ArrayList<>();
                for (int offset = 0; offset < 6; offset += limit) {
                    pages.addAll(search(service, "refusee", offset, limit));
                }
                assertEquals(search(service, "refusee", 0, 10), pages, "limit " + limit);
            }
            assertEquals(6, page(service, "refusee", 4, 1).totalMatches());
            assertEquals(6, page(service, "refusee", 50, 1).totalMatches());
        });
    }

    @Test
    void aReadWithoutATermKeepsTheOrderOfTheIdentities() {
        onBothStores(service -> assertEquals(
                List.of(REFUSED_SESSION, JOURNAL, HEADERS, LONG_REQUEST, KEYED, REFUSED_REQUEST),
                search(service, "  ", 0, 10)));
    }

    private void onBothStores(Consumer<RequirementQueryService> expectations) {
        MemorySpecificationKnowledgeStore memory = new MemorySpecificationKnowledgeStore();
        seed(memory, memory, new MemorySnapshotBusinessContentStore(memory, memory));
        expectations.accept(new RequirementQueryService(memory, memory));

        Path database = tempDir.resolve("relevance.db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var requirements = new SqliteVersionedRequirementStore(database);
             var content = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, requirements, content);
            expectations.accept(new RequirementQueryService(snapshots, requirements));
        }
    }

    private static List<RequirementId> search(RequirementQueryService service, String text, int offset, int limit) {
        return page(service, text, offset, limit).items().stream()
                .map(record -> record.entityVersion().content().id()).toList();
    }

    private static RequirementSearchPage page(RequirementQueryService service, String text, int offset, int limit) {
        return service.findActive(PROJECT, new RequirementSearchQuery(text), new PageRequest(offset, limit)).orElseThrow();
    }

    private static void seed(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements,
            SnapshotBusinessContentStore content) {
        snapshots.putProject(new ProjectStoreEntry(
                PROJECT, SourceLocator.file("workspace-relevance"), new ProviderId("openspec")));
        requirements.putSpecificationVersion(new SpecificationVersion(VERSION, PROJECT, Optional.of(1L),
                Optional.of("provider-v1"), Optional.of("revision-1"), T0, Optional.empty()));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                SNAPSHOT, PROJECT, Optional.empty(), KnowledgeSnapshotState.READY, Optional.of("revision-1"), T0));
        requirements.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(SNAPSHOT, VERSION));
        requirements.putRequirementVersions(List.of(
                record(105, JOURNAL, Optional.of("AUDIT-1"), "Journal", "Chaque accès est consigné"),
                record(104, HEADERS, Optional.of("HTTP-1"), "En-têtes", "Une requête sans en-tête est refusée"),
                record(103, LONG_REQUEST, Optional.empty(), "Requête longue", "Elle est refusée au-delà du plafond"),
                record(102, KEYED, Optional.of("REFUSÉE-1"), "Quota", "Le budget est borné"),
                record(101, REFUSED_REQUEST, Optional.of("HTTP-2"), "Requête refusée", "Le refus est nommé"),
                record(100, REFUSED_SESSION, Optional.of("HTTP-3"), "Session REFUSÉE", "Le refus est nommé")));
        content.putSnapshotContent(new SnapshotBusinessContent(SNAPSHOT, VERSION, List.of(), List.of(
                scenario(20, JOURNAL, "Accès refusé", "Une session est refusée"),
                scenario(21, REFUSED_REQUEST, "Cas nominal", "La requête est refusée")), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(EVIDENCE), 0, RequirementHistory.none()));
        snapshots.activateSnapshot(SNAPSHOT, Optional.empty());
    }

    private static Scenario scenario(int number, RequirementId requirement, String title, String outcome) {
        return new Scenario(new ScenarioId(identity("0", number)), Optional.of(requirement), title, List.of(), "Rien",
                outcome, PROVENANCE);
    }

    private static RequirementVersionRecord record(
            int entityVersion, RequirementId id, Optional<String> key, String title, String statement) {
        return new RequirementVersionRecord(SNAPSHOT, new EntityVersion<>(
                new EntityVersionId(identity("0", entityVersion)), id.value(), VERSION, TemporalState.CURRENT,
                new Requirement(id, SPECIFICATION, key, title, statement, PROVENANCE)));
    }

    private static DomainIdentity identity(String leadingDigit, int number) {
        return DomainIdentity.parse(leadingDigit + "0000000-0000-7000-8000-%012d".formatted(number));
    }
}
