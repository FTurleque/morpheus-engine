package com.morpheus.application.files;

import com.morpheus.application.security.ServerLocationDisclosure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SafeWorkspaceFileResolverTest {
    @TempDir
    Path temp;

    @Test
    void onlyADirectoryThatIsThereIsAnExistingDirectory() throws Exception {
        assertTrue(SafeWorkspaceFileResolver.isExistingDirectory(temp));
        assertFalse(SafeWorkspaceFileResolver.isExistingDirectory(temp.resolve("missing")));
        assertFalse(SafeWorkspaceFileResolver.isExistingDirectory(Files.writeString(temp.resolve("file"), "text")));
    }

    @Test
    void readsRegularFileInsideWorkspace() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Files.writeString(workspace.resolve("spec.md"), "safe");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        assertEquals("safe", resolver.readUtf8(Path.of("spec.md")));
    }

    @Test
    void boundedReadAcceptsExactBytesAndRejectsTheNextByte() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Files.writeString(workspace.resolve("spec.md"), "€");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        assertEquals("€", resolver.readUtf8(Path.of("spec.md"), 3));
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("spec.md"), 2));
        assertEquals("workspace file exceeds maximum input size of 2 bytes: spec.md", failure.getMessage());
    }

    @Test
    void defaultReadRejectsFilesLargerThanOneMiB() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-default-limit"));
        Files.write(workspace.resolve("too-large.txt"), new byte[(1024 * 1024) + 1]);

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.readUtf8(Path.of("too-large.txt")));
        assertTrue(failure.getMessage().contains("1048576 bytes"), failure::getMessage);
    }

    @Test
    void anOversizedReadIsRaisedAsItsOwnTypeCarryingTheLimitAndTheRelativePath() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-typed-limit"));
        Files.writeString(workspace.resolve("spec.md"), "123456");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        WorkspaceFileTooLargeException failure = assertThrows(
                WorkspaceFileTooLargeException.class,
                () -> resolver.readUtf8(Path.of("spec.md"), 5));
        assertEquals(5, failure.maximumBytes());
        assertEquals(Path.of("spec.md"), failure.relativePath());
    }

    @Test
    void defaultReadAcceptsFileExactlyOneMiB() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-default-limit-boundary"));
        byte[] exactlyOneMiB = new byte[1024 * 1024];
        java.util.Arrays.fill(exactlyOneMiB, (byte) 'a');
        Files.write(workspace.resolve("exact.txt"), exactlyOneMiB);

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        String content = resolver.readUtf8(Path.of("exact.txt"));
        assertEquals(1024 * 1024, content.length());
    }

    @Test
    void rejectsSameSizeSameMtimeReplacementWithoutReturningStaleContent() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-replacement"));
        Path source = workspace.resolve("spec.md");
        Path replacement = temp.resolve("replacement.md");
        Files.writeString(source, "AAAA");
        Files.writeString(replacement, "BBBB");
        alignReplacementMetadata(source, replacement);

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(
                workspace,
                file -> replaceAtomically(replacement, file));

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.readUtf8(Path.of("spec.md")));
        assertTrue(failure.getMessage().contains("changed identity or metadata"), failure::getMessage);
    }

    @Test
    void aNonRegularFileInASubdirectoryIsNamedWithForwardSlashesAndNoServerLocation() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-not-regular"));
        Files.createDirectories(workspace.resolve("docs/proof.md"));

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.readUtf8(Path.of("docs", "proof.md")));

        assertEquals("workspace file does not exist or is not regular: docs/proof.md", failure.getMessage());
        assertFalse(ServerLocationDisclosure.namesAServerLocation(failure.getMessage()), failure.getMessage());
    }

    @Test
    void stripsOneLeadingByteOrderMarkAndKeepsAnyOther() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-bom"));
        Files.writeString(workspace.resolve("one.md"), "\uFEFF# Title");
        Files.writeString(workspace.resolve("two.md"), "\uFEFF\uFEFF# Title");
        Files.writeString(workspace.resolve("inner.md"), "# Ti\uFEFFtle");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        assertEquals("# Title", resolver.readUtf8(Path.of("one.md")));
        assertEquals("\uFEFF# Title", resolver.readUtf8(Path.of("two.md")));
        assertEquals("# Ti\uFEFFtle", resolver.readUtf8(Path.of("inner.md")));
    }

    @Test
    void rejectsMalformedUtf8InsteadOfReplacingInvalidBytes() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace-invalid-utf8"));
        Files.write(workspace.resolve("spec.md"), new byte[]{(byte) 0xC3, (byte) 0x28});

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> resolver.readUtf8(Path.of("spec.md")));
        assertTrue(failure.getMessage().contains("not valid UTF-8"));
    }

    @Test
    void rejectsTraversalOutsideWorkspace() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Files.writeString(temp.resolve("secret.txt"), "secret");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException leadingTraversal = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("../secret.txt")));
        assertTrue(leadingTraversal.getMessage().contains("workspace traversal is not allowed"),
                leadingTraversal::getMessage);
        IllegalArgumentException nestedTraversal = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("nested/../spec.md")));
        assertTrue(nestedTraversal.getMessage().contains("workspace traversal is not allowed"),
                nestedTraversal::getMessage);
    }

    @Test
    void rejectsFinalSymlinkOutsideWorkspaceWhenSupported() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Path secret = temp.resolve("secret.txt");
        Files.writeString(secret, "secret");
        Path link = workspace.resolve("spec.md");
        assumeTrue(createSymlink(link, secret), "symbolic links cannot be created in this environment");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("spec.md")));
        assertEquals("symbolic workspace path is not allowed: spec.md", failure.getMessage());
    }

    @Test
    void rejectsSymlinkAncestorOutsideWorkspaceWhenSupported() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Path outside = Files.createDirectory(temp.resolve("outside"));
        Files.writeString(outside.resolve("spec.md"), "secret");
        Path link = workspace.resolve("linked");
        assumeTrue(createSymlink(link, outside), "symbolic links cannot be created in this environment");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("linked/spec.md")));
        assertEquals("symbolic workspace path is not allowed: linked/spec.md", failure.getMessage());
    }

    @Test
    void rejectsSymlinkAncestorEvenWhenTargetRemainsInsideWorkspace() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Path target = Files.createDirectory(workspace.resolve("target"));
        Files.writeString(target.resolve("spec.md"), "safe-but-aliased");
        Path link = workspace.resolve("linked");
        assumeTrue(createSymlink(link, target), "symbolic links cannot be created in this environment");

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("linked/spec.md")));
        assertEquals("symbolic workspace path is not allowed: linked/spec.md", failure.getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void rejectsWindowsJunctionAncestor() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));
        Path target = Files.createDirectory(temp.resolve("junction-target"));
        Files.writeString(target.resolve("spec.md"), "secret");
        Path junction = workspace.resolve("junction");
        Path shell = Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe");
        Process process = new ProcessBuilder(
                shell.toString(), "/d", "/c", "mklink", "/J", junction.toString(), target.toString())
                .redirectErrorStream(true)
                .start();
        int exitCode = process.waitFor();
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, exitCode, output);

        SafeWorkspaceFileResolver resolver = SafeWorkspaceFileResolver.rootedAt(workspace);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> resolver.readUtf8(Path.of("junction/spec.md")));
        assertTrue(failure.getMessage().contains("symbolic workspace path is not allowed"), failure::getMessage);
    }

    private void alignReplacementMetadata(Path first, Path second) throws IOException {
        FileTime commonMtime = FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(first, commonMtime);
        Files.setLastModifiedTime(second, commonMtime);

        BasicFileAttributes firstAttributes = readAttributes(first);
        BasicFileAttributes secondAttributes = readAttributes(second);
        if (firstAttributes.fileKey() == null && secondAttributes.fileKey() == null) {
            setCreationTime(first, FileTime.fromMillis(1_600_000_000_000L), commonMtime);
            setCreationTime(second, FileTime.fromMillis(1_650_000_000_000L), commonMtime);
            firstAttributes = readAttributes(first);
            secondAttributes = readAttributes(second);
        }

        assertEquals(firstAttributes.size(), secondAttributes.size());
        assertEquals(firstAttributes.lastModifiedTime(), secondAttributes.lastModifiedTime());
        if (firstAttributes.fileKey() == null && secondAttributes.fileKey() == null) {
            assertNotEquals(firstAttributes.creationTime(), secondAttributes.creationTime());
        } else {
            assertNotEquals(firstAttributes.fileKey(), secondAttributes.fileKey());
        }
    }

    private BasicFileAttributes readAttributes(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    private void setCreationTime(Path path, FileTime creationTime, FileTime lastModifiedTime) throws IOException {
        BasicFileAttributeView view = Files.getFileAttributeView(
                path, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        view.setTimes(lastModifiedTime, null, creationTime);
    }

    private void replaceAtomically(Path replacement, Path target) throws IOException {
        try {
            Files.move(
                    replacement,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(replacement, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private boolean createSymlink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (UnsupportedOperationException | IOException | SecurityException unsupported) {
            return false;
        }
    }
}
