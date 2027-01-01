package com.morpheus.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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
        assertEquals("symbolic workspace path is not allowed", failure.getMessage());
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
        assertEquals("workspace is outside the server-configured allowed roots", failure.getMessage());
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
        createJunction(junction, target);

        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(junction));
        assertEquals("symbolic workspace path is not allowed", failure.getMessage());
    }

    @Test
    void admitsWhatIsInsideARootWithoutAskingWhetherItExists() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path file = Files.writeString(allowed.resolve("file"), "not a directory");
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));

        for (Path inside : List.of(allowed, allowed.resolve("missing"), allowed.resolve("missing/below"),
                file, file.resolve("below"))) {
            assertDoesNotThrow(() -> roots.requireInsideRoots(inside), inside.toString());
        }

        Files.delete(file);
        Files.delete(allowed);
        assertDoesNotThrow(() -> roots.requireInsideRoots(allowed.resolve("project")), "the root itself is gone");
    }

    @Test
    void refusesAlikeAnExistingAndAMissingDirectoryOutsideTheRoots() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path outside = Files.createDirectory(temp.resolve("outside"));
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));

        for (Path refused : List.of(outside, temp.resolve("missing"), temp, temp.resolve("allowed-sibling"),
                allowed.resolve("../outside"), allowed.resolve("../missing"))) {
            IllegalArgumentException failure =
                    assertThrows(IllegalArgumentException.class, () -> roots.requireInsideRoots(refused));
            assertEquals("workspace is outside the server-configured allowed roots", failure.getMessage(),
                    refused.toString());
        }
    }

    @Test
    void refusesADirectoryOutsideTheRootsWithoutAskingItsFileSystemAnything() throws Exception {
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(Files.createDirectory(temp.resolve("allowed"))));

        assertRefusedWithoutAccess(roots, Files.createDirectory(temp.resolve("outside")));
    }

    /** Windows would contact the host a UNC path names. */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "UNC paths exist only on Windows")
    void refusesAUncPathOutsideTheRootsWithoutContactingItsHost() throws Exception {
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(Files.createDirectory(temp.resolve("allowed"))));

        assertRefusedWithoutAccess(roots, Path.of("\\\\host.invalid\\share\\project"));
    }

    /**
     * Windows resolves such a path against the current directory of its drive, and fails with an {@link java.io.IOError}
     * when nothing is mounted there: resolving it would tell a mounted drive from an absent one.
     */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "drive-relative paths exist only on Windows")
    void refusesAPathRelativeToADriveWithoutResolvingIt() throws Exception {
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(Files.createDirectory(temp.resolve("allowed"))));

        assertRefusedWithoutAccess(roots, withoutResolution(Path.of("Q:x")));
    }

    private static void assertRefusedWithoutAccess(AllowedWorkspaceRoots roots, Path outside) {
        Path unreadable = withoutAccess(outside);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> roots.requireInsideRoots(unreadable));
        assertEquals("workspace is outside the server-configured allowed roots", failure.getMessage());
        IllegalArgumentException whateverTheUse = assertThrows(
                IllegalArgumentException.class, () -> roots.requireAllowedDirectory(unreadable));
        assertEquals(failure.getMessage(), whateverTheUse.getMessage());
    }

    @Test
    void neverSaysWhetherADirectoryOutsideTheRootsExists() throws Exception {
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(Files.createDirectory(temp.resolve("allowed"))));
        Path existing = Files.createDirectory(temp.resolve("outside"));
        Path file = Files.writeString(temp.resolve("file"), "not a directory");

        for (Path outside : List.of(existing, file, temp.resolve("missing"))) {
            String requested = outside.toString();
            IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                    () -> roots.requireAllowedDirectory(requested));
            assertEquals("workspace is outside the server-configured allowed roots", failure.getMessage(),
                    outside.toString());
        }
    }

    /** {@code path}, read as text only: every method of {@link Files} starts by asking a path for its file system. */
    private static Path withoutAccess(Path path) {
        return (Path) Proxy.newProxyInstance(AllowedWorkspaceRootsTest.class.getClassLoader(), new Class<?>[] {Path.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getFileSystem", "toRealPath" -> throw new AssertionError(method.getName() + " asked of " + path);
                    case "toAbsolutePath", "normalize" -> withoutAccess((Path) method.invoke(path, arguments));
                    default -> method.invoke(path, arguments);
                });
    }

    /** {@code path}, never made absolute. */
    private static Path withoutResolution(Path path) {
        return (Path) Proxy.newProxyInstance(AllowedWorkspaceRootsTest.class.getClassLoader(), new Class<?>[] {Path.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("toAbsolutePath")) {
                        throw new AssertionError("toAbsolutePath asked of " + path);
                    }
                    return method.invoke(path, arguments);
                });
    }

    @Test
    void refusesAlikeWhatALinkInsideARootLeadsToWhetherItExistsOrNot() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Files.createDirectories(temp.resolve("outside/existing"));
        assumeTrue(createSymlink(allowed.resolve("linked"), temp.resolve("outside"))
                        && createSymlink(allowed.resolve("dangling"), temp.resolve("nowhere")),
                "symbolic links cannot be created in this environment");

        assertLinksRefusedAlike(allowed);
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "NTFS junctions exist only on Windows")
    void refusesAlikeWhatAJunctionInsideARootLeadsToWhetherItExistsOrNot() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Files.createDirectories(temp.resolve("outside/existing"));
        Path target = Files.createDirectory(temp.resolve("removed-target"));
        createJunction(allowed.resolve("linked"), temp.resolve("outside"));
        createJunction(allowed.resolve("dangling"), target);
        Files.delete(target);

        assertLinksRefusedAlike(allowed);
    }

    /**
     * Two roots may hold one path: the link that takes it out of the first is the way the second was configured. What is
     * missing below the second is missing from an allowed root; what exists there is refused, as by the complete policy.
     */
    @Test
    void admitsAPathThatOneOfTheRootsHoldingItAdmits() throws Exception {
        Path outer = Files.createDirectory(temp.resolve("outer"));
        Files.createDirectories(temp.resolve("elsewhere/inner"));
        assumeTrue(createSymlink(outer.resolve("link"), temp.resolve("elsewhere")),
                "symbolic links cannot be created in this environment");
        Path inner = outer.resolve("link/inner");

        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(outer, inner));

        assertDoesNotThrow(() -> roots.requireInsideRoots(inner.resolve("missing")));
        for (Path refusedByBoth : List.of(inner, outer.resolve("link/other"), outer.resolve("link"))) {
            IllegalArgumentException failure = assertThrows(
                    IllegalArgumentException.class, () -> roots.requireInsideRoots(refusedByBoth));
            assertEquals("symbolic workspace path is not allowed", failure.getMessage(), refusedByBoth.toString());
        }
        assertEquals("symbolic workspace path is not allowed", assertThrows(
                IllegalArgumentException.class, () -> roots.requireAllowedDirectory(inner)).getMessage());
    }

    @Test
    void refusesARootWhoseConfiguredSpellingLeadsElsewhereSinceTheStart() throws Exception {
        Path first = Files.createDirectories(temp.resolve("first/root")).getParent();
        Files.createDirectories(temp.resolve("second/root/existing"));
        Path alias = temp.resolve("alias");
        assumeTrue(createSymlink(alias, first), "symbolic links cannot be created in this environment");
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(alias.resolve("root")));
        assertDoesNotThrow(() -> roots.requireInsideRoots(alias.resolve("root/missing")));

        Files.delete(alias);
        assertTrue(createSymlink(alias, temp.resolve("second")));
        assertChangedRoot(roots, alias);

        Files.delete(first.resolve("root"));
        assertChangedRoot(roots, alias);

        Files.delete(alias);
        assertDoesNotThrow(() -> roots.requireInsideRoots(alias.resolve("root/missing")), "both spellings are gone");
    }

    private static void assertChangedRoot(AllowedWorkspaceRoots roots, Path alias) {
        for (String inside : List.of("root", "root/existing", "root/missing")) {
            Path requested = alias.resolve(inside);
            IllegalArgumentException failure = assertThrows(
                    IllegalArgumentException.class, () -> roots.requireInsideRoots(requested), inside);
            assertEquals("a server-configured workspace root changed after startup", failure.getMessage(), inside);
        }
    }

    /** The admission lets a file through, for its absence of directory to be the answer; what may be read does not. */
    @Test
    void neverAllowsWhatIsBelowAnOrdinaryFile() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path file = Files.writeString(allowed.resolve("file"), "not a directory");
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));

        for (Path refused : List.of(file, file.resolve("below"))) {
            IllegalArgumentException failure =
                    assertThrows(IllegalArgumentException.class, () -> roots.requireAllowedDirectory(refused));
            assertEquals("workspace must be an existing real directory", failure.getMessage(), refused.toString());
        }
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the directory is closed by its POSIX permissions")
    void aComponentThatCannotBeReadIsNotTakenForALink() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path closed = Files.createDirectories(allowed.resolve("closed/project")).getParent();
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
        try {
            Path requested = closed.resolve("project");
            IllegalArgumentException failure = assertThrows(
                    IllegalArgumentException.class, () -> roots.requireInsideRoots(requested));
            assertEquals("cannot canonicalize requested workspace", failure.getMessage());
        } finally {
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the default file system of Windows ignores the case of a name")
    void findsARootWhateverTheCaseOfTheRequestedPath() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        Path project = Files.createDirectory(allowed.resolve("project"));
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));

        assertDoesNotThrow(() -> roots.requireInsideRoots(temp.resolve("ALLOWED/PROJECT")));
        assertDoesNotThrow(() -> roots.requireInsideRoots(temp.resolve("ALLOWED/MISSING")));
        assertEquals(project.toRealPath(), roots.requireAllowedDirectory(temp.resolve("ALLOWED/PROJECT")));
    }

    private static void assertLinksRefusedAlike(Path allowed) {
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        for (String refused : List.of("linked", "linked/existing", "linked/missing", "dangling", "dangling/below")) {
            Path requested = allowed.resolve(refused);
            IllegalArgumentException failure = assertThrows(
                    IllegalArgumentException.class, () -> roots.requireInsideRoots(requested), refused);
            assertEquals("symbolic workspace path is not allowed", failure.getMessage(), refused);
        }
    }

    @Test
    void refusesARootReplacedSinceTheStartBeforeLookingInIt() throws Exception {
        Path allowed = Files.createDirectory(temp.resolve("allowed"));
        AllowedWorkspaceRoots roots = AllowedWorkspaceRoots.of(List.of(allowed));
        awaitFileSystemClockTickAfterCreationOf(allowed);
        Files.move(allowed, temp.resolve("allowed-original"));
        Files.createDirectory(allowed);

        Path requested = allowed.resolve("missing");
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> roots.requireInsideRoots(requested));

        assertEquals("a server-configured workspace root changed after startup", failure.getMessage());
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
        awaitFileSystemClockTickAfterCreationOf(root, temp);
    }

    static void awaitFileSystemClockTickAfterCreationOf(Path root, Path probeDirectory) throws IOException {
        FileTime rootCreated = Files.readAttributes(
                root, BasicFileAttributes.class).creationTime();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        for (int attempt = 0; System.nanoTime() < deadline; attempt++) {
            Path probe = Files.createDirectory(probeDirectory.resolve("clock-probe-" + attempt));
            if (Files.readAttributes(probe, BasicFileAttributes.class)
                    .creationTime().compareTo(rootCreated) > 0) {
                return;
            }
        }
        throw new AssertionError("the file system clock did not advance within 5 s of the root's creation");
    }

    static void createJunction(Path junction, Path target) throws Exception {
        Path shell = Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe");
        Process process = new ProcessBuilder(
                shell.toString(), "/d", "/c", "mklink", "/J", junction.toString(), target.toString())
                .redirectErrorStream(true)
                .start();
        int exitCode = process.waitFor();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, exitCode, output);
    }

    static boolean createSymlink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
            return true;
        } catch (UnsupportedOperationException | IOException | SecurityException unsupported) {
            return false;
        }
    }
}
