package com.morpheus.application.quality;

import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityLink;
import com.morpheus.domain.traceability.TraceabilityRelationType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The requirements each change of a snapshot affects, from one read of the links of the snapshot. */
final class ChangeAffectedRequirements {
    private ChangeAffectedRequirements() {
    }

    /** The identities of the requirements each change affects, by change identity; a change without link is absent. */
    static Map<DomainIdentity, Set<DomainIdentity>> byChange(TraceabilityStore store, KnowledgeSnapshotId snapshotId) {
        Map<DomainIdentity, Set<DomainIdentity>> affected = new HashMap<>();
        for (TraceabilityLink link : store.linksBetweenKinds(
                snapshotId,
                Set.of(TraceabilityEntityKind.CHANGE),
                Set.of(TraceabilityRelationType.AFFECTS),
                Set.of(TraceabilityEntityKind.REQUIREMENT))) {
            affected.computeIfAbsent(link.source().identity(), ignored -> new HashSet<>())
                    .add(link.target().identity());
        }
        return Map.copyOf(affected);
    }
}
