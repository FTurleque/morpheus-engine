package com.morpheus.provider.openspec;

import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.sync.SourceScanPolicy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.stream.Stream;

/**
 * Enumerates the directories an OpenSpec read walks and checks each batch against the budget before it is collected
 * in full. One read enumerates a directory once: the orchestrator hands the change roots to every reader that needs
 * them. A directory reached by a link is refused under the name of the link, and what the link leads to is never named.
 */
final class OpenSpecWorkspaceListing {
    private static final String CHANGES_ROOT = "openspec/changes";
    static final String ARCHIVE_ROOT = CHANGES_ROOT + "/" + OpenSpecChangeRoot.ARCHIVE;
    /** What a source scan admits, so that the scan of a synchronization refuses such an archive first. */
    static final int MAX_ARCHIVED_DIRECTORIES = SourceScanPolicy.safeDefaults().maxDirectories();
    /** The day the name states, latest first, then the name; the changes whose name states no day come last. */
    private static final Comparator<OpenSpecChangeRoot> MOST_RECENT_FIRST = Comparator
            .comparing((OpenSpecChangeRoot root) -> root.filing().archivedOn().orElse(LocalDate.MIN),
                    Comparator.reverseOrder())
            .thenComparing(OpenSpecChangeRoot::key);

    private OpenSpecWorkspaceListing() {
    }

    /**
     * The active change directories under {@code openspec/changes}, sorted; {@code archive} is not one of them. An entry
     * that is a link is refused, never skipped: the change it stands for would be missing without a word.
     */
    static OpenSpecChangeListing activeChangeRoots(Path workspaceRoot, ProviderIngestionBudget.Session budget) {
        Path changesRoot = workspaceRoot.resolve(CHANGES_ROOT);
        if (!OpenSpecDirectoryBoundary.holdsDirectoryOrLink(workspaceRoot, changesRoot)) {
            return new OpenSpecChangeListing(List.of(), List.of());
        }
        Path archive = workspaceRoot.resolve(ARCHIVE_ROOT);
        List<Path> entries;
        try {
            entries = OpenSpecDirectoryBoundary.enumerate(workspaceRoot, changesRoot, directory -> {
                try (var paths = Files.list(directory)) {
                    return paths
                            .filter(OpenSpecDirectoryBoundary::isDirectoryOrLink)
                            .filter(path -> !path.equals(archive))
                            .limit(budget.remainingFiles() + 1)
                            .toList();
                }
            });
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot enumerate OpenSpec changes under " + CHANGES_ROOT, exception);
        } catch (ProviderIngestionLimitException limit) {
            throw limit;
        } catch (RuntimeException failure) {
            return new OpenSpecChangeListing(List.of(), List.of(OpenSpecSourceAttribution.requireAttributed(failure)));
        }
        budget.requireAdditionalFiles(entries.size(), CHANGES_ROOT);
        List<OpenSpecChangeRoot> roots = new ArrayList<>();
        List<RuntimeException> refusals = new ArrayList<>();
        for (Path entry : entries.stream().sorted().toList()) {
            OpenSpecDirectoryBoundary.refusal(workspaceRoot, entry)
                    .ifPresentOrElse(refusals::add, () -> roots.add(OpenSpecChangeRoot.active(entry)));
        }
        return new OpenSpecChangeListing(roots, refusals);
    }

    /**
     * The archived changes a read may keep, the most recently archived first, and how many directories the archive
     * holds in all; or the {@code refusal} of an archive reached by a link, which was not enumerated. A link inside the
     * archive is one of its directories: the reader refuses it when its turn comes.
     */
    record ArchiveWindow(List<OpenSpecChangeRoot> mostRecentFirst, int directories, Optional<RuntimeException> refusal) {
        ArchiveWindow {
            Objects.requireNonNull(refusal, "refusal");
            mostRecentFirst = List.copyOf(mostRecentFirst);
        }
    }

