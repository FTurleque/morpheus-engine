package com.morpheus.cli.command;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * The project of a command that may leave {@code --project} out: the one the option names, or the only registered
 * project whose local root is the current directory or one of its ancestors.
 *
 * <p>The options are read by {@link #of}, before the command opens its store; the registered projects are read by
 * {@link #in}, and only when the option is absent. No candidate and several candidates are two usage refusals, and the
 * second names every candidate: nothing chooses between two projects, not even the depth of their roots. A command
 * that writes against an expected revision, asks for a confirmation or accepts {@code --portfolio} reads
 * {@code --project} itself and never calls this class.</p>
 */
final class CliProjectSelection {
    private static final String OPTION = "project";
    private static final String REQUIRED = "--project is required: ";

    private final Optional<ProjectSpecificationId> explicit;
    private final Optional<Path> currentDirectory;

    private CliProjectSelection(Optional<ProjectSpecificationId> explicit, Optional<Path> currentDirectory) {
        this.explicit = explicit;
        this.currentDirectory = currentDirectory;
    }

    /** What the options and the properties of the process say; the current directory is {@code user.dir}. */
    static CliProjectSelection of(CommandOptions options, Properties properties) {
        Objects.requireNonNull(properties, "properties");
        Optional<ProjectSpecificationId> explicit = options.optional(OPTION).map(ProjectSpecificationId::parse);
        Optional<Path> currentDirectory = Optional.ofNullable(properties.getProperty("user.dir")).map(Path::of);
        if (explicit.isEmpty() && currentDirectory.isEmpty()) {
            throw CliFailure.usage(REQUIRED + "the current directory is unknown");
        }
        return new CliProjectSelection(explicit, currentDirectory);
    }

    /** The project, which must be registered. */
    ProjectStoreEntry registeredIn(CliRuntime runtime) {
        return runtime.projects().requireProject(selectedIn(runtime));
    }

    ProjectSpecificationId in(CliRuntime runtime) {
        return registeredIn(runtime).id();
    }

    /** The project, which must be registered and have an ACTIVE snapshot. */
    ProjectSpecificationId publishedIn(CliRuntime runtime) {
        return runtime.projects().requireActiveSnapshot(selectedIn(runtime)).projectId();
    }

    private ProjectSpecificationId selectedIn(CliRuntime runtime) {
        return explicit.orElseGet(() -> among(runtime.snapshots().listProjects()));
    }

    ProjectSpecificationId among(List<ProjectStoreEntry> registered) {
        return explicit.orElseGet(() -> onlyProjectAround(currentDirectory.orElseThrow(), registered));
    }

    private static ProjectSpecificationId onlyProjectAround(Path directory, List<ProjectStoreEntry> registered) {
        Path located = ProjectWorkspace.located(directory);
        List<ProjectSpecificationId> candidates = registered.stream()
                .filter(project -> localRoot(project).map(ProjectWorkspace::located)
                        .filter(located::startsWith).isPresent())
                .map(ProjectStoreEntry::id)
                .sorted()
                .toList();
        if (candidates.isEmpty()) {
            throw CliFailure.usage(REQUIRED + "no registered project has the current directory " + directory
                    + " under its root");
        }
        if (candidates.size() > 1) {
            throw CliFailure.usage(REQUIRED + candidates.size() + " registered projects have the current directory "
                    + directory + " under their root: "
                    + candidates.stream().map(ProjectSpecificationId::toString).collect(Collectors.joining(", ")));
        }
        return candidates.getFirst();
    }

    /** The root as an absolute path of this platform; a root of another scheme or another platform has none. */
    private static Optional<Path> localRoot(ProjectStoreEntry project) {
        if (!project.rootLocator().scheme().equals("file")) {
            return Optional.empty();
        }
        try {
            return Optional.of(Path.of(project.rootLocator().value())).filter(Path::isAbsolute);
        } catch (InvalidPathException notAPathOfThisPlatform) {
            return Optional.empty();
        }
    }
}
