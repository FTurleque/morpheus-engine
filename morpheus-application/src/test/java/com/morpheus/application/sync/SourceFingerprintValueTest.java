package com.morpheus.application.sync;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceFingerprintValueTest {
    private static final String EMPTY_SHA256 = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    private static final String ABC_SHA256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @TempDir
    Path tempDir;

    @Test
    void theFingerprintOfNoBytesIsTheKnownSha256OfTheEmptyInput() {
        assertEquals(EMPTY_SHA256, SourceFingerprint.ofBytes(new byte[0]).sha256());
    }

    @Test
    void theFingerprintOfAbcIsTheKnownSha256() {
        assertEquals(ABC_SHA256, SourceFingerprint.ofBytes("abc".getBytes(StandardCharsets.UTF_8)).sha256());
    }

    @Test
    void aFingerprintTrimsAndLowercasesItsDigest() {
        SourceFingerprint padded = new SourceFingerprint("  " + ABC_SHA256.toUpperCase() + "\n");

        assertEquals(ABC_SHA256, padded.sha256());
        assertEquals(new SourceFingerprint(ABC_SHA256), padded);
    }

    @Test
    void aDigestOfTheWrongLengthIsRefusedByName() {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> new SourceFingerprint(ABC_SHA256.substring(1)));

        assertEquals("sha256 must contain exactly 64 hexadecimal characters", refusal.getMessage());
    }

    @Test
    void aDigestWithANonHexadecimalCharacterIsRefusedByName() {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> new SourceFingerprint("g" + ABC_SHA256.substring(1)));

        assertEquals("sha256 must contain exactly 64 hexadecimal characters", refusal.getMessage());
    }

    @Test
    void aNullDigestAndNullContentAreRefusedByName() {
        assertEquals("sha256", assertThrows(NullPointerException.class, () -> new SourceFingerprint(null)).getMessage());
        assertEquals("content", assertThrows(NullPointerException.class, () -> SourceFingerprint.ofBytes(null)).getMessage());
    }

    @Test
    void fingerprintsOrderByTheirDigestAndPrintWithTheAlgorithmPrefix() {
        SourceFingerprint low = new SourceFingerprint("0".repeat(64));
        SourceFingerprint high = new SourceFingerprint("f".repeat(64));
        List<SourceFingerprint> ordered = new ArrayList<>(List.of(high, low));
        ordered.sort(null);

        assertEquals(List.of(low, high), ordered);
        assertEquals("sha256:" + "0".repeat(64), low.toString());
        assertNotEquals(low, high);
    }

    @Test
    void aFileFingerprintEqualsTheFingerprintOfItsBytes() throws IOException {
        Path source = tempDir.resolve("notes.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);

        assertEquals(ABC_SHA256, SourceFingerprint.ofFile(source).sha256());
    }

    @Test
    void anEmptyFileHasTheFingerprintOfNoBytes() throws IOException {
        Path source = tempDir.resolve("empty.md");
        Files.createFile(source);

        assertEquals(EMPTY_SHA256, SourceFingerprint.ofFile(source, 0).sha256());
    }

    @Test
    void aFileOneByteOverTheBoundIsRefusedBeforeItIsRead() throws IOException {
        Path source = tempDir.resolve("big.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);

        IOException refusal = assertThrows(IOException.class, () -> SourceFingerprint.ofFile(source, 2));

        assertEquals("source file exceeded expected size while fingerprint was being computed", refusal.getMessage());
    }

    @Test
    void aNegativeBoundIsRefusedByName() throws IOException {
        Path source = tempDir.resolve("any.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);

        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> SourceFingerprint.ofFile(source, -1));

        assertEquals("maxBytes must be non-negative", refusal.getMessage());
    }

    @Test
    void aDirectoryIsNotAFingerprintableSource() {
        IOException refusal = assertThrows(IOException.class, () -> SourceFingerprint.ofFile(tempDir));

        assertEquals("source path is not a regular non-symbolic file", refusal.getMessage());
    }

    @Test
    void aMissingFileFailsInsteadOfFingerprintingNothing() {
        Path missing = tempDir.resolve("missing.md");

        IOException failure = assertThrows(IOException.class, () -> SourceFingerprint.ofFile(missing));

        assertTrue(failure.getMessage().contains("missing.md"));
        assertFalse(Files.exists(missing));
    }

    @Test
    void theObserverSeesTheFirstReadAndTheFinalAttributeCheckOfAFileWithContent() throws IOException {
        Path source = tempDir.resolve("observed.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);
        List<SourceFingerprint.ReadCheckpoint> seen = new ArrayList<>();

        SourceFingerprint fingerprint = SourceFingerprint.ofFile(source, 16, (path, checkpoint) -> seen.add(checkpoint));

        assertEquals(ABC_SHA256, fingerprint.sha256());
        assertEquals(List.of(SourceFingerprint.ReadCheckpoint.AFTER_FIRST_READ,
                SourceFingerprint.ReadCheckpoint.BEFORE_FINAL_ATTRIBUTES), seen);
    }

    @Test
    void theObserverOfAnEmptyFileSeesOnlyTheFinalAttributeCheck() throws IOException {
        Path source = tempDir.resolve("empty-observed.md");
        Files.createFile(source);
        List<SourceFingerprint.ReadCheckpoint> seen = new ArrayList<>();

        SourceFingerprint.ofFile(source, 16, (path, checkpoint) -> seen.add(checkpoint));

        assertEquals(List.of(SourceFingerprint.ReadCheckpoint.BEFORE_FINAL_ATTRIBUTES), seen);
    }

    @Test
    void aFileIsTheSameIdentityAsItselfAndNotAsADirectory() throws IOException {
        Path source = tempDir.resolve("same.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);
        BasicFileAttributes file = SourceFingerprint.readAttributes(source);
        BasicFileAttributes directory = SourceFingerprint.readAttributes(tempDir);

        assertTrue(SourceFingerprint.sameFileIdentity(file, SourceFingerprint.readAttributes(source)));
        assertFalse(SourceFingerprint.sameFileIdentity(file, directory));
        assertFalse(SourceFingerprint.sameFileIdentity(directory, file));
    }

    @Test
    void aFileThatGrewIsNotTheSameIdentity() throws IOException {
        Path source = tempDir.resolve("grows.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);
        BasicFileAttributes before = SourceFingerprint.readAttributes(source);
        Files.writeString(source, "abcd", StandardCharsets.UTF_8);

        assertFalse(SourceFingerprint.sameFileIdentity(before, SourceFingerprint.readAttributes(source)));
    }

    @Test
    void theVerifiedFileCarriesTheFingerprintAndTheAttributesItWasVerifiedAgainst() throws IOException {
        Path source = tempDir.resolve("verified.md");
        Files.writeString(source, "abc", StandardCharsets.UTF_8);

        SourceFingerprint.VerifiedFile verified = SourceFingerprint.verifiedFile(source, 3);

        assertEquals(ABC_SHA256, verified.fingerprint().sha256());
        assertEquals(3L, verified.attributes().size());
        assertTrue(verified.attributes().isRegularFile());
    }
}
