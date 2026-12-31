package com.morpheus.application.files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.GroupPrincipal;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;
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
            UserPrincipal account = FileSystems.getDefault().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            assertTrue(acl != null && acl.getAcl().stream().allMatch(entry -> entry.principal().equals(account)));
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
        } catch (UnsupportedOperationException | IOException | SecurityException unavailable) {
            abort("symbolic links cannot be created in this environment");
        }

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class, () -> hardener.hardenFile(link));
        assertEquals("Refusing to harden a symbolic-link path", refused.getMessage());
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
        GroupPrincipal broad = BroadGroup.principal();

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
        Path directory = tempDir.resolve("acl-readable");
        GroupPrincipal broad = BroadGroup.readsWhatIsCreatedIn(directory);
        Path control = Files.createFile(directory.resolve("control"));
        assertTrue(BroadGroup.isGrantedAnythingOn(broad, control), "an ordinary file inherits the read right of its directory");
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
        GroupPrincipal runtime = BroadGroup.principal();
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
        assertFalse(Files.exists(tempDir.resolve("secret")), "a refused creation leaves no file");
    }

    @Test
    void aTemporaryFileIsEmptyPrivateAndNamedAfterWhatWasAsked() throws Exception {
        AtomicReference<String> atCreation = new AtomicReference<>();
        LocalWritePermissionHardener hardener = withFileObserver(path -> atCreation.set(permissionsOf(path)));

        Path file = hardener.createPrivateTemporaryFile("morpheus-private-", ".tmp");
        try {
            String name = file.getFileName().toString();
            assertTrue(name.startsWith("morpheus-private-") && name.endsWith(".tmp"), name);
            assertEquals(0L, Files.size(file));
            assertEquals(permissionsOf(file), atCreation.get(), "private from its creation, not restricted afterwards");
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void aTemporaryFileWhosePrivacyCannotBeVerifiedIsRefusedAndRemoved() {
        AtomicReference<Path> created = new AtomicReference<>();
        LocalWritePermissionHardener hardener = withFileObserver(path -> {
            created.set(path);
            throw new IOException("permissions cannot be read");
        });

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.createPrivateTemporaryFile("morpheus-private-", ".tmp"));

        assertEquals("Cannot create a private local file", refused.getMessage());
        assertFalse(Files.exists(created.get()), "a refused creation leaves no file");
    }

    @Test
    void anAclIsPrivateOnlyWhenItGrantsAccessToItsOwnerAndNoOther() {
        UserPrincipal owner = () -> "owner";
        UserPrincipal other = () -> "other";
        AclEntry forOwner = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner).build();
        AclEntry forOther = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(other).build();
        AclEntry denied = AclEntry.newBuilder().setType(AclEntryType.DENY).setPrincipal(other).build();

        assertTrue(LocalWritePermissionHardener.grantsAccessOnlyTo(Set.of(owner), List.of(denied, forOwner)));
        assertFalse(LocalWritePermissionHardener.grantsAccessOnlyTo(Set.of(owner), List.of(forOwner, forOther)));
        assertFalse(LocalWritePermissionHardener.grantsAccessOnlyTo(Set.of(owner), List.of()));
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
        GroupPrincipal broad = BroadGroup.principal();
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

    @Test
    void createsAnAbsentFilePrivateAndLeavesAPresentOneAsItIs() throws Exception {
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Path file = tempDir.resolve("state");

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, hardener.createPrivateFileIfAbsent(file));
        String created = permissionsOf(file);
        Path ordinary = Files.writeString(tempDir.resolve("ordinary"), "content");
        String before = permissionsOf(ordinary);

        assertEquals(LocalWritePermissionHardener.Result.PREEXISTING_PRESERVED,
                hardener.createPrivateFileIfAbsent(file));
        assertEquals(created, permissionsOf(file));
        assertEquals(LocalWritePermissionHardener.Result.PREEXISTING_PRESERVED,
                hardener.createPrivateFileIfAbsent(ordinary));
        assertEquals("content", Files.readString(ordinary));
        assertEquals(before, permissionsOf(ordinary));
    }

    @Test
    void aFileAnotherProcessCreatesMeanwhileIsPreservedWhenItMayExistAndRefusedWhenItMayNot() throws Exception {
        LocalWritePermissionHardener hardener = withFileObserver(new LocalWritePermissionHardener.FileCreationObserver() {
            @Override
            public void beforeCreate(Path path) throws IOException {
                Files.writeString(path, "the other process");
            }

            @Override
            public void afterCreate(Path path) {
                throw new AssertionError("this process created nothing");
            }
        });
        Path shared = tempDir.resolve("shared");
        Path exclusive = tempDir.resolve("exclusive");

        assertEquals(LocalWritePermissionHardener.Result.PREEXISTING_PRESERVED,
                hardener.createPrivateFileIfAbsent(shared));
        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.createPrivateFile(exclusive));

        assertEquals("Cannot create a private local file", refused.getMessage());
        assertEquals("the other process", Files.readString(shared));
        assertEquals("the other process", Files.readString(exclusive), "a file this call did not create is not removed");
    }

    @Test
    void aCreationWhoseVerificationFailsLeavesNoFile() {
        LocalWritePermissionHardener hardener = withFileObserver(path -> {
            throw new IOException("permissions cannot be read");
        });
        Path file = tempDir.resolve("secret");

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.createPrivateFileIfAbsent(file));

        assertEquals("Cannot create a private local file", refused.getMessage());
        assertFalse(Files.exists(file));
    }

    @Test
    void aRefusedCreationKeepsASharedFileThatAnotherProcessAlreadyFilled() throws Exception {
        LocalWritePermissionHardener hardener = withFileObserver(path -> {
            Files.writeString(path, "the other process");
            throw new IOException("permissions cannot be read");
        });
        Path shared = tempDir.resolve("shared");
        Path exclusive = tempDir.resolve("exclusive");

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.createPrivateFileIfAbsent(shared));
        assertThrows(LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.createPrivateFile(exclusive));

        assertEquals("Cannot create a private local file", refused.getMessage());
        assertEquals("the other process", Files.readString(shared));
        assertFalse(Files.exists(exclusive));
    }

    /** The observer plays a file system that accepts the restriction of an existing file and does not apply it. */
    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void refusesAnExistingFileThatStaysReadableAfterItsRestriction() throws Exception {
        Path file = Files.writeString(tempDir.resolve("existing"), "content");
        LocalWritePermissionHardener hardener = withFileObserver(new LocalWritePermissionHardener.FileCreationObserver() {
            @Override
            public void afterCreate(Path path) {
                throw new AssertionError("nothing is created");
            }

            @Override
            public void afterRestriction(Path path) throws IOException {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-r--r--"));
            }
        });

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class, () -> hardener.hardenFile(file));

        assertEquals("A local file stays open to other accounts after its restriction", refused.getMessage());
        assertEquals("content", Files.readString(file));
    }

    /**
     * An elevated process creates files the Administrators group owns. Restricting such a file to its owner would shut
     * the other processes of the account out; the runtime account is played by a group, as above.
     */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void aFileAlreadyPrivateToTheRuntimeAccountIsNotGivenToItsOwner() throws Exception {
        UserPrincipal owner = Files.getOwner(Files.createFile(tempDir.resolve("control")));
        GroupPrincipal runtime = BroadGroup.principal();
        LocalWritePermissionHardener hardener = runningAs(runtime, owner, LocalWritePermissionHardener.FileCreationObserver.NONE);
        Path file = tempDir.resolve("journal");
        hardener.createPrivateFile(file);
        String before = permissionsOf(file);

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, hardener.hardenFile(file));
        assertEquals(before, permissionsOf(file));

        Path open = Files.writeString(tempDir.resolve("open"), "content");
        assertEquals(LocalWritePermissionHardener.Result.HARDENED, hardener.hardenFile(open));
        assertEquals(List.of(runtime).toString(), permissionsOf(open));
        assertEquals("content", Files.readString(open));
        assertEquals(owner, Files.getOwner(open, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void theDirectoriesCreatedAreOpenToTheRuntimeAccountWhoeverOwnsThem() throws Exception {
        UserPrincipal owner = Files.getOwner(Files.createFile(tempDir.resolve("control")));
        GroupPrincipal runtime = BroadGroup.principal();
        LocalWritePermissionHardener hardener = runningAs(runtime, owner, LocalWritePermissionHardener.FileCreationObserver.NONE);
        Path state = tempDir.resolve("owned-state");
        Path backups = state.resolve("backups");

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, hardener.hardenDirectory(backups));

        assertEquals(List.of(runtime).toString(), permissionsOf(state));
        assertEquals(List.of(runtime).toString(), permissionsOf(backups));
    }

    /** The observer plays a second process of the account, which opens the file and restricts it in between. */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void aSecondOpenerThatRestrictsTheFileMeanwhileDoesNotMakeTheCreationFail() throws Exception {
        UserPrincipal owner = Files.getOwner(Files.createFile(tempDir.resolve("control")));
        GroupPrincipal runtime = BroadGroup.principal();
        LocalWritePermissionHardener second = runningAs(runtime, owner, LocalWritePermissionHardener.FileCreationObserver.NONE);
        LocalWritePermissionHardener first = runningAs(runtime, owner, second::hardenFile);
        Path file = tempDir.resolve("shared.db");

        assertEquals(LocalWritePermissionHardener.Result.HARDENED, first.createPrivateFileIfAbsent(file));

        assertTrue(Files.exists(file));
        assertEquals(List.of(runtime).toString(), permissionsOf(file));
    }

    /** An account resolved by mistake is played by one this process does not run as. */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void anExistingFileTheRestrictionWouldCloseToThisProcessKeepsItsPermissionsAndIsRefused() throws Exception {
        Path file = Files.writeString(tempDir.resolve("existing.db"), "content");
        UserPrincipal owner = Files.getOwner(file);
        GroupPrincipal mistaken = BroadGroup.localService();
        AclFileAttributeView view = Files.getFileAttributeView(
                file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        List<AclEntry> before = view.getAcl();
        LocalWritePermissionHardener hardener = runningAs(mistaken, owner, LocalWritePermissionHardener.FileCreationObserver.NONE);

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class, () -> hardener.hardenFile(file));

        assertEquals("Local storage restricted to the account running MORPHEUS is closed to this process",
                refused.getMessage());
        assertEquals(before, view.getAcl());
        assertEquals("content", Files.readString(file));
    }

    /** The last directory is created by another process meanwhile, so its permissions are given back instead. */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void whatIsCreatedClosedToThisProcessIsRefusedAndNotLeftBehind() throws Exception {
        UserPrincipal owner = Files.getOwner(Files.createFile(tempDir.resolve("control")));
        GroupPrincipal mistaken = BroadGroup.localService();
        String closed = "Local storage restricted to the account running MORPHEUS is closed to this process";
        Path absent = tempDir.resolve("absent");

        assertEquals(closed, assertThrows(LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> runningAs(mistaken, owner, LocalWritePermissionHardener.FileCreationObserver.NONE)
                        .hardenDirectory(absent.resolve("child"))).getMessage());
        assertFalse(Files.exists(absent));
        assertEquals(closed, assertThrows(LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> runningAs(mistaken, owner, LocalWritePermissionHardener.FileCreationObserver.NONE)
                        .createPrivateFile(absent)).getMessage());
        assertFalse(Files.exists(absent));

        Path raced = tempDir.resolve("raced");
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(
                Files::createDirectory, LocalWritePermissionHardener.FileCreationObserver.NONE,
                trustedOnTheWayTo(tempDir, owner), mistaken);
        assertEquals(closed, assertThrows(LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> hardener.hardenDirectory(raced)).getMessage());
        try (var entries = Files.list(raced)) {
            assertEquals(0, entries.count());
        }
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "the JDK exposes no ACL view on Linux or macOS")
    void anAccountThatCannotBeResolvedRefusesTheRestrictionAndLeavesTheFileAsItIs() throws Exception {
        Path file = Files.writeString(tempDir.resolve("existing.db"), "content");
        UserPrincipal owner = Files.getOwner(file);
        String before = permissionsOf(file);
        LocalWritePermissionHardener hardener = runningAs(null, owner, LocalWritePermissionHardener.FileCreationObserver.NONE);

        for (Executable restriction : List.<Executable>of(
                () -> hardener.hardenFile(file), () -> hardener.hardenDirectory(tempDir.resolve("absent")))) {
            assertEquals("Cannot restrict local storage: the account running MORPHEUS cannot be resolved", assertThrows(
                    LocalWritePermissionHardener.LocalWritePermissionException.class, restriction).getMessage());
        }

        assertEquals(before, permissionsOf(file));
        assertFalse(Files.exists(tempDir.resolve("absent")));
    }

    /** Without elevation, this process may not write the permissions of a file the Administrators group owns. */
    @Test
    void permissionsThatCannotBeGivenBackAreNamedInTheRefusal() {
        List<AclEntry> given = new ArrayList<>();
        AccessDeniedException denied = new AccessDeniedException("file");

        assertEquals("Local storage restricted to the account running MORPHEUS is closed to this process",
                LocalWritePermissionHardener.closedToThisProcess(ignored -> given.add(null), List.of()).getMessage());
        assertEquals(1, given.size());

        LocalWritePermissionHardener.UnusableAccountException stuck =
                LocalWritePermissionHardener.closedToThisProcess(ignored -> {
                    throw denied;
                }, List.of());
        assertEquals("Local storage restricted to the account running MORPHEUS is closed to this process, and its former"
                + " permissions cannot be given back", stuck.getMessage());
        assertSame(denied, stuck.getCause());
    }

    private LocalWritePermissionHardener runningAs(
            UserPrincipal runtime, UserPrincipal owner, LocalWritePermissionHardener.FileCreationObserver observer)
            throws IOException {
        return new LocalWritePermissionHardener(LocalWritePermissionHardener.DirectoryCreationObserver.NONE, observer,
                trustedOnTheWayTo(tempDir, owner), runtime);
    }

    /** Every missing directory is private when it appears, not only once the last one has been restricted. */
    @Test
    void createsEachMissingDirectoryWithItsFinalPermissions() throws Exception {
        List<String> atCreation = new ArrayList<>();
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener(
                new LocalWritePermissionHardener.DirectoryCreationObserver() {
                    @Override
                    public void beforeCreate(Path path) {
                        assertFalse(Files.exists(path));
                    }

                    @Override
                    public void afterCreate(Path path) throws IOException {
                        atCreation.add(permissionsOf(path));
                    }
                });

        assertEquals(LocalWritePermissionHardener.Result.HARDENED,
                hardener.hardenDirectory(tempDir.resolve("state").resolve("backups")));

        String ownerOnly = Files.getFileAttributeView(tempDir, PosixFileAttributeView.class) != null
                ? "rwx------"
                : List.of(FileSystems.getDefault().getUserPrincipalLookupService()
                        .lookupPrincipalByName(System.getProperty("user.name"))).toString();
        assertEquals(List.of(ownerOnly, ownerOnly), atCreation);
    }

    private static LocalWritePermissionHardener withFileObserver(
            LocalWritePermissionHardener.FileCreationObserver observer) {
        return new LocalWritePermissionHardener(LocalWritePermissionHardener.DirectoryCreationObserver.NONE, observer);
    }

    /** The POSIX mode, or the principals the ACL grants something to. */
    private static String permissionsOf(Path path) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null) {
            return PosixFilePermissions.toString(Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS));
        }
        return Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS).getAcl().stream()
                .filter(entry -> entry.type() == AclEntryType.ALLOW).map(AclEntry::principal).toList().toString();
    }
}
