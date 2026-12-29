package com.morpheus.application.security;

import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.application.operability.LocalOperationalRuntime;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.SuppressedFailureFamily;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/** Fail-closed SHA-256 verification primitive for explicitly trusted external executable JARs. */
public final class ExternalJarIntegrity {
    public static final int SHA256_HEX_LENGTH = 64;

    private ExternalJarIntegrity() {
    }

    public static Path verifySha256(Path jar, String expectedSha256) {
        Objects.requireNonNull(jar, "jar");
        String expected = normalizeSha256(expectedSha256);
        Path candidate = requireRegularJar(jar);
        requireDigest(candidate, expected, sha256(candidate));
        return candidate;
    }

    private static void requireDigest(Path candidate, String expected, String actual) {
        if (!MessageDigest.isEqual(
                HexFormat.of().parseHex(expected),
                HexFormat.of().parseHex(actual))) {
            throw new IllegalArgumentException(
                    "external JAR integrity mismatch for " + candidate.getFileName()
                            + ": expected=" + expected + " actual=" + actual);
        }
    }

    /**
     * Copies a trusted JAR to a staging file no other account can open, then verifies that copy, the one that runs.
     * The caller must delete the returned path after its classloader has been closed.
     *
     * <p>That explicit deletion is the normal path. The copy is also marked for deletion when the JVM exits, so a
     * JVM that ends before its caller's {@code close()} runs does not leave it behind; a JVM that is killed or
     * crashes still can, which {@code SECURITY.md} states. The name carries no part of the pin: the temporary-file
     * factory already makes it unique, and a temporary file has no reason to announce what it contains.</p>
     *
     * @throws IllegalArgumentException when the JAR is not the pinned one
     * @throws StagedCopyUnavailableException when no private copy can be made, whatever the JAR is
     */
    public static Path stageVerifiedCopy(Path jar, String expectedSha256) {
        String expected = normalizeSha256(expectedSha256);
        Path candidate = requireRegularJar(jar);
        Path staged = null;
        boolean success = false;
        try {
            staged = createPrivateCopy();
            fill(candidate, staged);
            requireVerifiedCopy(staged, expected);
            success = true;
            return staged;
        } catch (IOException failure) {
            throw StagedCopyUnavailableException.notWritten(failure);
        } catch (LocalWritePermissionHardener.LocalWritePermissionException refusal) {
            throw StagedCopyUnavailableException.refused(refusal);
        } finally {
            if (!success && staged != null) {
                deleteRejectedCopy(staged, LocalOperationalRuntime.recorder());
            }
        }
    }

    /**
     * Creates the empty copy with its final permissions. The temporary-file factory only chooses the name: on Windows
     * the file it creates has the permissions of its directory, and an account that opened it would still hold it when
     * the copy is verified. A file another account puts under that name meanwhile is refused and left as it is.
     */
    static Path createPrivateCopy() throws IOException {
        Path staged = Files.createTempFile("morpheus-trusted-plugin-", ".jar");
        Files.delete(staged);
        new LocalWritePermissionHardener().createPrivateFile(staged);
        staged.toFile().deleteOnExit();
        return staged;
    }

    /** Writes into the file that exists: a copy that replaces it would create it again with ordinary permissions. */
    static void fill(Path candidate, Path staged) throws IOException {
        try (InputStream input = Files.newInputStream(candidate, LinkOption.NOFOLLOW_LINKS);
             OutputStream output = Files.newOutputStream(
                     staged, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            input.transferTo(output);
        }
    }

    /** A copy that is gone, or is no longer a file, says nothing about the JAR: only a digest that differs does. */
    static void requireVerifiedCopy(Path staged, String expected) throws IOException {
        if (!Files.isRegularFile(staged, LinkOption.NOFOLLOW_LINKS)) {
            throw new NoSuchFileException(staged.toString(), null, "the private copy is no longer a regular file");
        }
        requireDigest(staged, expected, digest(staged));
    }

    public static String sha256(Path jar) {
        Objects.requireNonNull(jar, "jar");
        try {
            return digest(jar);
        } catch (IOException failure) {
            throw new IllegalArgumentException("cannot hash external JAR", failure);
        }
    }

    private static String digest(Path jar) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(jar, LinkOption.NOFOLLOW_LINKS)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) >= 0) {
                    if (read > 0) digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 must be available", failure);
        }
    }

    /**
     * Deletes a copy that failed its integrity check. The check's failure is what the caller is told; a copy that
     * cannot be deleted stays in the temporary directory and is counted, since nothing else will say so.
     */
    static void deleteRejectedCopy(Path staged, OperationalRecorder recorder) {
        try {
            Files.deleteIfExists(staged);
        } catch (IOException residue) {
            recorder.suppressed(SuppressedFailureFamily.STAGED_ARTIFACT_CLEANUP, residue);
        }
    }

    public static String normalizeSha256(String value) {
        Objects.requireNonNull(value, "expectedSha256");
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[0-9a-f]{" + SHA256_HEX_LENGTH + "}")) {
            throw new IllegalArgumentException("expected SHA-256 must contain exactly 64 hexadecimal characters");
        }
        return normalized;
    }

    private static Path requireRegularJar(Path jar) {
        Path candidate = Objects.requireNonNull(jar, "jar").toAbsolutePath().normalize();
        if (Files.isSymbolicLink(candidate) || !Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("trusted external JAR must be a regular non-symbolic file");
        }
        return candidate;
    }
}
