package com.morpheus.application.files;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** What the resolver refuses on the way to a file, whatever the number of file-system queries it takes to say it. */
class SafeWorkspaceFileResolverLinkTest {
    private static final String REFUSAL = "symbolic workspace path is not allowed: ";

    @TempDir
    Path temp;

    private final List<Path> links = new ArrayList<>();

    /** Each link is removed itself before the temporary directory is cleaned, a broken one included. */
    @AfterEach
    void removeLinks() throws IOException {
        for (Path link : links) {
            Files.deleteIfExists(link);
        }
    }

    @Test
    void aValidatedSegmentReplacedByASymbolicLinkIsRefusedBeforeItIsReadAgain() throws Exception {
        Path workspace = workspaceWithDocument();
        AtomicInteger reads = new AtomicInteger();
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace, file -> reads.incrementAndGet());
        assertEquals("safe", resolver.readUtf8(Path.of("docs", "a", "spec.md")));

        Path segment = workspace.resolve("docs").resolve("a");
        Path moved = Files.move(segment, workspace.resolve("moved"));
        symbolicLink(segment, moved);

        assertRefused(resolver, "docs/a/spec.md");
        assertEquals(1, reads.get(), "the refused call read nothing");
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void aValidatedSegmentReplacedByAJunctionIsRefusedBeforeItIsReadAgain() throws Exception {
        Path workspace = workspaceWithDocument();
        AtomicInteger reads = new AtomicInteger();
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace, file -> reads.incrementAndGet());
        assertEquals("safe", resolver.readUtf8(Path.of("docs", "a", "spec.md")));

        Path segment = workspace.resolve("docs").resolve("a");
        Path moved = Files.move(segment, workspace.resolve("moved"));
        junction(segment, moved);

        assertRefused(resolver, "docs/a/spec.md");
        assertEquals(1, reads.get(), "the refused call read nothing");
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void aJunctionIsRefusedWhetherItLeavesTheWorkspaceOrStaysInside() throws Exception {
        Path workspace = workspaceWithDocument();
        Path outside = Files.createDirectory(temp.resolve("outside"));
        Files.writeString(outside.resolve("spec.md"), "secret");
        junction(workspace.resolve("out"), outside);
        junction(workspace.resolve("docs").resolve("in"), workspace.resolve("docs").resolve("a"));
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);

        assertRefused(resolver, "out/spec.md");
        assertRefused(resolver, "docs/in/spec.md");
        Path linked = Path.of("docs", "in");
        IllegalArgumentException directory = assertThrows(
                IllegalArgumentException.class, () -> resolver.requireDirectory(linked));
        assertEquals(REFUSAL + "docs/in", directory.getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void aWorkspaceBelowAJunctionIsRefusedEvenForAFileThatIsNotThere() throws Exception {
        Path workspace = workspaceWithDocument();
        Path alias = temp.resolve("alias");
        junction(alias, workspace.getParent());

        assertEveryPathBelowTheLinkedRootIsRefused(alias.resolve(workspace.getFileName()));
    }

    @Test
    void aWorkspaceBelowASymbolicLinkIsRefusedEvenForAFileThatIsNotThere() throws Exception {
        Path workspace = workspaceWithDocument();
        Path alias = temp.resolve("alias");
        symbolicLink(alias, workspace.getParent());

        assertEveryPathBelowTheLinkedRootIsRefused(alias.resolve(workspace.getFileName()));
    }

    @Test
    void aMissingFileAndAMissingDirectoryRaiseTheFileSystemRefusalOnTheFirstAbsentSegment() throws Exception {
        Path workspace = workspaceWithDocument();
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);

        NoSuchFileException file = assertThrows(
                NoSuchFileException.class, () -> resolver.readUtf8(Path.of("docs", "a", "missing.md")));
        assertEquals(workspace.resolve("docs").resolve("a").resolve("missing.md").toString(), file.getMessage());
        NoSuchFileException directory = assertThrows(
                NoSuchFileException.class, () -> resolver.readUtf8(Path.of("docs", "absent", "spec.md")));
        assertEquals(workspace.resolve("docs").resolve("absent").toString(), directory.getMessage());
    }

    @Test
    void aBrokenSymbolicLinkRaisesTheFileSystemRefusal() throws Exception {
        Path workspace = workspaceWithDocument();
        Path link = workspace.resolve("broken");
        symbolicLink(link, temp.resolve("gone"));
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);

        NoSuchFileException failure = assertThrows(
                NoSuchFileException.class, () -> resolver.readUtf8(Path.of("broken", "spec.md")));
        assertEquals(link.toString(), failure.getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void aBrokenJunctionRaisesTheFileSystemRefusal() throws Exception {
        Path workspace = workspaceWithDocument();
        Path target = Files.createDirectory(temp.resolve("target"));
        Path link = workspace.resolve("broken");
        junction(link, target);
        Files.delete(target);
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);

        NoSuchFileException failure = assertThrows(
                NoSuchFileException.class, () -> resolver.readUtf8(Path.of("broken", "spec.md")));
        assertEquals(link.toString(), failure.getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS ignores the case of a name")
    void aPathInAnotherCaseReadsTheSameFileOnWindows() throws Exception {
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspaceWithDocument());

        assertEquals("safe", resolver.readUtf8(Path.of("DOCS", "A", "SPEC.MD")));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS ignores the case of a name")
    void aPathInAnotherCaseIsAbsentOnACaseSensitiveFileSystem() throws Exception {
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspaceWithDocument());

        NoSuchFileException failure = assertThrows(
                NoSuchFileException.class, () -> resolver.readUtf8(Path.of("DOCS", "A", "SPEC.MD")));
        assertEquals(resolver.lexicalRoot().resolve("DOCS").toString(), failure.getMessage());
    }

    private void assertEveryPathBelowTheLinkedRootIsRefused(Path linkedWorkspace) throws IOException {
        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(linkedWorkspace);
        assertRefused(resolver, "docs/a/spec.md");
        assertRefused(resolver, "docs/a/missing.md");
        Path itself = Path.of("");
        IllegalArgumentException root = assertThrows(
                IllegalArgumentException.class, () -> resolver.requireDirectory(itself));
        assertEquals(REFUSAL, root.getMessage());
    }

    private static void assertRefused(SafeWorkspaceFileResolver resolver, String relative) {
        Path file = Path.of(relative);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(file));
        assertEquals(REFUSAL + relative, failure.getMessage());
    }

    /** {@code <temp>/parent/workspace} holding {@code docs/a/spec.md}. */
    private Path workspaceWithDocument() throws IOException {
        // The real path of the temporary directory: it may itself be reached through a link or a short name.
        Path workspace = temp.toRealPath().resolve("parent").resolve("workspace");
        Files.createDirectories(workspace.resolve("docs").resolve("a"));
        Files.writeString(workspace.resolve("docs").resolve("a").resolve("spec.md"), "safe");
        return workspace;
    }

    private void symbolicLink(Path link, Path target) {
        boolean created;
        try {
            Files.createSymbolicLink(link, target);
            created = true;
        } catch (UnsupportedOperationException | IOException | SecurityException unsupported) {
            created = false;
        }
        assumeTrue(created, "symbolic links cannot be created in this environment");
        links.add(link);
    }

    private void junction(Path link, Path target) throws Exception {
        String systemRoot = System.getenv("SystemRoot");
        Process process = new ProcessBuilder(Path.of(systemRoot, "System32", "cmd.exe").toString(),
                "/d", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        links.add(link);
    }
}
