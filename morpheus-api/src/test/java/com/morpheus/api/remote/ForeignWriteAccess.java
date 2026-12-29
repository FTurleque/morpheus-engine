package com.morpheus.api.remote;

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
import java.nio.file.attribute.GroupPrincipal;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Lets another account of the host write a file, on a POSIX file system and on an ACL one, and says what it did. */
final class ForeignWriteAccess {
    private ForeignWriteAccess() {
    }

    /** Grants the write right to the group on a POSIX file system, to a broad group on an ACL one. */
    static void grant(Path file) throws IOException {
        if (Files.getFileAttributeView(file, java.nio.file.attribute.PosixFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS) != null) {
            Set<PosixFilePermission> permissions = new HashSet<>(Files.getPosixFilePermissions(file));
            permissions.add(PosixFilePermission.GROUP_WRITE);
            Files.setPosixFilePermissions(file, permissions);
            return;
        }
        AclFileAttributeView view = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        assumeTrue(view != null, "the file system exposes neither POSIX permissions nor an ACL");
        GroupPrincipal broad = broadGroupPrincipal();
        assumeTrue(broad != null, "no broad group could be resolved from its well-known SID");
        List<AclEntry> acl = new ArrayList<>(view.getAcl());
        acl.add(0, AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(broad)
                .setPermissions(AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA)
                .build());
        view.setAcl(acl);
    }

    /** Creates a directory whose new files the other accounts can read, unless created with permissions of their own. */
    static Path readableWhatIsCreatedIn(Path directory) throws IOException {
        Files.createDirectory(directory);
        AclFileAttributeView view = Files.getFileAttributeView(
                directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwxr-xr-x"));
        } else {
            GroupPrincipal broad = broadGroupPrincipal();
            assumeTrue(broad != null, "no broad group could be resolved from its well-known SID");
            List<AclEntry> acl = new ArrayList<>(view.getAcl());
            acl.add(AclEntry.newBuilder()
                    .setType(AclEntryType.ALLOW)
                    .setPrincipal(broad)
                    .setPermissions(AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES)
                    .setFlags(AclEntryFlag.FILE_INHERIT)
                    .build());
            view.setAcl(acl);
        }
        Path control = Files.createFile(directory.resolve("control"));
        assumeTrue(isOpen(control), "the umask of this process already hides a new file from the other accounts");
        Files.delete(control);
        return directory;
    }

    /** Whether the other accounts are granted anything at all on the path. */
    static boolean isOpen(Path path) throws IOException {
        AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            return !PosixFilePermissions.fromString("rwx------")
                    .containsAll(Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS));
        }
        GroupPrincipal broad = broadGroupPrincipal();
        return view.getAcl().stream()
                .anyMatch(entry -> entry.type() == AclEntryType.ALLOW && entry.principal().equals(broad));
    }

    /** What the permissions of the file are, comparable before and after to show that nothing changed them. */
    static String describe(Path file) throws IOException {
        AclFileAttributeView view = Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view != null) {
            return view.getAcl().toString();
        }
        return Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS).stream().sorted().toList().toString();
    }

    private static GroupPrincipal broadGroupPrincipal() throws IOException {
        for (String sid : List.of("S-1-1-0", "S-1-5-32-545")) {
            String localName = localNameOfSid(sid);
            if (localName == null) continue;
            try {
                return FileSystems.getDefault().getUserPrincipalLookupService().lookupPrincipalByGroupName(localName);
            } catch (UserPrincipalNotFoundException ignored) {
                continue;
            }
        }
        return null;
    }

    private static String localNameOfSid(String sid) {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null) return null;
        Path shipped = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        try {
            Process process = new ProcessBuilder(shipped.toString(), "-NoProfile", "-NonInteractive", "-Command",
                    "(New-Object System.Security.Principal.SecurityIdentifier('" + sid + "'))"
                            + ".Translate([System.Security.Principal.NTAccount]).Value")
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return process.exitValue() != 0 || output.isEmpty() ? null : output;
        } catch (IOException missing) {
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
