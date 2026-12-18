package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading the links of an endpoint costs a number of prepared statements that depends neither on the links returned
 * nor on the evidence each carries.
 *
 * <p>The read ran one statement for the evidence of every link it returned, inside the loop over the rows of the
 * parent query, and checked that the snapshot exists before every read: two statements plus one per link, for each
 * node a traversal visits. The count is compared between a small and a large read, in both directions, never
 * against a timer.</p>
 *
 * <p>Planted violation, run once and reverted: restoring the read of the evidence of each link inside the loop of
 * {@code endpointQuery} made {@link #aSmallAndALargeReadPrepareTheSameStatements} fail with
 * {@code outgoing: 3 links=5 statements, 300 links=302 statements}.</p>
 */
class SqliteTraceabilityReadCostTest {
    private static final Instant T0 = Instant.parse("2026-12-17T09:00:00Z");
    private static final int SMALL = 3;
    private static final int LARGE = 300;
    /** The links of an endpoint, then their evidence. */
    private static final int STATEMENTS_OF_A_READ_THAT_RETURNS_LINKS = 2;

    @TempDir
    Path tempDir;

    @Test
    void aSmallAndALargeReadPrepareTheSameStatements() throws Exception {
        Path database = tempDir.resolve("read-cost.db");
        KnowledgeSnapshotId snapshot = snapshot(database);
        Fan small = fan(SMALL, 1);
        Fan large = fan(LARGE, 4);
        try (SqliteTraceabilityStore writer = new SqliteTraceabilityStore(database)) {
            writer.putLinks(snapshot, small.links());
            writer.putLinks(snapshot, large.links());
        }

        Counted<List<TraceabilityLink>> smallOut = counting(database,
                store -> store.outgoing(snapshot, small.hub(), Set.of()));
        Counted<List<TraceabilityLink>> largeOut = counting(database,
                store -> store.outgoing(snapshot, large.hub(), Set.of()));
        Counted<List<TraceabilityLink>> smallIn = counting(database,
                store -> store.incoming(snapshot, small.hub(), Set.of()));
        Counted<List<TraceabilityLink>> largeIn = counting(database,
                store -> store.incoming(snapshot, large.hub(), Set.of()));

        assertEquals(smallOut.statements(), largeOut.statements(), "outgoing: " + SMALL + " links="
                + smallOut.statements() + " statements, " + LARGE + " links=" + largeOut.statements() + " statements");
        assertEquals(smallIn.statements(), largeIn.statements(), "incoming: " + SMALL + " links="
                + smallIn.statements() + " statements, " + LARGE + " links=" + largeIn.statements() + " statements");
        assertEquals(STATEMENTS_OF_A_READ_THAT_RETURNS_LINKS, largeOut.statements(),
                "a read that returns links prepares the read of the links and the read of their evidence, nothing else");
        assertEquals(STATEMENTS_OF_A_READ_THAT_RETURNS_LINKS, largeIn.statements());
        assertEquals(0, largeOut.changesMade() + largeIn.changesMade(), "a read writes nothing");
    }

    @Test
    void aRelationFilterAndAnEmptyReadCostTheSameWhateverTheSize() throws Exception {
        Path database = tempDir.resolve("read-cost-filter.db");
        KnowledgeSnapshotId snapshot = snapshot(database);
        Fan large = fan(LARGE, 4);
        try (SqliteTraceabilityStore writer = new SqliteTraceabilityStore(database)) {
            writer.putLinks(snapshot, large.links());
        }

        Counted<List<TraceabilityLink>> filtered = counting(database, store -> store.outgoing(
                snapshot, large.hub(), Set.of(TraceabilityRelationType.AFFECTS, TraceabilityRelationType.SATISFIES)));
        Counted<List<TraceabilityLink>> none = counting(database, store -> store.outgoing(
                snapshot, new TraceabilityEntityRef(TraceabilityEntityKind.CHANGE, DomainIdentity.generate()), Set.of()));

        assertEquals(LARGE, filtered.result().size());
        assertEquals(STATEMENTS_OF_A_READ_THAT_RETURNS_LINKS, filtered.statements());
        assertEquals(List.of(), none.result());
        assertEquals(2, none.statements(),
                "an empty read prepares the read of the links and the check that the snapshot exists");
    }

    @Test
    void everyLinkReadComesBackWithTheEvidenceItWasStoredWith() throws Exception {
        Path database = tempDir.resolve("read-values.db");
        KnowledgeSnapshotId first = snapshot(database);
        KnowledgeSnapshotId second = snapshot(database);
        TraceabilityEntityRef hub = new TraceabilityEntityRef(TraceabilityEntityKind.CHANGE, DomainIdentity.generate());
        TraceabilityEntityRef sink = new TraceabilityEntityRef(
                TraceabilityEntityKind.REQUIREMENT, DomainIdentity.generate());
        TraceabilityLink one = link(hub, sink, 1);
        TraceabilityLink two = link(hub, new TraceabilityEntityRef(
                TraceabilityEntityKind.REQUIREMENT, DomainIdentity.generate()), 2);
        TraceabilityLink five = link(new TraceabilityEntityRef(
                TraceabilityEntityKind.CHANGE, DomainIdentity.generate()), sink, 5);
        TraceabilityLink shared = link(hub, sink, 3);
        Fan large = fan(LARGE, 4);
        try (SqliteTraceabilityStore writer = new SqliteTraceabilityStore(database)) {
            writer.putLinks(first, List.of(one, two, five, shared));
            writer.putLinks(second, List.of(shared));
            writer.putLinks(first, large.links());
        }

        try (SqliteTraceabilityStore reader = new SqliteTraceabilityStore(database)) {
            assertEquals(sortedById(List.of(one, two, shared)), reader.outgoing(first, hub, Set.of()));
            assertEquals(sortedById(List.of(one, five, shared)), reader.incoming(first, sink, Set.of()));
            assertEquals(List.of(shared), reader.outgoing(second, hub, Set.of()));
            assertEquals(List.of(shared), reader.incoming(second, sink, Set.of()));
            assertEquals(sortedById(large.outgoing()), reader.outgoing(first, large.hub(), Set.of()));
            assertEquals(sortedById(large.incoming()), reader.incoming(first, large.hub(), Set.of()));
            assertEquals(5, reader.incoming(first, sink, Set.of()).stream()
                    .mapToInt(found -> found.evidenceIds().size()).max().orElseThrow());
        }
    }

    @Test
    void theSetReadsPrepareTheSameStatementsWhateverTheNumberOfLinksAndOfEvidence() throws Exception {
        Path database = tempDir.resolve("set-read-cost.db");
        KnowledgeSnapshotId snapshot = snapshot(database);
        Fan small = fan(SMALL, 1);
        Fan large = fan(LARGE, 4);
        try (SqliteTraceabilityStore writer = new SqliteTraceabilityStore(database)) {
            writer.putLinks(snapshot, small.links());
            writer.putLinks(snapshot, large.links());
        }

        Counted<List<TraceabilityLink>> kinds = counting(database, store -> store.linksBetweenKinds(
                snapshot, Set.of(TraceabilityEntityKind.CHANGE), Set.of(TraceabilityRelationType.AFFECTS),
                Set.of(TraceabilityEntityKind.REQUIREMENT)));
        Counted<List<TraceabilityLink>> everything = counting(database,
                store -> store.linksBetweenKinds(snapshot, Set.of(), Set.of(), Set.of()));
        Counted<Set<DomainIdentity>> identities = counting(database,
                store -> store.identitiesWithAnyLink(snapshot, TraceabilityEntityKind.REQUIREMENT));
        Counted<List<TraceabilityLink>> onlyTheSmall = counting(database, store -> store.linksBetweenKinds(
                snapshot, Set.of(TraceabilityEntityKind.CHANGE), Set.of(TraceabilityRelationType.AFFECTS),
                Set.of(TraceabilityEntityKind.REQUIREMENT)));

        assertEquals(SMALL + LARGE, kinds.result().size());
        assertEquals(small.outgoing().size() + large.outgoing().size() + small.incoming().size()
                + large.incoming().size(), everything.result().size());
        assertEquals(SMALL + LARGE + SMALL + LARGE, identities.result().size());
        assertEquals(STATEMENTS_OF_A_READ_THAT_RETURNS_LINKS, kinds.statements(),
                "a read of links prepares the read of the links and the read of their evidence, nothing else");
        assertEquals(STATEMENTS_OF_A_READ_THAT_RETURNS_LINKS, everything.statements());
        assertEquals(1, identities.statements(), "the identities are one statement");
        assertEquals(kinds.statements(), onlyTheSmall.statements());
        assertEquals(0, kinds.changesMade() + everything.changesMade() + identities.changesMade(),
                "a read writes nothing");
    }

    @Test
    void anEmptySetReadPreparesTheReadAndTheCheckThatTheSnapshotExists() throws Exception {
        Path database = tempDir.resolve("set-read-empty.db");
        KnowledgeSnapshotId snapshot = snapshot(database);

        Counted<List<TraceabilityLink>> links = counting(database,
                store -> store.linksBetweenKinds(snapshot, Set.of(), Set.of(), Set.of()));
        Counted<Set<DomainIdentity>> identities = counting(database,
                store -> store.identitiesWithAnyLink(snapshot, TraceabilityEntityKind.REQUIREMENT));

        assertEquals(List.of(), links.result());
        assertEquals(2, links.statements());
        assertEquals(Set.of(), identities.result());
        assertEquals(2, identities.statements());
    }

    private record Counted<T>(T result, int statements, long changesMade) {
    }

    /** One hub, linked to {@code count} others and from {@code count} others, each link with the given evidence. */
    private record Fan(TraceabilityEntityRef hub, List<TraceabilityLink> outgoing, List<TraceabilityLink> incoming) {
        List<TraceabilityLink> links() {
            List<TraceabilityLink> all = new ArrayList<>(outgoing);
            all.addAll(incoming);
            return all;
        }
    }

    private static Fan fan(int count, int evidencePerLink) {
        TraceabilityEntityRef hub = new TraceabilityEntityRef(TraceabilityEntityKind.CHANGE, DomainIdentity.generate());
        List<TraceabilityLink> outgoing = new ArrayList<>();
        List<TraceabilityLink> incoming = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            outgoing.add(link(hub, new TraceabilityEntityRef(
                    TraceabilityEntityKind.REQUIREMENT, DomainIdentity.generate()), evidencePerLink));
        }
        for (int index = 0; index < count; index++) {
            incoming.add(new TraceabilityLink(
                    TraceabilityLinkId.generate(),
                    new TraceabilityEntityRef(TraceabilityEntityKind.REQUIREMENT, DomainIdentity.generate()),
                    TraceabilityRelationType.SATISFIES,
                    hub,
                    TraceabilityLinkOrigin.DERIVED,
                    TraceabilityResolutionState.RESOLVED,
                    Optional.empty(),
                    evidence(evidencePerLink),
                    T0.plusSeconds(index)));
        }
        return new Fan(hub, outgoing, incoming);
    }

    private static TraceabilityLink link(TraceabilityEntityRef source, TraceabilityEntityRef target, int evidenceCount) {
        return new TraceabilityLink(
                TraceabilityLinkId.generate(),
                source,
                TraceabilityRelationType.AFFECTS,
                target,
                TraceabilityLinkOrigin.DERIVED,
                TraceabilityResolutionState.RESOLVED,
                Optional.empty(),
                evidence(evidenceCount),
                T0);
    }

    private static Set<EvidenceId> evidence(int count) {
        Set<EvidenceId> evidence = new HashSet<>();
        while (evidence.size() < count) {
            evidence.add(EvidenceId.generate());
        }
        return evidence;
    }

    private static List<TraceabilityLink> sortedById(List<TraceabilityLink> links) {
        return links.stream().sorted(Comparator.comparing(found -> found.id().toString())).toList();
    }

    private static <T> Counted<T> counting(Path database, Function<SqliteTraceabilityStore, T> read) throws Exception {
        AtomicInteger prepared = new AtomicInteger();
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            Connection counting = (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class},
                    (proxy, method, arguments) -> {
                        if (method.getName().equals("prepareStatement")) {
                            prepared.incrementAndGet();
                        }
                        try {
                            return method.invoke(real, arguments);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
            T result = read.apply(new SqliteTraceabilityStore(counting));
            try (Statement statement = real.createStatement();
                 ResultSet changes = statement.executeQuery("SELECT total_changes()")) {
                assertTrue(changes.next());
                return new Counted<>(result, prepared.get(), changes.getLong(1));
            }
        }
    }

    private static KnowledgeSnapshotId snapshot(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database)) {
            snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
            snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY,
                    Optional.of("revision"), T0));
        }
        return snapshotId;
    }
}
