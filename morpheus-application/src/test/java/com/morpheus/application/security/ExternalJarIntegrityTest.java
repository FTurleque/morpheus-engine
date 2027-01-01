package com.morpheus.application.security;

import com.morpheus.application.files.BroadGroup;
import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.application.files.LocalWritePermissionHardener.LocalWritePermissionException;
import com.morpheus.application.files.LocalWritePermissionHardener.UnusableAccountException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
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
import static org.junit.jupiter.api.Assumptions.assumeFalse;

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
        List<String> arguments = new ArrayList<>(List.of(jar.toString()));
        if (Files.getFileAttributeView(temp, PosixFileAttributeView.class) != null) {
            Files.createDirectory(shared);
            Files.setPosixFilePermissions(shared, PosixFilePermissions.fromString("rwxr-xr-x"));
        } else {
            arguments.add(BroadGroup.readsWhatIsCreatedIn(shared).getName());
        }

        assertEquals("false 0 false trusted-content",
                inAnotherJvm(shared, StagedCopyPermissions.class, arguments.toArray(String[]::new)));
        assertNoCopyIn(shared);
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

        String output = inAnotherJvm(shared, RefusedStagedCopy.class, jar.toString());

        List<String> refusal = output.lines().toList();
        assertEquals(2, refusal.size(), output);
        assertEquals("no private copy of the trusted external JAR could be made: the temporary directory is open to"
                + " another account or does not guarantee a private file, set java.io.tmpdir, or TMP and TEMP on"
                + " Windows, to a directory reserved for the account that runs MORPHEUS", refusal.getFirst());
        assertTrue(refusal.getLast().startsWith("cause=" + LocalWritePermissionException.class.getName() + ": "), output);
        assertTrue(refusal.getLast().contains(shared.toString()), output);
        assertNoCopyIn(shared);
    }

    @Test
    void aCopyThatCannotBeWrittenIsRefusedAsAnInputOutputFailure() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");

        String output = inAnotherJvm(temp.resolve("missing"), RefusedStagedCopy.class, jar.toString());

        assertTrue(output.contains("no private copy of the trusted external JAR could be made: the JAR cannot be read or"
                + " its copy cannot be written or read back, check the temporary directory and the free space"), output);
        assertTrue(output.contains("cause=java.nio.file.NoSuchFileException: "), output);
    }

    @Test
    void aCopyThatDisappearsOnceFilledIsUnavailableAndNotAnIntegrityFailure() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        String trusted = ExternalJarIntegrity.sha256(jar);
        Path directoryInItsPlace = Files.createDirectory(temp.resolve("replaced.jar"));

        for (Path lost : List.of(temp.resolve("gone.jar"), directoryInItsPlace)) {
            NoSuchFileException failure = assertThrows(
                    NoSuchFileException.class, () -> ExternalJarIntegrity.requireVerifiedCopy(lost, trusted));
            assertEquals(lost.toString(), failure.getFile());
        }

        Path gone = temp.resolve("gone.jar");
        IllegalArgumentException missingJar = assertThrows(IllegalArgumentException.class,
                () -> ExternalJarIntegrity.stageVerifiedCopy(gone, trusted));
        assertEquals("trusted external JAR must be a regular non-symbolic file", missingJar.getMessage());
    }

    @Test
    void aFileAnotherAccountPutsUnderTheNameOfTheCopyIsAPrivacyRefusal() throws Exception {
        Path taken = Files.writeString(temp.resolve("taken.jar"), "left as it is");
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        LocalWritePermissionException refusal = assertThrows(LocalWritePermissionException.class,
                () -> hardener.createPrivateFile(taken));

        String message = StagedCopyUnavailableException.refused(refusal).getMessage();

        assertTrue(message.startsWith("no private copy of the trusted external JAR could be made: the temporary directory"
                + " is open to another account or does not guarantee a private file"), message);
        assertEquals("left as it is", Files.readString(taken));
    }

    @Test
    void anAccountThatCannotBeResolvedIsRefusedUnderItsOwnReason() throws Exception {
        assumeFalse("root".equals(System.getProperty("user.name")), "what root owns is trusted under any account name");
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "trusted-content");
        Path temporaryDirectory = Files.createDirectory(temp.resolve("tmp"));

        String output = inAnotherJvm(List.of("-Duser.name=morpheus-no-such-account"), temporaryDirectory,
                RefusedStagedCopy.class, jar.toString());

        assertTrue(output.startsWith("no private copy of the trusted external JAR could be made: the account that runs"
                + " MORPHEUS cannot be resolved, or is not the one this process runs as, start MORPHEUS from an ordinary"
                + " session of that account"), output);
        assertTrue(output.contains("cause=" + UnusableAccountException.class.getName() + ": "), output);
        assertNoCopyIn(temporaryDirectory);
    }

    @Test
    void aRefusedCopyLeavesNothingInTheTemporaryDirectory() throws Exception {
        Path jar = temp.resolve("plugin.jar");
        Files.writeString(jar, "substituted-content");
        Path temporaryDirectory = Files.createDirectory(temp.resolve("tmp"));

        String output = inAnotherJvm(temporaryDirectory, RefusedStagedCopy.class, jar.toString());

        assertTrue(output.startsWith("external JAR integrity mismatch for morpheus-trusted-plugin-"), output);
        assertNoCopyIn(temporaryDirectory);
    }

    private static void assertNoCopyIn(Path directory) throws IOException {
        try (var left = Files.list(directory)) {
            assertEquals(List.of(), left.filter(file -> file.toString().endsWith(".jar")).toList());
        }
    }

    private String inAnotherJvm(Path temporaryDirectory, Class<?> main, String... arguments) throws Exception {
        return inAnotherJvm(List.of(), temporaryDirectory, main, arguments);
    }

    /** The output goes to a file: reading the stream of a child that hangs would wait without limit. */
    private String inAnotherJvm(
            List<String> options, Path temporaryDirectory, Class<?> main, String... arguments) throws Exception {
        String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.addAll(options);
        command.addAll(List.of(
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
            child.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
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
