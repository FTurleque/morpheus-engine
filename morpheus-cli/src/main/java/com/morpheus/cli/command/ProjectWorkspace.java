package com.morpheus.cli.command;

import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The local directory of a registered project, as the commands that read a workspace require it. */
final class ProjectWorkspace {
    private ProjectWorkspace() {
    }

    /** The workspace of {@code projectId}, which must be registered with a {@code file:} root that is a directory. */
    static Path of(CliRuntime runtime, ProjectSpecificationId projectId) {
        ProjectStoreEntry project = runtime.snapshots().findProject(projectId)
                .orElseThrow(() -> CliFailure.notFound("project not found: " + projectId));
        if (!project.rootLocator().scheme().equals("file")) {
            throw CliFailure.state("CLI local workspace requires a file: project root");
        }
        return existingDirectory(Path.of(project.rootLocator().value()));
    }

    /** The provider {@code projectId} was registered with, which the launcher must package to read the project. */
    static PublishableProvider providerOf(
            CliRuntime runtime, PublishableProviderCatalog catalog, ProjectSpecificationId projectId) {
        ProjectStoreEntry project = runtime.snapshots().findProject(projectId)
                .orElseThrow(() -> CliFailure.notFound("project not found: " + projectId));
        return catalog.providerOf(project);
    }

    /**
     * Where {@code path} leads: its real path, links and junctions followed, in the case the file system gives its
     * names. A path that cannot be followed, because it no longer exists or may not be read, is its own absolute path.
     */
    static Path located(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException notFollowed) {
            return path.toAbsolutePath().normalize();
        }
    }

    static Path existingDirectory(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        if (!Files.isDirectory(absolute)) {
            throw CliFailure.usage("workspace is not a directory: " + absolute);
        }
        return absolute;
    }
}
