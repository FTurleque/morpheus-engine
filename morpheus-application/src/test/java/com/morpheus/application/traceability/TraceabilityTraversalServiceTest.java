package com.morpheus.application.traceability;

import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityLinkOrigin;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import com.morpheus.domain.traceability.TraceabilityResolutionState;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A traversal stops at its node budget and at its link budget, says which one stopped it in the vocabulary of the
 * portfolio traversal, and reports the same subgraph each time it runs.
 *
 * <p>The store is a table written for this test and reduced to the two reads the traversal makes, {@code outgoing}
 * and {@code incoming}: a traversal that came to read anything else would fail here instead of passing on a store
 * that answers it.</p>
 */
class TraceabilityTraversalServiceTest {
    private static final Instant T0 = Instant.parse("2026-11-17T08:00:00Z");
    private static final int MAX_NODES = TraceabilityTraversalService.MAX_NODES;
    private static final int MAX_LINKS = TraceabilityTraversalService.MAX_LINKS;
    private static final KnowledgeSnapshotId SNAPSHOT = KnowledgeSnapshotId.generate();

    private final LinkTable table = new LinkTable();
    private final TraceabilityTraversalService service = new TraceabilityTraversalService(table);

    @Test
    void aStarWiderThanTheNodeBudgetStopsAtTheBudgetAndNamesIt() {
        TraceabilityEntityRef start = ref(TraceabilityEntityKind.REQUIREMENT);
        star(start, MAX_NODES + 4);

        TraceabilitySubgraph graph = outgoing(start);

        assertEquals(Optional.of("NODE_BUDGET_REACHED:" + MAX_NODES), graph.truncationReason());
        assertTrue(graph.truncated());
        assertEquals(MAX_NODES, graph.nodes().size());
        assertEquals(MAX_NODES - 1, graph.links().size());
        Set<TraceabilityEntityRef> nodes = new HashSet<>(graph.nodes());
        assertTrue(graph.links().stream().allMatch(link -> nodes.contains(link.target())),
                "a truncated subgraph carries no link to a node it does not contain");
    }

    @Test
    void aStarThatFillsTheNodeBudgetExactlyIsNotTruncated() {
        TraceabilityEntityRef start = ref(TraceabilityEntityKind.REQUIREMENT);
        star(start, MAX_NODES - 1);

        TraceabilitySubgraph graph = outgoing(start);

        assertEquals(Optional.empty(), graph.truncationReason());
        assertEquals(MAX_NODES, graph.nodes().size());
        assertEquals(MAX_NODES - 1, graph.links().size());
    }

    @Test
    void moreParallelLinksThanTheLinkBudgetStopAtTheBudgetAndNameIt() {
        TraceabilityEntityRef start = ref(TraceabilityEntityKind.REQUIREMENT);
        TraceabilityEntityRef end = ref(TraceabilityEntityKind.CHANGE);
        parallel(start, end, MAX_LINKS + 5);

        TraceabilitySubgraph graph = outgoing(start);

        assertEquals(Optional.of("LINK_BUDGET_REACHED:" + MAX_LINKS), graph.truncationReason());
        assertTrue(graph.truncated());
        assertEquals(MAX_LINKS, graph.links().size());
        assertEquals(2, graph.nodes().size());
    }

    @Test
    void parallelLinksThatFillTheLinkBudgetExactlyAreNotTruncated() {
        TraceabilityEntityRef start = ref(TraceabilityEntityKind.REQUIREMENT);
        parallel(start, ref(TraceabilityEntityKind.CHANGE), MAX_LINKS);

        TraceabilitySubgraph graph = outgoing(start);

        assertEquals(Optional.empty(), graph.truncationReason());
        assertEquals(MAX_LINKS, graph.links().size());
    }

    @Test
    void aGraphUnderBothBudgetsReportsNoTruncation() {
        TraceabilityEntityRef a = ref(TraceabilityEntityKind.REQUIREMENT);
        TraceabilityEntityRef b = ref(TraceabilityEntityKind.CHANGE);
        TraceabilityEntityRef c = ref(TraceabilityEntityKind.DESIGN_DECISION);
        table.add(link(a, b));
        table.add(link(b, c));

        TraceabilitySubgraph graph = outgoing(a, 2);

        assertEquals(Optional.empty(), graph.truncationReason());
        assertFalse(graph.truncated());
        assertEquals(3, graph.nodes().size());
        assertEquals(2, graph.links().size());
    }

