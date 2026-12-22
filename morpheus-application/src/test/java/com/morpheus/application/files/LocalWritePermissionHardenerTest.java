package com.morpheus.application.files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.GroupPrincipal;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LocalWritePermissionHardenerTest {

    @TempDir
    Path tempDir;

    @Test
    void hardensDirectoryAndFileToOwnerOnlyWhereFilesystemSupportsIt() throws Exception {
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Path directory = tempDir.resolve("private");
        LocalWritePermissionHardener.Result directoryResult = hardener.hardenDirectory(directory);
        Path file = directory.resolve("morpheus.db");
        Files.writeString(file, "db");
        LocalWritePermissionHardener.Result fileResult = hardener.hardenFile(file);

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, directoryResult);
        assertEquals(LocalWritePermissionHardener.Result.HARDENED, fileResult);
        assertFalse(Files.isSymbolicLink(directory));
        assertFalse(Files.isSymbolicLink(file));
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            assertEquals(Set.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS));
        } else {
            AclFileAttributeView acl = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            UserPrincipal owner = Files.getOwner(file, LinkOption.NOFOLLOW_LINKS);
            assertTrue(acl != null && acl.getAcl().stream().allMatch(entry -> entry.principal().equals(owner)));
        }
    }

    @Test
    void refusesSymbolicLinkTargetsWhenPlatformAllowsCreatingOne() throws Exception {
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Path target = tempDir.resolve("target.txt");
        Files.writeString(target, "target");
        Path link = tempDir.resolve("link.txt");
        try {
            Files.createSymbolicLink(link, target);
        } catch (Exception unavailable) {
            return;
        }

        assertThrows(LocalWritePermissionHardener.LocalWritePermissionException.class, () -> hardener.hardenFile(link));
    }

    @Test
    void preservesPreexistingParentPermissionsWhenNotWritableByOthers() throws Exception {
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Path existing = tempDir.resolve("user-owned-parent");
        Files.createDirectory(existing);

        PosixFileAttributeView posix = Files.getFileAttributeView(
                existing, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        Set<PosixFilePermission> before = null;
        if (posix != null) {
            before = EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ,
                    PosixFilePermission.GROUP_EXECUTE);
            Files.setPosixFilePermissions(existing, before);
        }

        assertEquals(
                LocalWritePermissionHardener.Result.PREEXISTING_PRESERVED,
                hardener.hardenDirectory(existing));
        if (before != null) {
            assertEquals(before, Files.getPosixFilePermissions(existing, LinkOption.NOFOLLOW_LINKS));
        }
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void refusesPreexistingPosixDirectoryWritableByOtherUsers() throws Exception {
        Path existing = tempDir.resolve("shared-parent");
        Files.createDirectory(existing);

        Files.setPosixFilePermissions(existing, EnumSet.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE,
                PosixFilePermission.GROUP_READ,
                PosixFilePermission.GROUP_WRITE,
                PosixFilePermission.GROUP_EXECUTE));

        assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().hardenDirectory(existing));
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void refusesWritablePosixAncestorEvenWhenSensitiveChildIsOwnerOnly() throws Exception {
        Path shared = tempDir.resolve("shared-ancestor");
        Files.createDirectory(shared);

        Files.setPosixFilePermissions(shared, EnumSet.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE,
                PosixFilePermission.GROUP_READ,
                PosixFilePermission.GROUP_WRITE,
                PosixFilePermission.GROUP_EXECUTE));

        Path sensitive = shared.resolve("private");
        assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().hardenDirectory(sensitive));
    }

    @Test
    void hardensDirectoryThatAppearsInCreateRace() throws Exception {
        Path raced = tempDir.resolve("raced");
        AtomicBoolean injected = new AtomicBoolean();
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(path -> {
            if (path.equals(raced) && injected.compareAndSet(false, true)) {
                Files.createDirectory(path);
                PosixFileAttributeView posix = Files.getFileAttributeView(
                        path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
                if (posix != null) {
                    Files.setPosixFilePermissions(path, EnumSet.allOf(PosixFilePermission.class));
                }
            }
        });

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, hardener.hardenDirectory(raced));
        assertTrue(injected.get());
        PosixFileAttributeView posix = Files.getFileAttributeView(
                raced, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            assertEquals(Set.of(
                            PosixFilePermission.OWNER_READ,
                            PosixFilePermission.OWNER_WRITE,
                            PosixFilePermission.OWNER_EXECUTE),
                    Files.getPosixFilePermissions(raced, LinkOption.NOFOLLOW_LINKS));
        }
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void refusesAclDirectoryGrantingMutationToBroadPrincipalWhenAclIsAvailable() throws Exception {
        Path existing = tempDir.resolve("acl-shared-parent");
        Files.createDirectory(existing);
        AclFileAttributeView view = Files.getFileAttributeView(existing, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        assertTrue(view != null, "an NTFS directory exposes an ACL view");
        GroupPrincipal broad = broadGroupPrincipal();
        assumeTrue(broad != null, "no broad group could be resolved from its well-known SID");

        List<AclEntry> acl = new ArrayList<>(view.getAcl());
        acl.add(0, AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(broad)
                .setPermissions(
                        AclEntryPermission.WRITE_DATA,
                        AclEntryPermission.APPEND_DATA,
                        AclEntryPermission.DELETE_CHILD)
                .build());
        view.setAcl(acl);

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().hardenDirectory(existing));
        assertTrue(refused.getMessage().startsWith(
                        "Sensitive path ACL grants replacement or mutation rights to an untrusted principal: "),
                refused.getMessage());
        assertTrue(refused.getMessage().endsWith("(" + broad.getName() + ")"), refused.getMessage());
    }

    /**
     * The permissions are read at the creation of the file: a descriptor another account opens before a later
     * restriction keeps reading, so the final state proves nothing. Under an umask that already removes every right of
     * the other accounts the file is private either way, hence the control file that shows what the umask leaves.
     */
    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void createsAPrivateFileWithItsFinalPosixPermissionsInADirectoryOthersCanTraverse() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("traversable"));
        Set<PosixFilePermission> traversable = PosixFilePermissions.fromString("rwxr-xr-x");
        Files.setPosixFilePermissions(directory, traversable);
        Path control = Files.createFile(directory.resolve("control"));
        assumeTrue(Files.getPosixFilePermissions(control).contains(PosixFilePermission.OTHERS_READ),
                "the umask of this process already hides a new file from the other accounts");
        AtomicReference<Set<PosixFilePermission>> atCreation = new AtomicReference<>();
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(
                LocalWritePermissionHardener.DirectoryCreationObserver.NONE,
                path -> atCreation.set(Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS)));

        assertEquals(LocalWritePermissionHardener.Result.HARDENED,
                hardener.createPrivateFile(directory.resolve("secret")));

        assertEquals(PosixFilePermissions.fromString("rw-------"), atCreation.get());
        assertEquals(traversable, Files.getPosixFilePermissions(directory, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void createsAPrivateFileThatInheritsNoReadRightFromItsDirectory() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("acl-readable"));
        GroupPrincipal broad = broadGroupPrincipal();
        assumeTrue(broad != null, "no broad group could be resolved from its well-known SID");
        AclFileAttributeView view = Files.getFileAttributeView(
                directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        List<AclEntry> acl = new ArrayList<>(view.getAcl());
        acl.add(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(broad)
                .setPermissions(AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES)
                .setFlags(AclEntryFlag.FILE_INHERIT)
                .build());
        view.setAcl(acl);
        Path control = Files.createFile(directory.resolve("control"));
        assertTrue(grantsAnythingTo(broad, control), "an ordinary file inherits the read right of its directory");
        AtomicReference<List<AclEntry>> atCreation = new AtomicReference<>();
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(
                LocalWritePermissionHardener.DirectoryCreationObserver.NONE,
                path -> atCreation.set(Files.getFileAttributeView(
                        path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).getAcl()));

        assertEquals(LocalWritePermissionHardener.Result.HARDENED,
                hardener.createPrivateFile(directory.resolve("secret")));

        UserPrincipal account = FileSystems.getDefault().getUserPrincipalLookupService()
                .lookupPrincipalByName(System.getProperty("user.name"));
        assertEquals(List.of(account), atCreation.get().stream().map(AclEntry::principal).toList(),
                "the only account the file names at its creation is the one that runs MORPHEUS");
    }

    /**
     * An elevated Windows process creates files the Administrators group owns, a group that is disabled for the other
     * processes of the same account. A file whose owner is not the account that runs MORPHEUS is played here by a
     * runtime account that is a group this process belongs to, so that no elevation is needed.
     */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void aPrivateFileStaysOpenToTheRuntimeAccountWhenAnotherTrustedPrincipalOwnsIt() throws Exception {
        UserPrincipal owner = Files.getOwner(Files.createFile(tempDir.resolve("control")));
        GroupPrincipal runtime = broadGroupPrincipal();
        assumeTrue(runtime != null, "no broad group could be resolved from its well-known SID");
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(
                LocalWritePermissionHardener.DirectoryCreationObserver.NONE,
                LocalWritePermissionHardener.FileCreationObserver.NONE,
                trustedOnTheWayTo(tempDir, owner),
                runtime);
        Path file = tempDir.resolve("secret");

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, hardener.createPrivateFile(file));

        assertEquals(owner, Files.getOwner(file, LinkOption.NOFOLLOW_LINKS));
        assertEquals(List.of(runtime), Files.getFileAttributeView(
                        file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).getAcl().stream()
                .map(AclEntry::principal).toList(), "the clients of the account open the file, elevated or not");
        assertEquals(LocalWritePermissionHardener.Result.WRITE_PROTECTED, hardener.requireWriteProtectedFile(file));
    }

    /** Every principal the directory and its ancestors name: their protection is not the subject of the test. */
    private static Set<UserPrincipal> trustedOnTheWayTo(Path directory, UserPrincipal owner) throws IOException {
        Set<UserPrincipal> trusted = new HashSet<>(Set.of(owner));
        for (Path current = directory.toAbsolutePath(); current != null; current = current.getParent()) {
            trusted.add(Files.getOwner(current, LinkOption.NOFOLLOW_LINKS));
            Files.getFileAttributeView(current, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                    .getAcl().forEach(entry -> trusted.add(entry.principal()));
        }
        return trusted;
    }

    private static boolean grantsAnythingTo(UserPrincipal principal, Path file) throws IOException {
        return Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .getAcl().stream()
                .anyMatch(entry -> entry.type() == AclEntryType.ALLOW && entry.principal().equals(principal));
    }

    /** The observer plays a file system that accepts the permissions of a new file and does not apply them. */
    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void refusesAPrivateFileThatComesOutReadableByOtherAccounts() {
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(
                LocalWritePermissionHardener.DirectoryCreationObserver.NONE,
                path -> Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-r--r--")));

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.createPrivateFile(tempDir.resolve("secret")));

        assertEquals("A private local file is open to other accounts after its creation", refused.getMessage());
    }

    @Test
    void anAclIsPrivateOnlyWhenItGrantsAccessToItsOwnerAndNoOther() {
        UserPrincipal owner = () -> "owner";
        UserPrincipal other = () -> "other";
        AclEntry forOwner = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner).build();
        AclEntry forOther = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(other).build();
        AclEntry denied = AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(other).build();

        assertTrue(LocalWritePermissionHardener.grantsAccessOnlyTo(owner, List.of(denied, forOwner)));
        assertFalse(LocalWritePermissionHardener.grantsAccessOnlyTo(owner, List.of(forOwner, forOther)));
        assertFalse(LocalWritePermissionHardener.grantsAccessOnlyTo(owner, List.of()));
    }

    @Test
    void theAclAPrivateFileIsCreatedWithNamesItsOwnerAlone() {
        UserPrincipal owner = () -> "owner";

        FileAttribute<?> attribute = LocalWritePermissionHardener.ownerOnlyFileAttribute(false, owner);

        assertEquals("acl:acl", attribute.name());
        assertEquals(List.of(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(owner)
                .setPermissions(EnumSet.complementOf(EnumSet.of(AclEntryPermission.DELETE_CHILD)))
                .build()), attribute.value());
    }

    @Test
    void refusesToCreateAPrivateFileForAnAccountItCannotResolve() {
        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> LocalWritePermissionHardener.ownerOnlyFileAttribute(false, null));

        assertEquals("Cannot create a private local file: the account running MORPHEUS cannot be resolved",
                refused.getMessage());
    }

    @Test
    void refusesToCreateAPrivateFileOverAnExistingOneAndLeavesItUnchanged() throws Exception {
        Path existing = tempDir.resolve("existing.txt");
        Files.writeString(existing, "content");

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().createPrivateFile(existing));

        assertEquals("Cannot create a private local file", refused.getMessage());
        assertEquals("content", Files.readString(existing));
    }

    @Test
    void acceptsAHardenedFileWithoutChangingIt() throws Exception {
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Path file = tempDir.resolve("hardened.txt");
        Files.writeString(file, "content");
        hardener.hardenFile(file);
        String before = Files.readString(file);

        assertEquals(LocalWritePermissionHardener.Result.WRITE_PROTECTED, hardener.requireWriteProtectedFile(file));
        assertEquals(before, Files.readString(file));
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void refusesAFileWritableByTheGroupAndLeavesItsModeUnchanged() throws Exception {
        Path file = tempDir.resolve("group-writable.txt");
        Files.writeString(file, "content");
        Set<PosixFilePermission> groupWritable = EnumSet.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.GROUP_READ,
                PosixFilePermission.GROUP_WRITE);
        Files.setPosixFilePermissions(file, groupWritable);

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().requireWriteProtectedFile(file));

        assertEquals("Sensitive file must not be writable by group or other users", refused.getMessage());
        assertEquals(groupWritable, Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void acceptsAFileReadableByTheGroupButWritableByNoOtherAccount() throws Exception {
        Path file = tempDir.resolve("group-readable.txt");
        Files.writeString(file, "content");
        Files.setPosixFilePermissions(file, EnumSet.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.GROUP_READ));

        assertEquals(
                LocalWritePermissionHardener.Result.WRITE_PROTECTED,
                new LocalWritePermissionHardener().requireWriteProtectedFile(file));
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void refusesAFileWhoseAclGrantsAWriteRightToABroadPrincipal() throws Exception {
        Path file = tempDir.resolve("acl-shared.txt");
        Files.writeString(file, "content");
        AclFileAttributeView view = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        assertTrue(view != null, "an NTFS file exposes an ACL view");
        GroupPrincipal broad = broadGroupPrincipal();
        assumeTrue(broad != null, "no broad group could be resolved from its well-known SID");
        List<AclEntry> acl = new ArrayList<>(view.getAcl());
        acl.add(0, AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(broad)
                .setPermissions(AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA)
                .build());
        view.setAcl(acl);

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().requireWriteProtectedFile(file));

        assertEquals(
                "Sensitive file ACL grants a write right to an untrusted principal (" + broad.getName() + ")",
                refused.getMessage());
    }

    @Test
    void refusesANonRegularFileWhenAskedToVerifyAFile() throws Exception {
        Path directory = tempDir.resolve("verify-not-a-file");
        Files.createDirectory(directory);

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().requireWriteProtectedFile(directory));

        assertEquals("Sensitive file must be a regular file", refused.getMessage());
    }

    @Test
    void refusesNonRegularFileTargets() throws Exception {
        Path directory = tempDir.resolve("not-a-file");
        Files.createDirectory(directory);

        assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new LocalWritePermissionHardener().hardenFile(directory));
    }

    /**
     * A broad group, found by its well-known SID rather than its name: "Everyone" is "Tout le monde" on a French
     * Windows, where looking it up by its English name resolved nothing and the test passed having verified nothing.
     * The JDK looks principals up by name only, so the SID is translated to the local name by the platform.
     */
    private GroupPrincipal broadGroupPrincipal() throws IOException {
        for (String sid : List.of("S-1-1-0", "S-1-5-32-545")) {
            String localName = localNameOfSid(sid);
            if (localName == null) continue;
            try {
                return FileSystems.getDefault().getUserPrincipalLookupService().lookupPrincipalByGroupName(localName);
            } catch (UserPrincipalNotFoundException ignored) {
                // Try the next well-known SID.
            }
        }
        return null;
    }

    /** Windows PowerShell ships with Windows, at a fixed place under the system root; the PATH is not relied on. */
    private static String windowsPowerShell() {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null) return "powershell";
        Path shipped = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        return Files.isRegularFile(shipped) ? shipped.toString() : "powershell";
    }

    private static String localNameOfSid(String sid) {
        try {
            Process process = new ProcessBuilder(windowsPowerShell(), "-NoProfile", "-NonInteractive", "-Command",
                    "(New-Object System.Security.Principal.SecurityIdentifier('" + sid + "'))"
                            + ".Translate([System.Security.Principal.NTAccount]).Value")
                    .redirectErrorStream(true)
                    .start();
            // Bounded before reading: reading first would wait on the stream of a hung PowerShell without limit.
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return process.exitValue() != 0 || output.isEmpty() ? null : output;
        } catch (IOException interruptedOrMissing) {
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
