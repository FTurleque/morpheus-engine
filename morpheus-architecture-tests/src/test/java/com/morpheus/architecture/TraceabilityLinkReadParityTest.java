package com.morpheus.architecture;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemoryTraceabilityStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteTraceabilityStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The links of an endpoint read through the port, on the memory store and on the SQLite store, over the same cases:
 * both return every link of the snapshot with the whole of its evidence, in the same order, in both directions and
 * through a relation filter; both refuse an unknown snapshot with the same message and answer empty for a snapshot
 * that has no link at that endpoint.
 */
class TraceabilityLinkReadParityTest {
    private static final Instant OBSERVED = Instant.parse("2026-12-17T09:00:00Z");

    private final ProjectSpecificationId project = ProjectSpecificationId.generate();
    private final KnowledgeSnapshotId first = KnowledgeSnapshotId.generate();
    private final KnowledgeSnapshotId second = KnowledgeSnapshotId.generate();
    private final TraceabilityEntityRef hub = ref(TraceabilityEntityKind.CHANGE);
    private final TraceabilityEntityRef sink = ref(TraceabilityEntityKind.REQUIREMENT);
    private final TraceabilityLink one = link(hub, TraceabilityRelationType.AFFECTS, sink, 1);
    private final TraceabilityLink two = link(
            hub, TraceabilityRelationType.AFFECTS, ref(TraceabilityEntityKind.REQUIREMENT), 2);
    private final TraceabilityLink five = link(
            ref(TraceabilityEntityKind.CHANGE), TraceabilityRelationType.AFFECTS, sink, 5);
    private final TraceabilityLink shared = link(hub, TraceabilityRelationType.SATISFIES, sink, 3);

    @TempDir
    Path tempDir;

    @Test
    void everyLinkIsReadInBothDirectionsWithTheWholeOfItsEvidenceInTheSameOrder() {
        onBothStores(store -> {
            List<TraceabilityLink> outgoing = store.outgoing(first, hub, Set.of());
            List<TraceabilityLink> incoming = store.incoming(first, sink, Set.of());

            assertEquals(ordered(one, two, shared), outgoing);
            assertEquals(ordered(one, five, shared), incoming);
            assertEquals(List.of(1, 2, 3),
                    outgoing.stream().map(found -> found.evidenceIds().size()).sorted().toList());
            assertEquals(List.of(1, 3, 5),
                    incoming.stream().map(found -> found.evidenceIds().size()).sorted().toList());
        });
    }

    @Test
    void aLinkSharedByTwoSnapshotsIsReadInEachWithItsEvidenceAndNothingElseLeaks() {
        onBothStores(store -> {
            assertEquals(List.of(shared), store.outgoing(second, hub, Set.of()));
            assertEquals(List.of(shared), store.incoming(second, sink, Set.of()));
            assertEquals(List.of(), store.outgoing(second, ref(TraceabilityEntityKind.CHANGE), Set.of()));
        });
    }

    @Test
    void aRelationFilterNarrowsTheLinksAndKeepsTheEvidenceOfThoseThatRemain() {
        onBothStores(store -> {
            assertEquals(ordered(one, two),
                    store.outgoing(first, hub, Set.of(TraceabilityRelationType.AFFECTS)));
            assertEquals(List.of(shared),
                    store.incoming(first, sink, Set.of(TraceabilityRelationType.SATISFIES)));
            assertEquals(List.of(),
                    store.incoming(first, sink, Set.of(TraceabilityRelationType.SUPERSEDES)));
        });
    }

    @Test
    void anUnknownSnapshotIsRefusedWithTheSameMessageAndAKnownSnapshotWithoutLinkReadsEmpty() {
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();

        onBothStores(store -> {
            assertEquals("snapshot not found for traceability link: " + unknown,
                    assertThrows(KnowledgeStoreException.class, () -> store.outgoing(unknown, hub, Set.of()))
                            .getMessage());
            assertEquals("snapshot not found for traceability link: " + unknown,
                    assertThrows(KnowledgeStoreException.class, () -> store.incoming(unknown, sink, Set.of()))
                            .getMessage());
            assertEquals(List.of(), store.outgoing(second, sink, Set.of()));
            assertEquals(List.of(), store.incoming(second, hub, Set.of()));
        });
    }

    /** Each store holds the project, two snapshots and the same links, then runs the same case. */
    private void onBothStores(Consumer<TraceabilityStore> scenario) {
        MemorySpecificationKnowledgeStore memorySnapshots = new MemorySpecificationKnowledgeStore();
        seed(memorySnapshots);
        MemoryTraceabilityStore memory = new MemoryTraceabilityStore(memorySnapshots);
        store(memory);
        scenario.accept(memory);

        Path database = tempDir.resolve("traceability-read-parity.db");
        try (var sqliteSnapshots = new SqliteSpecificationKnowledgeStore(database)) {
            seed(sqliteSnapshots);
        }
        try (var sqlite = new SqliteTraceabilityStore(database)) {
            store(sqlite);
            scenario.accept(sqlite);
        }
    }

    private void seed(SpecificationKnowledgeStore snapshots) {
        snapshots.putProject(new ProjectStoreEntry(project, SourceLocator.file("workspace"), new ProviderId("openspec")));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                first, project, Optional.empty(), KnowledgeSnapshotState.BUILDING, Optional.of("revision"), OBSERVED));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                second, project, Optional.of(first), KnowledgeSnapshotState.BUILDING, Optional.of("revision"),
                OBSERVED));
    }

    private void store(TraceabilityStore store) {
        store.putLinks(first, List.of(one, two, five, shared));
        store.putLinks(second, List.of(shared));
    }

    private static List<TraceabilityLink> ordered(TraceabilityLink... links) {
        List<TraceabilityLink> ordered = new ArrayList<>(List.of(links));
        ordered.sort((left, right) -> left.id().toString().compareTo(right.id().toString()));
        return ordered;
    }

    private static TraceabilityEntityRef ref(TraceabilityEntityKind kind) {
        return new TraceabilityEntityRef(kind, DomainIdentity.generate());
    }

    private static TraceabilityLink link(
            TraceabilityEntityRef source,
            TraceabilityRelationType relation,
            TraceabilityEntityRef target,
            int evidenceCount) {
        Set<EvidenceId> evidence = new HashSet<>();
        while (evidence.size() < evidenceCount) {
            evidence.add(EvidenceId.generate());
        }
        return new TraceabilityLink(
                TraceabilityLinkId.generate(),
                source,
                relation,
                target,
                TraceabilityLinkOrigin.DERIVED,
                TraceabilityResolutionState.RESOLVED,
                Optional.empty(),
                evidence,
                OBSERVED);
    }
}
