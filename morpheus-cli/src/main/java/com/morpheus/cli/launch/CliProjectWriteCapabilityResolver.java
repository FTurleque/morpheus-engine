package com.morpheus.cli.launch;

import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityResolver;
import com.morpheus.application.lifecycle.mutation.RegisteredProjectWriteCapabilityResolver;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;

import java.nio.file.Path;
import java.util.Objects;

/** Composition-root resolver: only the provider a project was registered with, packaged by the launcher, may authorize writes. */
public final class CliProjectWriteCapabilityResolver implements ChangeWriteCapabilityResolver {
    private final Path databasePath;
    private final PublishableProviderCatalog providers;

    public CliProjectWriteCapabilityResolver(Path databasePath, PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    @Override
    public ChangeWriteCapabilityObservation resolve(ProjectSpecificationId projectId) {
        try (var projects = new SqliteSpecificationKnowledgeStore(databasePath)) {
            return new RegisteredProjectWriteCapabilityResolver(projects, providers).resolve(projectId);
        }
    }
}
