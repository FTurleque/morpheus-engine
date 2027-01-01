package com.morpheus.api;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Canonical allowlist separating remote WRITE authority from the server process filesystem authority. */
public final class AllowedWorkspaceRoots {
    private final List<AllowedRoot> roots;

    private AllowedWorkspaceRoots(List<AllowedRoot> roots) {
        this.roots = List.copyOf(roots);
    }

    public static AllowedWorkspaceRoots of(List<Path> configuredRoots) {
        Objects.requireNonNull(configuredRoots, "configuredRoots");
        if (configuredRoots.isEmpty()) {
            throw new IllegalArgumentException("remote workspace roots must contain at least one server-configured directory");
        }
        List<AllowedRoot> canonical = new ArrayList<>();
        for (Path configured : configuredRoots) {
            Objects.requireNonNull(configured, "workspace root");
            Path lexical = configured.toAbsolutePath().normalize();
            if (Files.isSymbolicLink(lexical) || !Files.isDirectory(lexical, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("remote workspace root must be a real directory: " + lexical);
            }
            try {
                Path real = lexical.toRealPath();
                if (canonical.stream().noneMatch(root -> root.real().equals(real))) {
                    canonical.add(AllowedRoot.capture(lexical, real));
                }
            } catch (IOException failure) {
                throw new IllegalArgumentException("cannot canonicalize remote workspace root", failure);
            }
        }
        return new AllowedWorkspaceRoots(canonical.stream()
                .sorted(Comparator.comparing(root -> root.real().toString()))
                .toList());
    }

    /**
     * Refuses a directory this policy would refuse wherever it leads: outside the roots, or reached through a link.
     * Its absence is not refused, and a directory outside the roots is refused without any access to it, so that a
     * caller learns nothing of it.
     *
     * <p>It decides what may be asked about {@code directory}, not what may be read:
     * {@link #requireAllowedDirectory(Path)} still decides that, once the directory is known to exist. One root that
     * admits the directory is enough: another may hold it only through the link the first was configured with.</p>
     */
    void requireInsideRoots(Path directory) {
        // Windows resolves such a path against its drive, and fails with an Error when that drive is not mounted.
        if (directory.getRoot() != null && !directory.isAbsolute()) {
            throw outsideTheRoots();
        }
        Path lexical = directory.toAbsolutePath().normalize();
        IllegalArgumentException refusal = null;
        for (AllowedRoot root : roots) {
            if (!root.lexicallyHolds(lexical)) {
                continue;
            }
            try {
                root.admit(lexical);
                return;
            } catch (IOException failure) {
                refusal = new IllegalArgumentException("cannot canonicalize requested workspace", failure);
            } catch (IllegalArgumentException refused) {
                refusal = refused;
            }
        }
        throw refusal == null ? outsideTheRoots() : refusal;
    }

    /**
     * The real path of a directory that may be read. A path outside the roots is refused by its text alone: looking for
     * it first would tell a remote caller what the server holds there, and make Windows contact the host of a UNC path.
     */
    public Path requireAllowedDirectory(Path requested) {
        Objects.requireNonNull(requested, "requested");
        for (Path component : requested) {
            if (component.toString().equals("..")) {
                throw new IllegalArgumentException("workspace traversal is not allowed");
            }
        }
        requireInsideRoots(requested);
        Path lexical = requested.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(lexical) || !Files.isDirectory(lexical, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("workspace must be an existing real directory");
        }
        try {
            Path real = lexical.toRealPath();
            AllowedRoot allowedRoot = roots.stream()
                    .filter(root -> root.lexicallyHolds(lexical))
                    .filter(root -> real.startsWith(root.real()))
                    .findFirst()
                    .orElseThrow(AllowedWorkspaceRoots::outsideTheRoots);
            allowedRoot.requireUnchanged();
            rejectSymbolicAncestors(allowedRoot.above(lexical), lexical);
            allowedRoot.requireUnchanged();
            return real;
        } catch (IOException failure) {
            throw new IllegalArgumentException("cannot canonicalize requested workspace", failure);
        }
    }

    public Path requireAllowedDirectory(String requested) {
        if (requested == null || requested.isBlank()) {
            throw new IllegalArgumentException("workspace is required");
        }
        try {
            return requireAllowedDirectory(Path.of(requested.trim()));
        } catch (java.nio.file.InvalidPathException failure) {
            throw new IllegalArgumentException("workspace is not a valid path", failure);
        }
    }

    public List<Path> roots() {
        return roots.stream().map(AllowedRoot::real).toList();
    }

    private static IllegalArgumentException outsideTheRoots() {
        return new IllegalArgumentException("workspace is outside the server-configured allowed roots");
    }

    private void rejectSymbolicAncestors(Path root, Path candidate) throws IOException {
        Path current = root;
        for (Path component : root.relativize(candidate)) {
            current = current.resolve(component);
            Path noFollow = current.toRealPath(LinkOption.NOFOLLOW_LINKS);
            Path followed = current.toRealPath();
            if (Files.isSymbolicLink(current) || !noFollow.equals(followed)) {
                throw symbolicPath();
            }
        }
    }

    private static IllegalArgumentException symbolicPath() {
        return new IllegalArgumentException("symbolic workspace path is not allowed");
    }

    private record AllowedRoot(Path lexical, Path real, RootIdentity identity) {
        private static AllowedRoot capture(Path lexical, Path real) throws IOException {
            return new AllowedRoot(lexical, real, RootIdentity.capture(real));
        }

        private boolean lexicallyHolds(Path directory) {
            return directory.startsWith(lexical) || directory.startsWith(real);
        }

        /**
         * Walks from this root down to {@code directory} and stops at the first component that is missing, below which
         * there is nothing to ask about, or that is an ordinary file. It refuses the first link and asks nothing below it.
         */
        private void admit(Path directory) throws IOException {
            Path root = above(directory);
            if (Files.notExists(real, LinkOption.NOFOLLOW_LINKS) && Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            requireUnchanged();
            if (!leadsTo(root, real)) {
                throw changedRoot();
            }
            Path current = root;
            for (Path component : root.relativize(directory)) {
                current = current.resolve(component);
                if (Files.notExists(current, LinkOption.NOFOLLOW_LINKS)) {
                    return;
                }
                if (Files.isSymbolicLink(current)
                        || !leadsTo(current, current.toRealPath(LinkOption.NOFOLLOW_LINKS))) {
                    throw symbolicPath();
                }
                if (Files.isRegularFile(current, LinkOption.NOFOLLOW_LINKS)) {
                    return;
                }
            }
        }

        /** Whether following {@code path} arrives at {@code expected}; a junction or an alias may lead to nothing. */
        private static boolean leadsTo(Path path, Path expected) throws IOException {
            try {
                return path.toRealPath().equals(expected);
            } catch (NoSuchFileException leadsNowhere) {
                return false;
            }
        }

        /** This root, spelled as {@code directory} spells it. */
        private Path above(Path directory) {
            return directory.startsWith(lexical) ? lexical : real;
        }

        /**
         * The message names the condition, not the root.
         *
         * <p>This check runs while serving a request, and the remote facade renders an IllegalArgumentException
         * as a 400 carrying its message. Naming the root would publish a server-configured absolute pathname to a
         * caller who cannot select it; the operator resolving this reads the server's own configuration, where
         * the set of roots is already listed.</p>
         */
        private void requireUnchanged() throws IOException {
            if (!Files.isDirectory(real, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(real)
                    || !identity.matches(RootIdentity.capture(real))) {
                throw changedRoot();
            }
        }

        private static IllegalArgumentException changedRoot() {
            return new IllegalArgumentException("a server-configured workspace root changed after startup");
        }
    }

    private record RootIdentity(Object fileKey, String owner, FileTime creationTime) {
        private static RootIdentity capture(Path directory) throws IOException {
            BasicFileAttributes attributes = Files.readAttributes(
                    directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return new RootIdentity(attributes.fileKey(), owner(directory), attributes.creationTime());
        }

        private boolean matches(RootIdentity current) {
            if (fileKey != null || current.fileKey != null) {
                return Objects.equals(fileKey, current.fileKey) && Objects.equals(owner, current.owner);
            }
            return Objects.equals(owner, current.owner) && Objects.equals(creationTime, current.creationTime);
        }

        private static String owner(Path directory) throws IOException {
            try {
                UserPrincipal principal = Files.getOwner(directory, LinkOption.NOFOLLOW_LINKS);
                return principal == null ? null : principal.getName();
            } catch (UnsupportedOperationException unsupported) {
                return null;
            }
        }
    }
}
