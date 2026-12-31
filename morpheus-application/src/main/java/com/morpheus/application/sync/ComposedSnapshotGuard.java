package com.morpheus.application.sync;

import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionStateStore;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Says whether an ACTIVE snapshot may be replaced by the content of the project provider alone: it may not when its
 * composition state names another provider that contributed content. A composition of the project provider alone loses
 * nothing.
 */
final class ComposedSnapshotGuard {
    private final CompositionStateStore compositions;

    ComposedSnapshotGuard(CompositionStateStore compositions) {
        this.compositions = Objects.requireNonNull(compositions, "compositions");
    }

    /** @throws ComposedSnapshotException when {@code active} holds the content of another provider */
    void requireReplaceable(Optional<KnowledgeSnapshotMetadata> active, ProviderId projectProvider) {
        active.ifPresent(snapshot -> {
            List<ProviderId> others = compositions.find(snapshot.id()).stream()
                    .flatMap(composition -> composition.providers().stream())
                    .filter(CompositionProviderState::available)
                    .map(CompositionProviderState::providerId)
                    .filter(contributor -> !contributor.equals(projectProvider))
                    .toList();
            if (!others.isEmpty()) {
                throw new ComposedSnapshotException(snapshot.projectId(), projectProvider, others);
            }
        });
    }
}