    @Test
    void theSameTraversalReportsTheSameSubgraphEachTimeItRuns() {
        TraceabilityEntityRef wide = ref(TraceabilityEntityKind.REQUIREMENT);
        star(wide, MAX_NODES + 4);
        TraceabilityEntityRef start = ref(TraceabilityEntityKind.CHANGE);
        parallel(start, ref(TraceabilityEntityKind.DESIGN_DECISION), MAX_LINKS + 5);

        assertEquals(outgoing(wide), outgoing(wide), "the node budget");
        assertEquals(outgoing(start), outgoing(start), "the link budget");
    }

    @Test
    void anExplainedTraversalStoppedByTheNodeBudgetExplainsOnlyTheNodesItReported() {
        TraceabilityEntityRef start = ref(TraceabilityEntityKind.REQUIREMENT);
        star(start, MAX_NODES + 4);

        ExplainedTraversal explained = service.traverseExplained(
                SNAPSHOT, start, 1, TraceabilityTraversalDirection.OUTGOING, Set.of());

        assertEquals(Optional.of("NODE_BUDGET_REACHED:" + MAX_NODES), explained.subgraph().truncationReason());
        assertEquals(MAX_NODES - 1, explained.paths().size());
        assertTrue(explained.subgraph().nodes().containsAll(explained.paths().keySet()));
    }

    private TraceabilitySubgraph outgoing(TraceabilityEntityRef start) {
        return outgoing(start, 1);
    }

    private TraceabilitySubgraph outgoing(TraceabilityEntityRef start, int depth) {
        return service.traverse(SNAPSHOT, start, depth, TraceabilityTraversalDirection.OUTGOING, Set.of());
    }

    private void star(TraceabilityEntityRef start, int leaves) {
        for (int index = 0; index < leaves; index++) {
            table.add(link(start, ref(TraceabilityEntityKind.IMPLEMENTATION_TASK)));
        }
    }

    private void parallel(TraceabilityEntityRef source, TraceabilityEntityRef target, int links) {
        for (int index = 0; index < links; index++) {
            table.add(link(source, target));
        }
    }

    private static TraceabilityEntityRef ref(TraceabilityEntityKind kind) {
        return new TraceabilityEntityRef(kind, DomainIdentity.generate());
    }

    private static TraceabilityLink link(TraceabilityEntityRef source, TraceabilityEntityRef target) {
        return new TraceabilityLink(
                TraceabilityLinkId.generate(),
                source,
                TraceabilityRelationType.RELATED_TO,
                target,
                TraceabilityLinkOrigin.DERIVED,
                TraceabilityResolutionState.RESOLVED,
                Optional.empty(),
                Set.of(EvidenceId.generate()),
                T0);
    }

    private static final class LinkTable implements TraceabilityStore {
        private final Map<TraceabilityEntityRef, List<TraceabilityLink>> bySource = new HashMap<>();
        private final Map<TraceabilityEntityRef, List<TraceabilityLink>> byTarget = new HashMap<>();

        void add(TraceabilityLink link) {
            bySource.computeIfAbsent(link.source(), ignored -> new ArrayList<>()).add(link);
            byTarget.computeIfAbsent(link.target(), ignored -> new ArrayList<>()).add(link);
        }

        @Override
        public List<TraceabilityLink> outgoing(
                KnowledgeSnapshotId snapshotId, TraceabilityEntityRef source, Set<TraceabilityRelationType> relationTypes) {
            return bySource.getOrDefault(source, List.of());
        }

        @Override
        public List<TraceabilityLink> incoming(
                KnowledgeSnapshotId snapshotId, TraceabilityEntityRef target, Set<TraceabilityRelationType> relationTypes) {
            return byTarget.getOrDefault(target, List.of());
        }

        @Override public SortedSet<DomainIdentity> identitiesWithAnyLink(KnowledgeSnapshotId id, TraceabilityEntityKind kind) {
            throw new UnsupportedOperationException("not read by this test");
        }

        @Override public List<TraceabilityLink> linksBetweenKinds(KnowledgeSnapshotId id,
                Set<TraceabilityEntityKind> sourceKinds, Set<TraceabilityRelationType> relationTypes,
                Set<TraceabilityEntityKind> targetKinds) {
            throw new UnsupportedOperationException("not read by this test");
        }

        @Override
        public void putLink(KnowledgeSnapshotId snapshotId, TraceabilityLink link) {
            throw new UnsupportedOperationException("a traversal does not write");
        }

        @Override
        public void putLinks(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> links) {
            throw new UnsupportedOperationException("a traversal does not write");
        }

        @Override
        public Optional<TraceabilityLink> findLink(KnowledgeSnapshotId snapshotId, TraceabilityLinkId linkId) {
            throw new UnsupportedOperationException("a traversal reads no link by identity");
        }
    }
}
