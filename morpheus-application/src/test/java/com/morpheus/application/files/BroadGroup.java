package com.morpheus.application.files;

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
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/** A group that holds the other accounts of a Windows host, and the read right a directory hands down to it. */
public final class BroadGroup {
    private BroadGroup() {
    }

    /** Creates a directory whose new files the group can read, unless they are created with permissions of their own. */
    public static GroupPrincipal readsWhatIsCreatedIn(Path directory) throws IOException {
        Files.createDirectory(directory);
        return grant(directory, Set.of(AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES),
                Set.of(AclEntryFlag.FILE_INHERIT));
    }

    /** Lets the group create files in an existing directory. */
    public static void canWriteIn(Path directory) throws IOException {
        grant(directory, Set.of(AclEntryPermission.ADD_FILE, AclEntryPermission.READ_ATTRIBUTES), Set.of());
    }

    private static GroupPrincipal grant(
            Path directory, Set<AclEntryPermission> permissions, Set<AclEntryFlag> flags) throws IOException {
        GroupPrincipal broad = principal();
        AclFileAttributeView view = Files.getFileAttributeView(
                directory, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        List<AclEntry> acl = new ArrayList<>(view.getAcl());
        acl.add(AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(broad)
                .setPermissions(permissions)
                .setFlags(flags)
                .build());
        view.setAcl(acl);
        return broad;
    }

    public static boolean isGrantedAnythingOn(GroupPrincipal group, Path file) throws IOException {
        return Files.getFileAttributeView(file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .getAcl().stream()
                .anyMatch(entry -> entry.type() == AclEntryType.ALLOW && entry.principal().equals(group));
    }

    /**
     * Found by its well-known SID rather than its name: "Everyone" is "Tout le monde" on a French Windows, where
     * looking it up by its English name resolves nothing and lets a test pass having verified nothing. The JDK looks
     * principals up by name only, so the SID is translated to the local name by the platform.
     */
    public static GroupPrincipal principal() {
        return Broad.RESOLVED.orFail();
    }

    /**
     * The account of the local services, which no test process runs as: what is granted to it alone is closed to the
     * test. Its name has no accent in the languages where the one of the system does, which the translation garbles.
     */
    static GroupPrincipal localService() {
        return LocalService.RESOLVED.orFail();
    }

    private static final class Broad {
        private static final Resolution RESOLVED = Resolution.ofFirst("S-1-1-0", "S-1-5-32-545");
    }

    private static final class LocalService {
        private static final Resolution RESOLVED = Resolution.ofFirst("S-1-5-19");
    }

    /** Windows PowerShell ships with Windows, at a fixed place under the system root; the PATH is not relied on. */
    private static String windowsPowerShell() {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null) return "powershell";
        Path shipped = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        return Files.isRegularFile(shipped) ? shipped.toString() : "powershell";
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
        Process process = new ProcessBuilder(windowsPowerShell(), "-NoProfile", "-NonInteractive", "-Command",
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
