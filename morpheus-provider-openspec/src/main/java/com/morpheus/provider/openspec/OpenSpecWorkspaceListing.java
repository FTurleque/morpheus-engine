package com.morpheus.provider.openspec;

import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.sync.SourceScanPolicy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.stream.Stream;

/**
 * Enumerates the directories an OpenSpec read walks and checks each batch against the budget before it is collected
 * in full. One read enumerates a directory once: the orchestrator hands the change roots to every reader that needs
 * them.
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

    /** The active change directories under {@code openspec/changes}, sorted; {@code archive} is not one of them. */
    static List<OpenSpecChangeRoot> activeChangeRoots(Path workspaceRoot, ProviderIngestionBudget.Session budget) {
        Path changesRoot = workspaceRoot.resolve(CHANGES_ROOT);
        if (!Files.isDirectory(changesRoot)) {
            return List.of();
        }
        Path archive = workspaceRoot.resolve(ARCHIVE_ROOT);
        try (var paths = Files.list(changesRoot)) {
            List<Path> roots = paths
                    .filter(Files::isDirectory)
                    .filter(path -> !path.equals(archive))
                    .limit(budget.remainingFiles() + 1)
                    .toList();
            budget.requireAdditionalFiles(roots.size(), CHANGES_ROOT);
            return roots.stream().sorted().map(OpenSpecChangeRoot::active).toList();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot enumerate OpenSpec changes under " + CHANGES_ROOT, exception);
        }
    }

    /**
     * The archived changes a read may keep, the most recently archived first, and how many directories the archive
     * holds in all.
     */
    record ArchiveWindow(List<OpenSpecChangeRoot> mostRecentFirst, int directories) {
        ArchiveWindow {
            mostRecentFirst = List.copyOf(mostRecentFirst);
        }
    }

    /**
     * The window of the archive under {@code openspec/changes/archive}: at most {@code capacity} directories, chosen by
     * their names alone, whatever order the file system enumerates them in.
     */
    static ArchiveWindow archivedChangeRoots(Path workspaceRoot, long capacity, int maxDirectories) {
        Path archive = workspaceRoot.resolve(ARCHIVE_ROOT);
        if (!Files.isDirectory(archive)) {
            return new ArchiveWindow(List.of(), 0);
        }
        try (var paths = Files.list(archive)) {
            return mostRecent(paths.filter(Files::isDirectory), capacity, maxDirectories);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot enumerate OpenSpec changes under " + ARCHIVE_ROOT, exception);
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
        return new ArchiveWindow(kept.stream().sorted(MOST_RECENT_FIRST).toList(), count);
    }

    /** Every {@code spec.md} under {@code specsRoot}, sorted; a refusal names {@code source}. */
    static List<Path> specificationFiles(Path specsRoot, ProviderIngestionBudget.Session budget, String source) {
        if (!Files.isDirectory(specsRoot)) {
            return List.of();
        }
        try (var paths = OpenSpecBoundedTraversal.walk(specsRoot)) {
            List<Path> files = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equals("spec.md"))
                    .limit(budget.remainingFiles() + 1)
                    .toList();
            budget.requireAdditionalFiles(files.size(), source);
            return files.stream().sorted().toList();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot enumerate OpenSpec specifications for " + source, exception);
        }
    }
}
