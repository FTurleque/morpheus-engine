package com.morpheus.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AllowedWorkspaceRootsTest {
    @TempDir
    Path temp;

    @Test
    void acceptsRootAndDescendantButRejectsOutsideDirectory() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path child = Files.createDirectories(allowed.resolve("project/sub"));
        Path outside = Files.createDirectory(temp.resolve("outside"));
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));

        assertEquals(allowed.toRealPath(), roots.requireAllowedDirectory(allowed));
        assertEquals(child.toRealPath(), roots.requireAllowedDirectory(child));
        IllegalArgumentException outsideFailure =
                assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(outside));
        assertEquals("workspace is outside the server-configured allowed roots", outsideFailure.getMessage());
        IllegalArgumentException traversalFailure = assertThrows(
                IllegalArgumentException.class,
                () -> roots.requireAllowedDirectory(child.resolve("..").resolve("sub")));
        assertEquals("workspace traversal is not allowed", traversalFailure.getMessage());
    }

    @Test
    void rejectsSymlinkedWorkspaceWhenSupported() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path outside = Files.createDirectory(temp.resolve("outside"));
        Path link = allowed.resolve("linked");
        assumeTrue(createSymlink(link, outside), "symbolic links cannot be created in this environment");

        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(link));
        assertEquals("workspace must be an existing real directory", failure.getMessage());
    }

    @Test
    void rejectsSymlinkAliasOutsideRootEvenWhenItTargetsAllowedDirectory() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path project = Files.createDirectory(allowed.resolve("project"));
        Path alias = temp.resolve("outside-alias");
        assumeTrue(createSymlink(alias, project), "symbolic links cannot be created in this environment");

        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(alias));
        assertEquals("workspace must be an existing real directory", failure.getMessage());
    }

    @Test
    void rejectsRootReplacementAfterAllowlistCreation() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        awaitFileSystemClockTickAfterCreationOf(allowed);
        Path original = temp.resolve("allowed-original");
        Files.move(allowed, original);
        Path replacement = Files.createDirectory(allowed);

        IllegalArgumentException rejection =
                assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(replacement));

        // This check runs while serving a request and the remote facade renders the failure as a 400 carrying
        // this message, so naming the root would publish a server-configured pathname the caller cannot select.
        assertFalse(rejection.getMessage().contains(allowed.toString()),
                () -> "root replacement rejection must not name the server-configured root: " + rejection.getMessage());
        assertFalse(rejection.getMessage().contains(temp.toString()),
                () -> "root replacement rejection must not name a server location: " + rejection.getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void rejectsWindowsJunctionInsideRoot() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path target = Files.createDirectory(temp.resolve("junction-target"));
        Path junction = allowed.resolve("junction");
        Path shell = Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe");
        Process process = new ProcessBuilder(
                shell.toString(), "/d", "/c", "mklink", "/J", junction.toString(), target.toString())
                .redirectErrorStream(true)
                .start();
        int exitCode = process.waitFor();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, exitCode, output);

        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(junction));
        assertEquals("workspace is outside the server-configured allowed roots", failure.getMessage());
    }

    @Test
    void rejectsEmptyRootConfiguration() {
        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> AllowedWorkspaceRoots.of(List.of()));
        assertEquals("remote workspace roots must contain at least one server-configured directory",
                failure.getMessage());
    }

    @Test
    void rejectsSymbolicRootConfiguration() throws Exception {
        Path target = Files.createDirectory(temp.resolve("target"));
        Path link = temp.resolve("root-link");
        assumeTrue(createSymlink(link, target), "symbolic links cannot be created in this environment");

        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> AllowedWorkspaceRoots.of(List.of(link)));
        assertTrue(failure.getMessage().contains("remote workspace root must be a real directory"),
                () -> "unexpected rejection: " + failure.getMessage());
    }

    /**
     * Without a file key (Windows) a root is identified by its owner and creation time, and the file system stamps
     * creation times with a clock that ticks about every 15 ms. A real allowed root was created long before it is
     * replaced; a test that creates it, moves it and recreates it within one tick gets two directories with the
     * same creation time and no way to tell them apart. Measured on Windows: 15 of 200 such replacements
     * collided, none of 200 once the original was older than one tick, move and recreation still immediate.
     * Waiting for a directory created now to carry a later creation time reproduces the production precondition
     * without a fixed sleep.
     */
    private void awaitFileSystemClockTickAfterCreationOf(Path root) throws IOException {
        FileTime rootCreated = Files.readAttributes(
                root, BasicFileAttributes.class).creationTime();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        for (int attempt = 0; System.nanoTime() < deadline; attempt++) {
            Path probe = Files.createDirectory(temp.resolve("clock-probe-" + attempt));
            if (Files.readAttributes(probe, BasicFileAttributes.class)
                    .creationTime().compareTo(rootCreated) > 0) {
                return;
            }
        }
        throw new AssertionError("the file system clock did not advance within 5 s of the root's creation");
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
