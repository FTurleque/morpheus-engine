package com.morpheus.application.security;

import com.morpheus.application.files.BroadGroup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

class ExternalJarIntegrityTest {
    @TempDir
    Path temp;

    @Test
    void acceptsExactDigestAndRejectsSubstitution() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        String trusted = ExternalJarIntegrity.sha256(jar);
        assertEquals(jar.toAbsolutePath().normalize(), ExternalJarIntegrity.verifySha256(jar, trusted));

        Files.writeString(jar, "substituted-content");
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> ExternalJarIntegrity.verifySha256(jar, trusted));
        assertTrue(failure.getMessage().startsWith(
                "external JAR integrity mismatch for plugin.jar: expected=" + trusted + " actual="),
                failure::getMessage);
    }

    @Test
    void stagesVerifiedCopyThatIsIndependentFromOriginalPathAfterVerification() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        String trusted = ExternalJarIntegrity.sha256(jar);

        Path staged = ExternalJarIntegrity.stageVerifiedCopy(jar, trusted);
        try {
            assertNotEquals(jar.toAbsolutePath().normalize(), staged);
            assertEquals(trusted, ExternalJarIntegrity.sha256(staged));
            assertEquals("trusted-content", Files.readString(staged));

            Files.writeString(jar, "substituted-after-staging");
            assertNotEquals(trusted, ExternalJarIntegrity.sha256(jar));
            assertEquals(trusted, ExternalJarIntegrity.sha256(staged));
            assertEquals("trusted-content", Files.readString(staged));
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    @Test
    void aStagedCopyIsNamedWithoutAnyPartOfThePin() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        String trusted = ExternalJarIntegrity.sha256(jar);

        Path staged = ExternalJarIntegrity.stageVerifiedCopy(jar, trusted);
        try {
            String name = staged.getFileName().toString();
            assertTrue(name.startsWith("morpheus-trusted-plugin-"), name);
            assertFalse(name.contains(trusted.substring(0, 12)), name);
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    @Test
    void noOtherAccountCanOpenTheStagedCopyWhileItIsCreatedAndFilled() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        Path shared = temp.resolve("shared");
        if (Files.getFileAttributeView(temp, PosixFileAttributeView.class) != null) {
            Files.createDirectory(shared);
            Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rwxr-xr-x"));
        } else {
            BroadGroup.readsWhatIsCreatedIn(shared);
        }

        assertEquals("false 0 false trusted-content", inAnotherJvm(shared, StagedCopyPermissions.class, jar.toString()));
        try (var left = Files.list(shared)) {
            assertEquals(List.of(), left.filter(file -> file.toString().endsWith(".jar")).toList());
        }
    }

    @Test
    void aTemporaryDirectoryAnotherAccountCanWriteInRefusesTheCopyByItsName() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        Path shared = Files.createDirectory(temp.resolve("writable"));
        if (Files.getFileAttributeView(temp, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rwxrwxrwx"));
        } else {
            BroadGroup.canWriteIn(shared);
        }

        assertEquals("cannot stage trusted external JAR", inAnotherJvm(shared, RefusedStagedCopy.class, jar.toString()));
    }

    @Test
    void aRefusedCopyLeavesNothingInTheTemporaryDirectory() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "substituted-content");
        Path temporaryDirectory = Files.createDirectory(temp.resolve("tmp"));

        String output = inAnotherJvm(temporaryDirectory, RefusedStagedCopy.class, jar.toString());

        assertTrue(output.startsWith("external JAR integrity mismatch for morpheus-trusted-plugin-"), output);
        try (var left = Files.list(temporaryDirectory)) {
            assertEquals(List.of(), left.filter(file -> file.toString().endsWith(".jar")).toList());
        }
    }

    /** The output goes to a file: reading the stream of a child that hangs would wait without limit. */
    private String inAnotherJvm(Path temporaryDirectory, Class<?> main, String... arguments) throws Exception {
        String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Djava.io.tmpdir=" + temporaryDirectory, "-cp", classPath, main.getName()));
        command.addAll(List.of(arguments));
        Path written = temp.resolve("child-output.txt");
        Process child = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(written.toFile())
                .start();
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS), "the child JVM must exit");
        } finally {
            child.destroyForcibly();
        }
        String output = Files.readString(written, StandardCharsets.UTF_8).trim();
        assertEquals(0, child.exitValue(), output);
        return output;
    }

    /**
     * The explicit deletion by the caller stays the normal path. A JVM that exits before it runs -- normal exit
     * included -- must still not leave the verified copy behind; only a crash or a kill can.
     */
    @Test
    void aStagedCopyLeftOpenIsRemovedWhenItsJvmExits() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        String trusted = ExternalJarIntegrity.sha256(jar);

        String output = inAnotherJvm(
                Path.of(System.getProperty("java.io.tmpdir")), StagedCopyLeftOpen.class, jar.toString(), trusted);

        Path staged = Path.of(output.lines().reduce((first, last) -> last).orElseThrow());
        assertTrue(staged.getFileName().toString().startsWith("morpheus-trusted-plugin-"), output);
        assertFalse(Files.exists(staged), "the staged copy must be deleted when its JVM exits: " + staged);
    }

    @Test
    void rejectsMalformedPin() {
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> ExternalJarIntegrity.normalizeSha256("abc"));
        assertEquals("expected SHA-256 must contain exactly 64 hexadecimal characters", failure.getMessage());
    }

    @Test
    void rejectsMissingAndSymbolicFilesBeforeHashing() throws Exception {
        Path missing = temp.resolve("missing.jar");
        IllegalArgumentException missingFailure = assertThrows(
                IllegalArgumentException.class, () -> ExternalJarIntegrity.verifySha256(missing, "0".repeat(64)));
        assertEquals("trusted external JAR must be a regular non-symbolic file", missingFailure.getMessage());

        Path target = temp.resolve("target.jar");
        Files.writeString(target, "trusted-content");
        Path link = temp.resolve("linked.jar");
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | java.io.IOException failure) {
            abort("symbolic links cannot be created in this environment");
        }
        IllegalArgumentException linkFailure = assertThrows(
                IllegalArgumentException.class,
                () -> ExternalJarIntegrity.verifySha256(link, ExternalJarIntegrity.sha256(target)));
        assertEquals("trusted external JAR must be a regular non-symbolic file", linkFailure.getMessage());
    }
}
