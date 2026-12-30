package com.morpheus.cli.command;

import com.morpheus.application.store.ProjectStoreEntry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The local directory of a registered project, as the commands that read a workspace require it. */
final class ProjectWorkspace {
    private ProjectWorkspace() {
    }

    /** The workspace of {@code project}, whose root must be a {@code file:} one that is a directory. */
    static Path of(ProjectStoreEntry project) {
        if (!project.rootLocator().scheme().equals("file")) {
            throw CliFailure.state("CLI local workspace requires a file: project root");
        }
        return existingDirectory(Path.of(project.rootLocator().value()));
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
