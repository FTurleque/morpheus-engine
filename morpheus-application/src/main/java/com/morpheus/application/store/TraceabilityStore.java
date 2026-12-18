package com.morpheus.application.store;

import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityLinkId;
import com.morpheus.domain.traceability.TraceabilityRelationType;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;

/** Technology-neutral snapshot-scoped persistence port for traceability links. */
public interface TraceabilityStore {
    void putLink(KnowledgeSnapshotId snapshotId, TraceabilityLink link);

    /**
     * Persists one snapshot-scoped batch, all of it or none of it.
     *
     * <p>A link already defined identically joins the snapshot without being rewritten, and a link listed twice
     * identically is stored once. A different definition under an identity already used - in the store or earlier in
     * the batch - refuses the whole batch with a {@link KnowledgeStoreException} that names the identity, and nothing
     * of the batch is stored. There is no default: storing the links one by one is not this contract, since it keeps
     * the links that precede the one that refuses.</p>
     */
    void putLinks(KnowledgeSnapshotId snapshotId, List<TraceabilityLink> links);

    Optional<TraceabilityLink> findLink(KnowledgeSnapshotId snapshotId, TraceabilityLinkId linkId);

    List<TraceabilityLink> outgoing(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef source,
            Set<TraceabilityRelationType> relationTypes);

    List<TraceabilityLink> incoming(
            KnowledgeSnapshotId snapshotId,
            TraceabilityEntityRef target,
            Set<TraceabilityRelationType> relationTypes);

    /**
     * The identities of the given kind that are an end of at least one link of the snapshot, as source or as target
     * and whatever the relation, in one read. The set is ordered by identity and cannot be modified. A snapshot that
     * has no such link answers empty; an unknown snapshot is refused with a {@link KnowledgeStoreException} that
     * names it.
     */
    SortedSet<DomainIdentity> identitiesWithAnyLink(KnowledgeSnapshotId snapshotId, TraceabilityEntityKind kind);

    /**
     * The links of the snapshot whose source is of one of the given kinds, whose relation is one of the given types
     * and whose target is of one of the given kinds, with the whole of their evidence, in one read whatever the number
     * of links. A filter that is empty keeps every value, as the relation filter of {@link #outgoing} does. The links
     * are ordered by link identity. A snapshot that has no such link answers empty; an unknown snapshot is refused
     * with a {@link KnowledgeStoreException} that names it.
     */
    List<TraceabilityLink> linksBetweenKinds(
            KnowledgeSnapshotId snapshotId,
            Set<TraceabilityEntityKind> sourceKinds,
            Set<TraceabilityRelationType> relationTypes,
            Set<TraceabilityEntityKind> targetKinds);
}