    /**
     * The window of the archive under {@code openspec/changes/archive}: at most {@code capacity} directories, chosen by
     * their names alone, whatever order the file system enumerates them in.
     */
    static ArchiveWindow archivedChangeRoots(Path workspaceRoot, long capacity, int maxDirectories) {
        Path archive = workspaceRoot.resolve(ARCHIVE_ROOT);
        if (!OpenSpecDirectoryBoundary.holdsDirectoryOrLink(workspaceRoot, archive)) {
            return new ArchiveWindow(List.of(), 0, Optional.empty());
        }
        try {
            return OpenSpecDirectoryBoundary.enumerate(workspaceRoot, archive, directory -> {
                try (var paths = Files.list(directory)) {
                    return mostRecent(paths.filter(OpenSpecDirectoryBoundary::isDirectoryOrLink), capacity, maxDirectories);
                }
            });
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot enumerate OpenSpec changes under " + ARCHIVE_ROOT, exception);
        } catch (ProviderIngestionLimitException limit) {
            throw limit;
        } catch (RuntimeException failure) {
            return new ArchiveWindow(
                    List.of(), 0, Optional.of(OpenSpecSourceAttribution.requireAttributed(failure)));
        }
    }

    /**
     * Counts every directory and keeps the most recent ones, without holding the others. An archive of more than
     * {@code maxDirectories} is refused, for its count would be unknown.
     */
    static ArchiveWindow mostRecent(Stream<Path> directories, long capacity, int maxDirectories) {
        PriorityQueue<OpenSpecChangeRoot> kept = new PriorityQueue<>(MOST_RECENT_FIRST.reversed());
        int count = 0;
        for (Path directory : (Iterable<Path>) directories::iterator) {
            count++;
            if (count > maxDirectories) {
                String amount = "more than " + maxDirectories;
                throw new ProviderIngestionLimitException(
                        "provider ingestion directory count exceeds the bound of a source scan: " + amount
                                + ", reached while reading " + ARCHIVE_ROOT,
                        "directory count", amount, false);
            }
            kept.add(OpenSpecChangeRoot.archived(directory));
            if (kept.size() > capacity) {
                kept.poll();
            }
        }
        return new ArchiveWindow(kept.stream().sorted(MOST_RECENT_FIRST).toList(), count, Optional.empty());
    }

    /**
     * Every {@code spec.md} under {@code specsRoot}, sorted; a budget refusal names {@code source}. A link met on the way
     * is thrown as the attributed refusal of that link, and a tree too deep, too large or unreadable as the attributed
     * refusal of {@code specsRoot}: it fails the group that asked, not the whole read.
     */
    static List<Path> specificationFiles(
            Path workspaceRoot, Path specsRoot, ProviderIngestionBudget.Session budget, String source) {
        return OpenSpecSourceAttribution.attribute(
                workspaceRoot, specsRoot, () -> enumerateSpecifications(workspaceRoot, specsRoot, budget, source));
    }

    private static List<Path> enumerateSpecifications(
            Path workspaceRoot, Path specsRoot, ProviderIngestionBudget.Session budget, String source) {
        if (!OpenSpecDirectoryBoundary.holdsDirectoryOrLink(workspaceRoot, specsRoot)) {
            return List.of();
        }
        try {
            List<Path> files = OpenSpecDirectoryBoundary.enumerate(workspaceRoot, specsRoot, directory -> {
                try (var paths = OpenSpecBoundedTraversal.walk(directory)) {
                    return paths
                            .filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().equals("spec.md"))
                            .limit(budget.remainingFiles() + 1)
                            .toList();
                }
            });
            budget.requireAdditionalFiles(files.size(), source);
            return files.stream().sorted().toList();
        } catch (OpenSpecBoundedTraversal.LinkMetException met) {
            throw OpenSpecSourceAttribution.refusedLink(
                    workspaceRoot, met.link(), OpenSpecBoundedTraversal.LINK_REFUSAL);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot enumerate OpenSpec specifications for " + source, exception);
        }
    }
}
