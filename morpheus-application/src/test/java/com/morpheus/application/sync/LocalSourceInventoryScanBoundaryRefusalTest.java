package com.morpheus.application.sync;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The four places where a scan refuses a path that leaves the workspace (the source root, a directory, a file before
 * it is read, a file while it is fingerprinted) refuse it the same way: under {@code WORKSPACE_BOUNDARY_ESCAPED}, with
 * the workspace-relative path of the entry and the text of the boundary, and with an exhausted budget, so that no
 * entry is read afterwards and the next source root is never visited. A source root that does not exist is reported
 * when it is visited, which is how a test sees that the budget stopped the scan.
 *
 * <p>The three sites inside the walk are reached by replacing an ancestor of the walked directory by a link while a
 * file is read; a file whose fingerprint is reported as changed does not reach the final boundary check, so the next
 * entry meets the replaced ancestor first.</p>
 */
class LocalSourceInventoryScanBoundaryRefusalTest {
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");
    private static final String CROSSES_A_LINK = "source path crosses a symbolic link inside the workspace";
    private static final Path NEXT_ROOT = Path.of("z-next-root");
    private static final Path DOCS = Path.of("area/docs");

    @TempDir
    Path temp;

    @Test
    void aSourceRootCrossingALinkIsRefusedAndTheNextRootIsNotVisited() throws Exception {
        Path workspace = Files.createDirectories(temp.resolve("root-site"));
        Path outside = Files.createDirectories(temp.resolve("root-site-outside/nested"));
        Files.writeString(outside.resolve("outside.md"), "outside");
        assumeTrue(createSymlink(workspace.resolve("link"), outside.getParent()),
                "symbolic links cannot be created in this environment");
        List<Path> read = new ArrayList<>();

        SourceInventoryScanResult result = scan(workspace, read, List.of(Path.of("link/nested"), NEXT_ROOT), path -> false);

        assertRefusedOnce(result, "link/nested");
        assertEquals(List.of(), read, "nothing is read once the source root is refused");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a directory being walked is held open and cannot be moved")
    void aDirectoryCrossingALinkIsRefusedAndNoEntryIsReadAfterIt() throws Exception {
        Layout layout = layoutWithADirectoryListedAfterFiles("directory-site");
        Path workspace = layout.workspace();
        List<Path> read = new ArrayList<>();

        SourceInventoryScanResult result = scan(workspace, read, List.of(DOCS, NEXT_ROOT), path -> {
            if (path.getFileName().toString().equals(layout.filesListedBeforeTheDirectory().getLast())) {
                replaceAreaByALink(workspace, "directory-site-moved");
                return true;
            }
            return false;
        });

        assertEquals(layout.filesListedBeforeTheDirectory(),
                read.stream().map(path -> path.getFileName().toString()).toList(),
                "every file listed before the directory is read, and no entry after it");
        assertOnlyTheRefusalOfTheBoundary(result, "area/docs/" + layout.directory());
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a directory being walked is held open and cannot be moved")
    void aFileCrossingALinkBeforeItIsReadIsRefusedAndNoEntryIsReadAfterIt() throws Exception {
        Path workspace = layoutWithFiles("file-before-site", List.of("a.md", "b.md", "c.md"));
        List<Path> read = new ArrayList<>();

        SourceInventoryScanResult result = scan(workspace, read, List.of(DOCS, NEXT_ROOT), path -> {
            replaceAreaByALink(workspace, "file-before-site-moved");
            return true;
        });

        assertEquals(1, read.size(), () -> "no file may be read once its ancestor became a link: " + read);
        List<String> notRead = List.of("a.md", "b.md", "c.md").stream()
                .filter(name -> !name.equals(read.getFirst().getFileName().toString()))
                .map(name -> "area/docs/" + name)
                .toList();
        SourceInventoryScanResult.Failure refusal = onlyBoundaryRefusal(result);
        assertTrue(notRead.contains(refusal.source().orElseThrow()),
                () -> "the refused file is one that was not read: " + refusal);
        assertOnlyTheRefusalOfTheBoundary(result, refusal.source().orElseThrow());
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "a directory being walked is held open and cannot be moved")
    void aFileCrossingALinkWhileItIsFingerprintedIsRefusedAndNoEntryIsReadAfterIt() throws Exception {
        Path workspace = layoutWithFiles("file-during-site", List.of("a.md", "b.md"));
        List<Path> read = new ArrayList<>();

        SourceInventoryScanResult result = scan(workspace, read, List.of(DOCS, NEXT_ROOT), path -> {
            replaceAreaByALink(workspace, "file-during-site-moved");
            return false;
        });

        assertEquals(1, read.size(), () -> "no file may be read after the one whose ancestor became a link: " + read);
        assertRefusedOnce(result, "area/docs/" + read.getFirst().getFileName());
    }

    /**
     * Scans with a verification computer that lets {@code whileRead} act on the file being fingerprinted; when it
     * returns true the computer answers a fingerprint that differs from the one just taken.
     */
    private static SourceInventoryScanResult scan(
            Path workspace, List<Path> read, List<Path> sourceRoots, Predicate<Path> whileRead) {
        LocalSourceInventoryScanner scanner = new LocalSourceInventoryScanner(
                SourceScanPolicy.safeDefaults(),
                (path, maxBytes) -> {
                    read.add(path);
                    return whileRead.test(path)
                            ? new SourceFingerprint(TextDigest.sha256("another content"))
                            : SourceFingerprint.ofFile(path, maxBytes);
                },
                OperationalRecorder.noop());
        return scanner.scan(workspace, ProjectSpecificationId.generate(), Optional.empty(), NOW, sourceRoots);
    }

    private static void assertRefusedOnce(SourceInventoryScanResult result, String source) {
        assertFalse(result.complete());
        assertTrue(result.inventory().isEmpty(), "nothing refused may enter an inventory");
        assertEquals(1, result.failures().size(),
                () -> "the refusal stops the scan before the next root is visited: " + result.failures());
        SourceInventoryScanResult.Failure failure = result.failures().getFirst();
        assertEquals(SourceInventoryScanResult.Failure.Code.WORKSPACE_BOUNDARY_ESCAPED, failure.code());
        assertEquals(Optional.of(source), failure.source());
        assertEquals(CROSSES_A_LINK, failure.message());
    }

    /** The refusal of the boundary, after the one file reported as changed, and nothing from the next root. */
    private static void assertOnlyTheRefusalOfTheBoundary(SourceInventoryScanResult result, String source) {
        assertFalse(result.complete());
        assertTrue(result.inventory().isEmpty(), "nothing refused may enter an inventory");
        SourceInventoryScanResult.Failure refusal = onlyBoundaryRefusal(result);
        assertEquals(Optional.of(source), refusal.source());
        assertEquals(CROSSES_A_LINK, refusal.message());
        assertTrue(result.failures().stream().noneMatch(failure ->
                        failure.code() == SourceInventoryScanResult.Failure.Code.SOURCE_ROOT_MISSING),
                () -> "the exhausted budget must stop the scan before the next root: " + result.failures());
    }

    private static SourceInventoryScanResult.Failure onlyBoundaryRefusal(SourceInventoryScanResult result) {
        List<SourceInventoryScanResult.Failure> refusals = result.failures().stream()
                .filter(failure -> failure.code() == SourceInventoryScanResult.Failure.Code.WORKSPACE_BOUNDARY_ESCAPED)
                .toList();
        assertEquals(1, refusals.size(), () -> "exactly one boundary refusal is expected: " + result.failures());
        return refusals.getFirst();
    }

    private void replaceAreaByALink(Path workspace, String movedName) {
        try {
            Files.move(workspace.resolve("area"), temp.resolve(movedName));
            Files.createSymbolicLink(workspace.resolve("area"), workspace.resolve("elsewhere"));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** {@code area/docs} to be scanned and {@code elsewhere/docs}, the same entries, which the link will lead to. */
    private Path layoutWithFiles(String name, List<String> files) throws IOException {
        Path workspace = Files.createDirectories(temp.resolve(name));
        for (String base : List.of("area", "elsewhere")) {
            Path docs = Files.createDirectories(workspace.resolve(base).resolve("docs"));
            for (String file : files) {
                Files.writeString(docs.resolve(file), file);
            }
        }
        assumeTrue(createSymlink(temp.resolve(name + "-probe"), workspace.resolve("elsewhere")),
                "symbolic links cannot be created in this environment");
        return workspace;
    }

    private record Layout(Path workspace, String directory, List<String> filesListedBeforeTheDirectory) {
    }

    /**
     * A directory the walk meets after at least one file: the order is the one the file system lists, which the walk
     * follows, so the layout is built until a directory comes after a file.
     */
    private Layout layoutWithADirectoryListedAfterFiles(String name) throws IOException {
        for (int attempt = 0; attempt < 32; attempt++) {
            String directory = "sub-" + attempt;
            Path workspace = Files.createDirectories(temp.resolve(name + "-" + attempt));
            for (String base : List.of("area", "elsewhere")) {
                Path docs = Files.createDirectories(workspace.resolve(base).resolve("docs"));
                Files.createDirectories(docs.resolve(directory));
                for (int file = 0; file < 6; file++) {
                    Files.writeString(docs.resolve("f" + file + ".md"), "file " + file);
                }
            }
            List<String> listed = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(workspace.resolve("area/docs"))) {
                stream.forEach(entry -> listed.add(entry.getFileName().toString()));
            }
            int index = listed.indexOf(directory);
            if (index > 0) {
                assumeTrue(createSymlink(temp.resolve(name + "-probe"), workspace.resolve("elsewhere")),
                        "symbolic links cannot be created in this environment");
                return new Layout(workspace, directory, List.copyOf(listed.subList(0, index)));
            }
        }
        assumeTrue(false, "the file system lists the directory before every file it was given");
        throw new IllegalStateException("unreachable");
    }

    private static boolean createSymlink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (UnsupportedOperationException | IOException | SecurityException unavailable) {
            return false;
        }
    }
}
