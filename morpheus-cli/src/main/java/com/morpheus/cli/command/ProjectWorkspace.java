package com.morpheus.cli.command;

import com.morpheus.application.provider.RegisteredWorkspace;
import com.morpheus.application.provider.RegisteredWorkspaceUnavailableException;
import com.morpheus.application.store.ProjectStoreEntry;

import java.io.IOError;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The local directory of a registered project, as the commands that read a workspace require it. */
final class ProjectWorkspace {
    private ProjectWorkspace() {
    }

    /**
     * The directory {@code project} is read from. The refusal also says the registered root: the caller of the CLI owns
     * the machine, and learns from it which directory to put back.
     */
    static Path of(ProjectStoreEntry project) {
        try {
            return RegisteredWorkspace.directoryOf(project);
        } catch (RegisteredWorkspaceUnavailableException refused) {
            throw CliFailure.state(refused.getMessage() + "; registered root: " + refused.registeredRoot().value());
        }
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

    /** The directory the caller gave: a path that leads to none is a mistake of the call. */
    static Path existingDirectory(Path path) {
        Path absolute;
        try {
            absolute = path.toAbsolutePath().normalize();
        } catch (IOError driveNotMounted) {
            // Windows resolves Q:x against the current directory of drive Q.
            throw CliFailure.usage("workspace is not a directory: " + path);
        }
        if (!Files.isDirectory(absolute)) {
            throw CliFailure.usage("workspace is not a directory: " + absolute);
        }
        return absolute;
    }
}
