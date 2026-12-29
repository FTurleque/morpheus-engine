package com.morpheus.store.sqlite.runtime;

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
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What the other accounts of the host can do with a file, on a POSIX file system and on an ACL one.
 *
 * <p>On Windows they are played by a broad group, found by its well-known SID: its name follows the language of the
 * system, and a group looked up by its English name lets a test pass having verified nothing.</p>
 */
final class OtherAccounts {
    private OtherAccounts() {
    }

    /** Creates a directory whose new files they can read, unless a file is created with permissions of its own. */
    static Path canReadWhatIsCreatedIn(Path directory) throws IOException {
        Files.createDirectory(directory);
        if (posix(directory)) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwxr-xr-x"));
        } else {
            grant(directory, AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES);
        }
        Path control = Files.createFile(directory.resolve("control"));
        assumeTrue(canOpen(control), "the umask of this process already hides a new file from the other accounts");
        Files.delete(control);
        return directory;
    }

    static void letWriteIn(Path directory) throws IOException {
        if (posix(directory)) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwxrwxrwx"));
        } else {
            grant(directory, AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA);
        }
    }

    static void letRead(Path file) throws IOException {
        if (posix(file)) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        } else {
            grant(file, AclEntryPermission.READ_DATA);
        }
    }

    /** Whether they are granted anything at all on the path. */
    static boolean canOpen(Path path) throws IOException {
        if (posix(path)) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS);
            return !PosixFilePermissions.fromString("rwx------").containsAll(permissions);
        }
        GroupPrincipal group = group();
        return acl(path).getAcl().stream()
                .anyMatch(entry -> entry.type() == AclEntryType.ALLOW && entry.principal().equals(group));
    }

    /** The permissions of the path as text, to compare them before and after. */
    static String permissions(Path path) throws IOException {
        return posix(path)
                ? PosixFilePermissions.toString(Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS))
                : acl(path).getAcl().toString();
    }

    private static void grant(Path path, AclEntryPermission... permissions) throws IOException {
        AclEntry.Builder entry = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(group())
                .setPermissions(permissions);
        if (Files.isDirectory(path)) {
            entry.setFlags(AclEntryFlag.FILE_INHERIT);
        }
        List<AclEntry> entries = new ArrayList<>(acl(path).getAcl());
        entries.add(entry.build());
        acl(path).setAcl(entries);
    }

    private static boolean posix(Path path) {
        return Files.getFileAttributeView(path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS) != null;
    }

    private static AclFileAttributeView acl(Path path) {
        AclFileAttributeView view = Files.getFileAttributeView(
                path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        assumeTrue(view != null, "the file system exposes neither POSIX permissions nor an ACL");
        return view;
    }

    private static GroupPrincipal group() {
        return Broad.RESOLVED.orFail();
    }

    private static final class Broad {
        private static final Resolution RESOLVED = Resolution.ofFirst("S-1-1-0", "S-1-5-32-545");
    }

    /** What one resolution gave, kept for the whole JVM: a PowerShell is started for it, and a failure keeps its cause. */
    private record Resolution(GroupPrincipal group, String failure) {
        static Resolution ofFirst(String... sids) {
            List<String> failures = new ArrayList<>();
            for (String sid : sids) {
                try {
                    return new Resolution(FileSystems.getDefault().getUserPrincipalLookupService()
                            .lookupPrincipalByGroupName(localNameOfSid(sid)), null);
                } catch (UserPrincipalNotFoundException unknown) {
                    failures.add(sid + ": no group is named " + unknown.getName());
                } catch (IOException unresolved) {
                    failures.add(sid + ": " + unresolved);
                }
            }
            return new Resolution(null, String.join("; ", failures));
        }

        GroupPrincipal orFail() {
            assertNotNull(group, () -> "no group could be resolved from its well-known SID: " + failure);
            return group;
        }
    }

    private static String localNameOfSid(String sid) throws IOException {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null) throw new IOException("the SystemRoot variable is missing");
        Path shipped = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        Process process = new ProcessBuilder(shipped.toString(), "-NoProfile", "-NonInteractive", "-Command",
                "(New-Object System.Security.Principal.SecurityIdentifier('" + sid + "'))"
                        + ".Translate([System.Security.Principal.NTAccount]).Value")
                .redirectErrorStream(true)
                .start();
        try {
            // Bounded before reading: reading first would wait on the stream of a hung PowerShell without limit.
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                throw new IOException("PowerShell gave no answer within 30 seconds");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while PowerShell was running", interrupted);
        } finally {
            process.destroyForcibly();
        }
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (process.exitValue() != 0 || output.isEmpty()) {
            throw new IOException("PowerShell exited with code " + process.exitValue() + " and wrote: " + output);
        }
        return output;
    }
}
