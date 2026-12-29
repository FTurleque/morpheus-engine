package com.morpheus.provider.openspec;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.read.ProviderIngestionLimitException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;

/**
 * Refuses a workspace directory reached by a link before it is enumerated, and a document reached by one before
 * anything is asked about it (ADR-0157).
 *
 * <p>The refusal names the first link of the path and nothing else: its text is the same whether the target is a
 * directory, a file, unreadable or absent, because each difference would tell the author of the link something about
 * the machine. {@link SafeWorkspaceFileResolver} then decides for the whole path.</p>
 */
final class OpenSpecDirectoryBoundary {
    private static final String LINK_REFUSAL = "symbolic workspace path is not allowed";

    private OpenSpecDirectoryBoundary() {
    }

    /** What is done with a directory between its two checks. */
    @FunctionalInterface
    interface Enumeration<T> {
        T of(Path directory) throws IOException;
    }

    /** True when a read of {@code directory} must be attempted: a directory is there, or a link is on the way to it. */
    static boolean holdsDirectoryOrLink(Path workspaceRoot, Path directory) {
        return firstLink(workspaceRoot, directory).isPresent() || Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS);
    }

    /** The same question for an entry of a directory already checked, answered without its ancestors. */
    static boolean isDirectoryOrLink(Path entry) {
        return Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS) || isLink(entry);
    }

    /**
     * True when a regular file is at {@code document}. A link at its name or on the way to it is refused first: the
     * type of its target would decide between a refusal and an absence.
     */
    static boolean holdsDocument(Path workspaceRoot, Path document) {
        refuseLink(workspaceRoot, document);
        return Files.isRegularFile(document);
    }

    /** True for a symbolic link and for a Windows junction, broken ones included. */
    static boolean isLink(Path entry) {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException absent) {
            return false;
        }
        if (attributes.isSymbolicLink()) {
            return true;
        }
        // Windows reports a junction as a directory that is also "other", as it does a directory of a synchronized
        // folder, which leads nowhere else.
        if (!attributes.isDirectory() || !attributes.isOther()) {
            return false;
        }
        try {
            return !entry.toRealPath(LinkOption.NOFOLLOW_LINKS).equals(entry.toRealPath());
        } catch (IOException unresolved) {
            return true;
        }
    }

    /**
     * Enumerates {@code directory} between two checks, for Java opens no directory relative to another: a directory
     * replaced by a link meanwhile is refused, and what was enumerated, or the failure it ended in, is dropped. A link
     * put in place and removed again between the two checks stays unseen.
     */
    static <T> T enumerate(Path workspaceRoot, Path directory, Enumeration<T> enumeration) throws IOException {
        requireUnlinked(workspaceRoot, directory);
        T enumerated;
        try {
            enumerated = enumeration.of(directory);
        } catch (ProviderIngestionLimitException limit) {
            requireUnlinked(workspaceRoot, directory);
            throw limit;
        } catch (IOException | RuntimeException failure) {
            requireUnlinked(workspaceRoot, directory);
            throw failure;
        }
        requireUnlinked(workspaceRoot, directory);
        return enumerated;
    }

    /** The attributed refusal of {@code directory}, or nothing when it is a directory no link leads to. */
    static Optional<RuntimeException> refusal(Path workspaceRoot, Path directory) {
        try {
            requireUnlinked(workspaceRoot, directory);
            return Optional.empty();
        } catch (ProviderIngestionLimitException limit) {
            throw limit;
        } catch (RuntimeException failure) {
            return Optional.of(OpenSpecSourceAttribution.requireAttributed(failure));
        }
    }

    /** The refusal of the first link on the way to {@code entry}, itself included, or nothing when there is none. */
    static Optional<OpenSpecSourceAttribution.InvalidOpenSpecSource> linkRefusal(Path workspaceRoot, Path entry) {
        return firstLink(workspaceRoot, entry)
                .map(link -> OpenSpecSourceAttribution.refusedLink(workspaceRoot, link, LINK_REFUSAL));
    }

    private static void refuseLink(Path workspaceRoot, Path entry) {
        linkRefusal(workspaceRoot, entry).ifPresent(refusal -> {
            throw refusal;
        });
    }

    private static void requireUnlinked(Path workspaceRoot, Path directory) {
        refuseLink(workspaceRoot, directory);
        OpenSpecSourceAttribution.attribute(workspaceRoot, directory, () -> {
            try {
                SafeWorkspaceFileResolver.rootedAt(workspaceRoot).requireDirectory(workspaceRoot.relativize(directory));
            } catch (IOException unresolved) {
                throw new UncheckedIOException(unresolved);
            }
        });
    }

    /** The first link on the way from the root of the workspace to {@code entry}, itself included. */
    private static Optional<Path> firstLink(Path workspaceRoot, Path entry) {
        Path current = workspaceRoot;
        for (Path segment : workspaceRoot.relativize(entry)) {
            current = current.resolve(segment);
            if (isLink(current)) {
                return Optional.of(current);
            }
        }
        return Optional.empty();
    }
}
