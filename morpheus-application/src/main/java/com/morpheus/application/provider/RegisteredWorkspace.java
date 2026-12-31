package com.morpheus.application.provider;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.store.ProjectStoreEntry;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The directory a registered project is read from. Every operation that reads the sources of a project asks for it
 * here, so that a registered root MORPHEUS can no longer read is the same refusal of state on every surface.
 *
 * <p>The path a caller gives, to register a project for instance, is not a registered root: its refusal stays with the
 * surface that received it.</p>
 */
public final class RegisteredWorkspace {
    private RegisteredWorkspace() {
    }

    /** The absolute, normalized directory of {@code project}, whose links are not followed. */
    public static Path directoryOf(ProjectStoreEntry project) {
        return directoryOf(project, anyDirectory -> { });
    }

    /**
     * The same directory for a surface that restricts where it may be: {@code admission} is given the path before
     * anything is asked about its existence, and refuses it by throwing. A path outside the restriction is then refused
     * alike whether a directory is there or not.
     */
    public static Path directoryOf(ProjectStoreEntry project, Consumer<Path> admission) {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(admission, "admission");
        if (!project.rootLocator().scheme().equals("file")) {
            throw RegisteredWorkspaceUnavailableException.notLocal(project);
        }
        Path directory = registeredPath(project);
        admission.accept(directory);
        if (!SafeWorkspaceFileResolver.isExistingDirectory(directory)) {
            throw RegisteredWorkspaceUnavailableException.gone(project);
        }
        return directory;
    }

    private static Path registeredPath(ProjectStoreEntry project) {
        try {
            return Path.of(project.rootLocator().value()).toAbsolutePath().normalize();
        } catch (InvalidPathException writtenOnAnotherPlatform) {
            // Not kept as the cause: its message is the registered path.
            throw RegisteredWorkspaceUnavailableException.gone(project);
        }
    }
}
