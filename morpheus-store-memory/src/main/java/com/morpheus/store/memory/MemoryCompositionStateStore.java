package com.morpheus.store.memory;

import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** In-memory M18 composition metadata store. */
public final class MemoryCompositionStateStore implements CompositionStateStore {
    private final Map<KnowledgeSnapshotId, CompositionSnapshotState> states = new LinkedHashMap<>();
    private final SpecificationKnowledgeStore snapshots;

    public MemoryCompositionStateStore(SpecificationKnowledgeStore snapshots) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
    }

    @Override
    public synchronized void save(CompositionSnapshotState state) {
        Objects.requireNonNull(state, "state");
        if (snapshots.findSnapshot(state.snapshotId()).isEmpty()) {
            throw new KnowledgeStoreException("snapshot not found for composition state: " + state.snapshotId());
        }
        states.put(state.snapshotId(), state);
    }

    @Override
    public synchronized Optional<CompositionSnapshotState> find(KnowledgeSnapshotId snapshotId) {
        return Optional.ofNullable(states.get(Objects.requireNonNull(snapshotId, "snapshotId")));
    }
}
