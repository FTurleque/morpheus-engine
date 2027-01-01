package com.morpheus.api.remote;

import com.morpheus.application.operability.OperationalMetrics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The access journal on its own: what it records, its bound, and what a record that cannot be written costs. */
class RemoteAccessJournalTest {
    @TempDir
    Path temp;

    private final OperationalMetrics metrics = new OperationalMetrics();

    @Test
    void aReadLeavesOneRecordAndAWriteOrAnAdministrationTwo() throws IOException {
        RemoteAccessJournal journal = RemoteAccessJournal.beside(temp.resolve("remote-auth.txt"), metrics);

        assertTrue(journal.accepted(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ)));
        journal.completed(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ), 200);
        assertTrue(journal.accepted(request("admin", MorpheusRemoteRole.ADMIN, MorpheusRemoteRole.WRITE)));
        journal.completed(request("admin", MorpheusRemoteRole.ADMIN, MorpheusRemoteRole.WRITE), 201);
        assertTrue(journal.accepted(request("admin", MorpheusRemoteRole.ADMIN, MorpheusRemoteRole.ADMIN)));
        journal.completed(request("admin", MorpheusRemoteRole.ADMIN, MorpheusRemoteRole.ADMIN), -1);

        List<String> reads = Files.readAllLines(temp.resolve(RemoteAccessJournal.FILE_NAME));
        assertEquals(1, reads.size(), reads::toString);
        assertTrue(reads.get(0).contains("\"phase\":\"completed\"") && reads.get(0).contains("\"status\":\"200\""));
        List<String> writes = Files.readAllLines(temp.resolve(RemoteAccessJournal.WRITES_FILE_NAME));
        assertEquals(4, writes.size(), writes::toString);
        assertTrue(writes.get(0).contains("\"phase\":\"accepted\"") && writes.get(0).contains("\"roleHeld\":\"ADMIN\"")
                && writes.get(0).contains("\"roleRequired\":\"WRITE\"") && writes.get(0).contains("\"method\":\"POST\""));
        assertTrue(writes.get(1).contains("\"status\":\"201\""), writes.get(1));
        assertTrue(writes.get(3).contains("\"status\":\"unsent\""), writes.get(3));
        assertEquals(Map.of(), metrics.snapshot().counters());
    }

    @Test
    void aPrincipalNamedLikeASecretIsRedactedLikeAnyOtherValue() throws IOException {
        RemoteAccessJournal journal = RemoteAccessJournal.beside(temp.resolve("remote-auth.txt"), metrics);

        journal.completed(new RemoteAccessJournal.Request(
                "request-1", "token=s3cr3t-value", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ, "get",
                "health"), 200);

        String line = Files.readString(temp.resolve(RemoteAccessJournal.FILE_NAME));
        assertFalse(line.contains("s3cr3t-value"), line);
        assertTrue(line.contains("\"method\":\"GET\""), line);
    }

    @Test
    void theJournalIsRotatedAtItsBoundAndKeepsNoMoreThanItsGenerations() throws IOException {
        RemoteAccessJournal journal = smallJournal();

        for (int number = 0; number < 40; number++) {
            journal.completed(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ), 200);
        }

        assertEquals(List.of(RemoteAccessJournal.WRITES_FILE_NAME, RemoteAccessJournal.FILE_NAME,
                        RemoteAccessJournal.FILE_NAME + ".1", RemoteAccessJournal.FILE_NAME + ".2"),
                journalFiles());
        assertTrue(Files.size(temp.resolve(RemoteAccessJournal.FILE_NAME)) <= 600);
    }

    @Test
    void aFloodOfReadsDoesNotRotateAWayAWriteRecord() throws IOException {
        RemoteAccessJournal journal = smallJournal();
        MorpheusRemoteRole writer = MorpheusRemoteRole.WRITE;
        RemoteAccessJournal.Request write = request("writer", writer, writer);
        assertTrue(journal.accepted(write));
        journal.completed(write, 200);

        for (int number = 0; number < 400; number++) {
            journal.completed(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ), 200);
            journal.completed(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.WRITE), 403);
        }

        String kept = Files.readString(temp.resolve(RemoteAccessJournal.WRITES_FILE_NAME));
        assertTrue(kept.contains("\"phase\":\"accepted\"") && kept.contains("\"phase\":\"completed\""), kept);
        assertEquals(2, kept.lines().count(), "only the two records of the write are in its retention: " + kept);
        assertTrue(kept.contains("\"principal\":\"writer\""), kept);
        assertTrue(journalFiles().contains(RemoteAccessJournal.FILE_NAME + ".2"),
                "the reads did rotate, in their own retention: " + journalFiles());
        assertFalse(journalFiles().contains(RemoteAccessJournal.FILE_NAME + ".3"), journalFiles()::toString);
    }

    @Test
    void theWriteRetentionRotatesWithinItsBound() throws IOException {
        RemoteAccessJournal journal = smallJournal();

        for (int number = 0; number < 200; number++) {
            RemoteAccessJournal.Request write = request("writer", MorpheusRemoteRole.WRITE, MorpheusRemoteRole.WRITE);
            assertTrue(journal.accepted(write));
            journal.completed(write, 200);
        }

        assertEquals(List.of(RemoteAccessJournal.WRITES_FILE_NAME, RemoteAccessJournal.WRITES_FILE_NAME + ".1",
                        RemoteAccessJournal.WRITES_FILE_NAME + ".2", RemoteAccessJournal.FILE_NAME),
                journalFiles());
        assertTrue(Files.size(temp.resolve(RemoteAccessJournal.WRITES_FILE_NAME)) <= 600);
        assertEquals(0, Files.size(temp.resolve(RemoteAccessJournal.FILE_NAME)), "a write leaves nothing among the reads");
    }

    @Test
    void aWriteFileThatCannotBeWrittenRefusesTheWriteAndLeavesTheReadsRecorded() throws IOException {
        RemoteAccessJournal journal = RemoteAccessJournal.beside(temp.resolve("remote-auth.txt"), metrics);
        Files.delete(temp.resolve(RemoteAccessJournal.WRITES_FILE_NAME));
        Files.createDirectory(temp.resolve(RemoteAccessJournal.WRITES_FILE_NAME));

        assertFalse(journal.accepted(request("writer", MorpheusRemoteRole.WRITE, MorpheusRemoteRole.WRITE)));
        RemoteAccessJournal.Request read = request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ);
        assertTrue(journal.accepted(read));
        journal.completed(read, 200);

        assertEquals(1, Files.readAllLines(temp.resolve(RemoteAccessJournal.FILE_NAME)).size());
        assertEquals(Map.of(RemoteAccessJournal.LOST, 1L), metrics.snapshot().counters());
    }

    private RemoteAccessJournal smallJournal() {
        return RemoteAccessJournal.open(temp.resolve(RemoteAccessJournal.FILE_NAME),
                temp.resolve(RemoteAccessJournal.WRITES_FILE_NAME), 600, 2, metrics);
    }

    private List<String> journalFiles() throws IOException {
        try (Stream<Path> entries = Files.list(temp)) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void aRecordThatCannotBeWrittenIsCountedRefusesAWriteAndLetsAReadThrough() throws IOException {
        RemoteAccessJournal journal = RemoteAccessJournal.beside(temp.resolve("remote-auth.txt"), metrics);
        for (String name : List.of(RemoteAccessJournal.FILE_NAME, RemoteAccessJournal.WRITES_FILE_NAME)) {
            Files.delete(temp.resolve(name));
            Files.createDirectory(temp.resolve(name));
        }

        assertFalse(journal.accepted(request("writer", MorpheusRemoteRole.WRITE, MorpheusRemoteRole.WRITE)));
        assertTrue(journal.accepted(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ)));
        assertTrue(journal.accepted(new RemoteAccessJournal.Request(
                        "request-2", "admin", MorpheusRemoteRole.ADMIN, MorpheusRemoteRole.ADMIN, "GET", "metrics")),
                "the route that serves the counter of lost records is not refused for want of the journal");
        journal.completed(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ), 200);

        assertEquals(Map.of(RemoteAccessJournal.LOST, 2L), metrics.snapshot().counters());
    }

    @Test
    void aJournalThatCannotBeOpenedIsARefusalThatNamesNoLocation() throws IOException {
        Path occupied = Files.writeString(temp.resolve("occupied"), "a file where the directory should be");

        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> RemoteAccessJournal.beside(occupied.resolve("remote-auth.txt"), metrics));

        assertTrue(refused.getMessage().startsWith(RemoteAccessJournal.REFUSAL + ": "), refused::getMessage);
        assertFalse(refused.getMessage().contains(temp.toString()), refused::getMessage);
    }

    /** The files of a journal restored from an archive: their records grant nothing, so they are restricted and kept. */
    @Test
    void theFilesOfAJournalFoundReadableByOthersAreRestrictedAtTheOpeningAndKeepTheirRecords() throws IOException {
        Path directory = ForeignWriteAccess.readableWhatIsCreatedIn(temp.resolve("readable"));
        List<Path> found = List.of(directory.resolve(RemoteAccessJournal.FILE_NAME),
                directory.resolve(RemoteAccessJournal.FILE_NAME + ".1"),
                directory.resolve(RemoteAccessJournal.WRITES_FILE_NAME),
                directory.resolve(RemoteAccessJournal.WRITES_FILE_NAME + ".1"));
        for (Path file : found) {
            Files.writeString(file, "records of " + file.getFileName() + "\n");
            assertTrue(ForeignWriteAccess.isOpen(file), file::toString);
        }
        String before = ForeignWriteAccess.describe(directory);

        RemoteAccessJournal.beside(directory.resolve("remote-auth.txt"), metrics);

        for (Path file : found) {
            assertFalse(ForeignWriteAccess.isOpen(file), file::toString);
            assertEquals("records of " + file.getFileName() + "\n", Files.readString(file));
        }
        assertEquals(before, ForeignWriteAccess.describe(directory));
    }

    @Test
    void aRotationInADirectoryOthersCanTraverseLeavesOnlyPrivateFiles() throws IOException {
        Path directory = ForeignWriteAccess.readableWhatIsCreatedIn(temp.resolve("readable"));
        RemoteAccessJournal journal = RemoteAccessJournal.open(directory.resolve(RemoteAccessJournal.FILE_NAME),
                directory.resolve(RemoteAccessJournal.WRITES_FILE_NAME), 600, 2, metrics);

        for (int number = 0; number < 40; number++) {
            journal.completed(request("reader", MorpheusRemoteRole.READ, MorpheusRemoteRole.READ), 200);
        }

        try (Stream<Path> entries = Files.list(directory)) {
            List<Path> files = entries.sorted().toList();
            assertEquals(4, files.size(), files::toString);
            for (Path file : files) {
                assertFalse(ForeignWriteAccess.isOpen(file), file::toString);
            }
        }
    }

    @Test
    void aDirectoryOrALinkAtTheNameOfAJournalFileRefusesTheOpeningWithoutALocation() throws IOException {
        for (String name : List.of(RemoteAccessJournal.FILE_NAME, RemoteAccessJournal.WRITES_FILE_NAME)) {
            Path directory = Files.createDirectory(temp.resolve("directory-at-" + name));
            Files.createDirectory(directory.resolve(name));
            assertRefusedWithoutALocation(directory);
        }
        Path target = Files.writeString(temp.resolve("target"), "another file");
        Path directory = Files.createDirectory(temp.resolve("link"));
        try {
            Files.createSymbolicLink(directory.resolve(RemoteAccessJournal.FILE_NAME), target);
        } catch (IOException | UnsupportedOperationException unavailable) {
            assumeTrue(false, "symbolic links cannot be created in this environment");
        }
        assertRefusedWithoutALocation(directory);
        assertEquals("another file", Files.readString(target));
    }

    private void assertRefusedWithoutALocation(Path directory) {
        Path identities = directory.resolve("remote-auth.txt");
        IllegalStateException refused = assertThrows(IllegalStateException.class,
                () -> RemoteAccessJournal.beside(identities, metrics));

        assertTrue(refused.getMessage().startsWith(RemoteAccessJournal.REFUSAL + ": "), refused::getMessage);
        assertFalse(refused.getMessage().contains(temp.getFileName().toString()), refused::getMessage);
    }

    private static RemoteAccessJournal.Request request(
            String principal, MorpheusRemoteRole held, MorpheusRemoteRole required) {
        return new RemoteAccessJournal.Request("request-1", principal, held, required, "POST", "projects");
    }
}
