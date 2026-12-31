package com.morpheus.application.sync;

import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** The composition states of the snapshots, counted as they are saved; {@code beforeSave} may refuse one. */
final class ComposedSnapshots implements CompositionStateStore {
    private final Map<KnowledgeSnapshotId, CompositionSnapshotState> states = new LinkedHashMap<>();
    Consumer<CompositionSnapshotState> beforeSave = state -> { };
    int saved;

    void composedOf(KnowledgeSnapshotId snapshotId, String... providers) {
        save(new CompositionSnapshotState(snapshotId, new ProviderId(providers[0]),
                Arrays.stream(providers).map(provider -> contribution(provider, true)).toList(), List.of()));
    }

    void composedWithAnAbsent(KnowledgeSnapshotId snapshotId, String provider, String absent) {
        save(new CompositionSnapshotState(snapshotId, new ProviderId(provider),
                List.of(contribution(provider, true), contribution(absent, false)), List.of()));
    }

    private static CompositionProviderState contribution(String provider, boolean available) {
        return new CompositionProviderState(new ProviderId(provider), 1, available, available, 0);
    }

    @Override
    public void save(CompositionSnapshotState state) {
        beforeSave.accept(state);
        saved++;
        states.put(state.snapshotId(), state);
    }

    @Override
    public Optional<CompositionSnapshotState> find(KnowledgeSnapshotId snapshotId) {
        return Optional.ofNullable(states.get(snapshotId));
    }
}
