package com.morpheus.integration.minos;

import com.morpheus.application.context.IntegrationStatusDisclosure;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.security.ExternalJarIntegrity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.GroupPrincipal;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipalNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The status of a peer whose pinned JAR is intact, asked by a JVM started with another temporary directory: the JDK
 * reads its location once. It prints the state, the message, and the message a caller outside the machine receives.
 */
public final class StatusUnderAnotherTemporaryDirectory {
    private StatusUnderAnotherTemporaryDirectory() {
    }

    public static void main(String[] args) {
        Path jar = Path.of(args[0]);
        Properties properties = new Properties();
        properties.setProperty(MinosIntegrationSettings.JAR_PROPERTY, jar.toString());
        properties.setProperty(MinosIntegrationSettings.JAR_SHA256_PROPERTY, ExternalJarIntegrity.sha256(jar));
        ExternalIntegrationStatus status =
                MinosIntegrationRuntime.resolve(Map.of(), properties, OperationalRecorder.noop()).status();
        System.out.println(status.state());
        System.out.println(status.message());
        System.out.println(IntegrationStatusDisclosure.project(status).message());
    }

    static List<String> ask(Path jar, Path temporaryDirectory, Path output) throws Exception {
        Process child = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Djava.io.tmpdir=" + temporaryDirectory,
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                StatusUnderAnotherTemporaryDirectory.class.getName(), jar.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .redirectOutput(output.toFile())
                .start();
        try {
            assertTrue(child.waitFor(60, TimeUnit.SECONDS), "the child JVM must exit");
        } finally {
            child.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
        }
        assertEquals(0, child.exitValue());
        return Files.readAllLines(output);
    }

    static void openToAnotherAccount(Path directory) throws IOException {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwxrwxrwx"));
            return;
        }
        GroupPrincipal everyone = everyone(directory);
        assumeTrue(everyone != null, "the group of every account has none of the expected names");
        AclFileAttributeView view = Files.getFileAttributeView(directory, AclFileAttributeView.class);
        List<AclEntry> acl = new ArrayList<>(view.getAcl());
        acl.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(everyone)
                .setPermissions(AclEntryPermission.ADD_FILE).build());
        view.setAcl(acl);
    }

    private static GroupPrincipal everyone(Path directory) throws IOException {
        for (String name : List.of("Everyone", "Tout le monde")) {
            try {
                return directory.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByGroupName(name);
            } catch (UserPrincipalNotFoundException otherLanguage) {
                // The next language is asked.
            }
        }
        return null;
    }
}
