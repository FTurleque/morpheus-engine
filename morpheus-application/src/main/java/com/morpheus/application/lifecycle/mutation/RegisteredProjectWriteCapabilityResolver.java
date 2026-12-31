package com.morpheus.application.lifecycle.mutation;

import com.morpheus.application.provider.ProviderNotPackagedException;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderCapability;
import com.morpheus.domain.provider.ProviderProbeResult;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;

/** Resolves WRITE_CHANGE from a real probe of the provider the project was registered with, and of that one only. */
public final class RegisteredProjectWriteCapabilityResolver implements ChangeWriteCapabilityResolver {
    private final SpecificationKnowledgeStore projects;
    private final PublishableProviderCatalog catalog;

    public RegisteredProjectWriteCapabilityResolver(
            SpecificationKnowledgeStore projects,
            PublishableProviderCatalog catalog) {
        this.projects = Objects.requireNonNull(projects, "projects");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    @Override
    public ChangeWriteCapabilityObservation resolve(ProjectSpecificationId projectId) {
        Objects.requireNonNull(projectId, "projectId");
        var project = projects.findProject(projectId).orElse(null);
        if (project == null) {
            return ChangeWriteCapabilityObservation.denied("Project is not registered");
        }
        var root = project.rootLocator();
        if (!"file".equals(root.scheme())) {
            return ChangeWriteCapabilityObservation.denied(
                    "WRITE_CHANGE capability cannot be probed for non-file project root: " + root.scheme());
        }
        Path workspace;
        try {
            workspace = Path.of(root.value());
        } catch (InvalidPathException writtenOnAnotherPlatform) {
            return ChangeWriteCapabilityObservation.denied(
                    "WRITE_CHANGE capability cannot be probed: the registered project root is not a path of this platform");
        }
        PublishableProvider registered;
        try {
            registered = catalog.providerOf(project);
        } catch (ProviderNotPackagedException notPackaged) {
            return ChangeWriteCapabilityObservation.denied(
                    "WRITE_CHANGE is unavailable: " + notPackaged.getMessage());
        }

        ProviderProbeResult probe = registered.provider().probe(workspace);
        if (!probe.supported() || !probe.capabilities().contains(ProviderCapability.WRITE_CHANGE)) {
            return ChangeWriteCapabilityObservation.denied(
                    "The provider of this project does not explicitly expose WRITE_CHANGE: " + project.providerId());
        }
        return ChangeWriteCapabilityObservation.allowed(
                probe.providerId(),
                "Provider explicitly exposes WRITE_CHANGE: " + probe.providerId());
    }
}
