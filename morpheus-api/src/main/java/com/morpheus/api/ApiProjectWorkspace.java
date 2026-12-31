package com.morpheus.api;

import com.morpheus.application.provider.RegisteredWorkspace;
import com.morpheus.application.store.ProjectStoreEntry;

import java.nio.file.Path;
import java.util.Optional;

/**
 * The directory of a registered project, as the services of this adapter that read one require it: the roots a remote
 * server allows apply to it here, and no other class of the adapter asks the application for it.
 */
final class ApiProjectWorkspace {
    private ApiProjectWorkspace() {
    }

    /**
     * The directory of {@code project}, that the roots allow. They admit the path before its existence is looked at: a
     * remote caller would otherwise learn from the status which directories the server holds outside them.
     */
    static Path of(ProjectStoreEntry project, Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots) {
        Path workspace = RegisteredWorkspace.directoryOf(project,
                directory -> allowedWorkspaceRoots.ifPresent(policy -> policy.requireInsideRoots(directory)));
        return allowedWorkspaceRoots
                .map(policy -> policy.requireAllowedDirectory(workspace))
                .orElse(workspace);
    }
}
