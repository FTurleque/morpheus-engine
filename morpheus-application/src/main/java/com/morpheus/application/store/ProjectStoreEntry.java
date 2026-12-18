package com.morpheus.application.store;

import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

import java.util.Objects;

/**
 * Persisted project metadata: the identity, the root and the provider the project was registered with.
 *
 * <p>The provider is fixed by the registration and read back unchanged by every store: a sync and a change analysis
 * read the project through it, and the write capability of the project is resolved from it.</p>
 */
public record ProjectStoreEntry(ProjectSpecificationId id, SourceLocator rootLocator, ProviderId providerId) {
    public ProjectStoreEntry {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rootLocator, "rootLocator");
        Objects.requireNonNull(providerId, "providerId");
    }
}
