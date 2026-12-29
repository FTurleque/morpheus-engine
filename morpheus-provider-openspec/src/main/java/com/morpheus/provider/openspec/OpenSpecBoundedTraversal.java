package com.morpheus.provider.openspec;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** Bounded, no-follow workspace traversal shared by OpenSpec readers. */
final class OpenSpecBoundedTraversal {
    static final int MAX_DEPTH = 64;
    static final int MAX_VISITED_ENTRIES = 8_192;
    static final String LINK_REFUSAL = "OpenSpec traversal refuses symbolic link";

    private OpenSpecBoundedTraversal() {
    }

    /** A link met under the root, or the root itself. */
    static final class LinkMetException extends IllegalArgumentException {
        private final transient Path link;

        private LinkMetException(String message, Path link) {
            super(message);
            this.link = link;
        }

        Path link() {
            return link;
        }
    }

    static Stream<Path> walk(Path root) throws IOException {
        return walk(root, MAX_DEPTH, MAX_VISITED_ENTRIES);
    }

    static Stream<Path> walk(Path root, int maxDepth, int maxVisitedEntries) throws IOException {
        Path normalizedRoot = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        if (maxDepth < 1) {
            throw new IllegalArgumentException("maxDepth must be positive");
        }
        if (maxVisitedEntries < 1) {
            throw new IllegalArgumentException("maxVisitedEntries must be positive");
        }
        if (OpenSpecDirectoryBoundary.isLink(normalizedRoot)) {
            throw new LinkMetException(
                    "OpenSpec traversal root must not be a symbolic link: " + normalizedRoot, normalizedRoot);
        }

        Walk walk = new Walk(normalizedRoot, maxDepth, maxVisitedEntries);
        walk.visit(normalizedRoot, 0);
        return List.copyOf(walk.bounded).stream();
    }

    /**
     * Visits a directory before its entries, in the order the file system gives them. {@link Files#walk} would open a
     * junction before handing it over; here an entry is known not to be a link before it is opened.
     */
    private static final class Walk {
        private final Path root;
        private final int maxDepth;
        private final int maxVisitedEntries;
        private final List<Path> bounded = new ArrayList<>();
        private int visited;

        private Walk(Path root, int maxDepth, int maxVisitedEntries) {
            this.root = root;
            this.maxDepth = maxDepth;
            this.maxVisitedEntries = maxVisitedEntries;
        }

        private void visit(Path path, int depth) throws IOException {
            visited++;
            if (visited > maxVisitedEntries) {
                throw new IllegalStateException(
                        "OpenSpec traversal exceeds visited-entry budget " + maxVisitedEntries + ": " + root);
            }
            if (depth > maxDepth) {
                throw new IllegalStateException("OpenSpec traversal exceeds maximum depth " + maxDepth + ": " + path);
            }
            refuseLink(path);
            bounded.add(path);
            if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            thenRechecked(path, directory -> visitEntries(directory, depth + 1));
        }

        private void visitEntries(Path directory, int depth) throws IOException {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
                for (Path entry : entries) {
                    visit(entry, depth);
                }
            } catch (DirectoryIteratorException unreadable) {
                throw unreadable.getCause();
            }
        }
    }

    /** What is done with the entries of a directory. */
    @FunctionalInterface
    interface Listing {
        void of(Path directory) throws IOException;
    }

    /**
     * Lists {@code directory}, found not to be a link, and checks it once more: when a link took its place meanwhile,
     * the link is refused, whatever the listing of its target ended in.
     */
    static void thenRechecked(Path directory, Listing listing) throws IOException {
        try {
            listing.of(directory);
        } catch (IOException | IllegalStateException | IllegalArgumentException failure) {
            refuseLink(directory);
            throw failure;
        }
        refuseLink(directory);
    }

    private static void refuseLink(Path path) {
        if (OpenSpecDirectoryBoundary.isLink(path)) {
            throw linkMet(path);
        }
    }

    private static LinkMetException linkMet(Path link) {
        return new LinkMetException(LINK_REFUSAL + ": " + link, link);
    }
}
