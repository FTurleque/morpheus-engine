package com.morpheus.store.memory;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityRelationType;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/** Reference in-memory adapter for snapshot-scoped traceability persistence. */
public final class MemoryTraceabilityStore implements TraceabilityStore {
    private final SpecificationKnowledgeStore snapshots;
    private final Map<TraceabilityLinkId, TraceabilityLink> definitions = new HashMap<>();
    private final Map<KnowledgeSnapshotId, Set<TraceabilityLinkId>> memberships = new HashMap<>();

    public MemoryTraceabilityStore(SpecificationKnowledgeStore snapshots) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
    }

    @Override
    public synchronized void putLink(KnowledgeSnapshotId snapshotId, TraceabilityLink link) {
        requireSnapshot(snapshotId);
        Objects.requireNonNull(link, "link");

        TraceabilityLink existing = definitions.get(link.id());
        if (existing != null && !existing.equals(link)) {
            throw new KnowledgeStoreException("traceability link identity collision: " + link.id());
        }
        definitions.putIfAbsent(link.id(), link);
        memberships.computeIfAbsent(snapshotId, ignored -> new HashSet<>()).add(link.id());
    }

    /** Validates the whole batch before storing any of it, so that a refused batch leaves nothing behind. */
    @Override
    public synchronized void putLinks(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> links) {
        List<TraceabilityLink> batch = List.copyOf(Objects.requireNonNull(links, "links"));
        if (batch.isEmpty()) {
            return;
        }
        requireSnapshot(snapshotId);
        Map<TraceabilityLinkId, TraceabilityLink> accepted = new LinkedHashMap<>();
        for (TraceabilityLink link : batch) {
            TraceabilityLink known = accepted.getOrDefault(link.id(), definitions.get(link.id()));
            if (known != null && !known.equals(link)) {
                throw new KnowledgeStoreException("traceability link identity collision: " + link.id());
            }
            accepted.put(link.id(), link);
        }
        accepted.forEach(definitions::putIfAbsent);
        memberships.computeIfAbsent(snapshotId, ignored -> new HashSet<>()).addAll(accepted.keySet());
    }

    @Override
    public synchronized Optional<TraceabilityLink> findLink(
            KnowledgeSnapshotId snapshotId,
            TraceabilityLinkId linkId) {
        requireSnapshot(snapshotId);
        Objects.requireNonNull(linkId, "linkId");
        if (!memberships.getOrDefault(snapshotId, Set.of()).contains(linkId)) {
            return Optional.empty();
        }
        return Optional.ofNullable(definitions.get(linkId));
    }

    @Override
    public synchronized List<TraceabilityLink> outgoing(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef source,
            Set<TraceabilityRelationType> relationTypes) {
        requireSnapshot(snapshotId);
        Objects.requireNonNull(source, "source");
        Set<TraceabilityRelationType> filter = immutableFilter(relationTypes);
        return links(snapshotId).stream()
                .filter(link -> link.source().equals(source))
                .filter(link -> filter.isEmpty() || filter.contains(link.relationType()))
                .sorted((left, right) -> left.id().compareTo(right.id()))
                .toList();
    }

    @Override
    public synchronized List<TraceabilityLink> incoming(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef target,
            Set<TraceabilityRelationType> relationTypes) {
        requireSnapshot(snapshotId);
        Objects.requireNonNull(target, "target");
        Set<TraceabilityRelationType> filter = immutableFilter(relationTypes);
        return links(snapshotId).stream()
                .filter(link -> link.target().equals(target))
                .filter(link -> filter.isEmpty() || filter.contains(link.relationType()))
                .sorted((left, right) -> left.id().compareTo(right.id()))
                .toList();
    }

    @Override
    public synchronized SortedSet<DomainIdentity> identitiesWithAnyLink(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityKind kind) {
        requireSnapshot(snapshotId);
        Objects.requireNonNull(kind, "kind");
        SortedSet<DomainIdentity> identities = new TreeSet<>();
        for (TraceabilityLink link : links(snapshotId)) {
            if (link.source().kind() == kind) {
                identities.add(link.source().identity());
            }
            if (link.target().kind() == kind) {
                identities.add(link.target().identity());
            }
        }
        return Collections.unmodifiableSortedSet(identities);
    }

    @Override
    public synchronized List<TraceabilityLink> linksBetweenKinds(
            KnowledgeSnapshotId snapshotId,
            Set<TraceabilityEntityKind> sourceKinds,
            Set<TraceabilityRelationType> relationTypes,
            Set<TraceabilityEntityKind> targetKinds) {
        requireSnapshot(snapshotId);
        Set<TraceabilityEntityKind> sources = Set.copyOf(Objects.requireNonNull(sourceKinds, "sourceKinds"));
        Set<TraceabilityRelationType> relations = immutableFilter(relationTypes);
        Set<TraceabilityEntityKind> targets = Set.copyOf(Objects.requireNonNull(targetKinds, "targetKinds"));
        return links(snapshotId).stream()
                .filter(link -> sources.isEmpty() || sources.contains(link.source().kind()))
                .filter(link -> relations.isEmpty() || relations.contains(link.relationType()))
                .filter(link -> targets.isEmpty() || targets.contains(link.target().kind()))
                .sorted((left, right) -> left.id().compareTo(right.id()))
                .toList();
    }

    private List<TraceabilityLink> links(KnowledgeSnapshotId snapshotId) {
        return memberships.getOrDefault(snapshotId, Set.of()).stream()
                .map(definitions::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private Set<TraceabilityRelationType> immutableFilter(Set<TraceabilityRelationType> relationTypes) {
        return Set.copyOf(Objects.requireNonNull(relationTypes, "relationTypes"));
    }

    private void requireSnapshot(KnowledgeSnapshotId snapshotId) {
        Objects.requireNonNull(snapshotId, "snapshotId");
        if (snapshots.findSnapshot(snapshotId).isEmpty()) {
            throw new KnowledgeStoreException("snapshot not found for traceability link: " + snapshotId);
        }
    }
}
