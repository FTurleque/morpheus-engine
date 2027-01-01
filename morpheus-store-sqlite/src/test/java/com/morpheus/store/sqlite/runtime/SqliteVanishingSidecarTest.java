package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.application.files.LocalWritePermissionHardener.LocalWritePermissionException;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A file SQLite keeps beside a database can be removed by another connection while this one looks at it. */
class SqliteVanishingSidecarTest {
    @TempDir
    Path temp;

    @Test
    void aSidecarRemovedWhileItIsCheckedIsNotRefused() throws IOException {
        Path journal = VanishingFiles.seenOnce(Files.createFile(temp.resolve("morpheus.db-journal")));

        assertDoesNotThrow(() -> SqliteDatabaseSecurity.rejectUnsafeSidecarEntry(journal));
    }

    @Test
    void anEntryThatIsNotARegularFileIsStillRefused() throws IOException {
        Path journal = Files.createDirectory(temp.resolve("morpheus.db-journal"));

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> SqliteDatabaseSecurity.rejectUnsafeSidecarEntry(journal));
        assertEquals("SQLite sidecar path must be a regular non-symbolic file", refused.getMessage());
    }

    /** The removal happens between the creation of the journal and its restriction, where a second process can. */
    @Test
    void aJournalRemovedBeforeItIsRestrictedIsCreatedPrivateAgain() {
        Path journal = temp.resolve("morpheus.db-journal");
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        AtomicInteger restrictions = new AtomicInteger();

        SqliteDatabaseSecurity.keepPrivateJournal(journal, hardener, found -> {
            if (restrictions.incrementAndGet() == 1) {
                delete(found);
            }
            hardener.hardenFile(found);
        });

        assertEquals(2, restrictions.get());
        assertTrue(Files.isRegularFile(journal, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    void aRefusalThatLastsIsGivenAfterABoundedNumberOfAttempts() {
        LocalWritePermissionException refusal = new LocalWritePermissionException("stays open to other accounts");
        AtomicInteger restrictions = new AtomicInteger();

        LocalWritePermissionException given = assertThrows(LocalWritePermissionException.class,
                () -> SqliteDatabaseSecurity.keepPrivateJournal(
                        temp.resolve("morpheus.db-journal"), new LocalWritePermissionHardener(), found -> {
                            restrictions.incrementAndGet();
                            throw refusal;
                        }));

        assertSame(refusal, given);
        assertEquals(8, restrictions.get());
    }

    @Test
    void aJournalThatIsNotARegularFileIsRefusedWithoutBeingRestricted() throws IOException {
        Path journal = Files.createDirectory(temp.resolve("morpheus.db-journal"));
        AtomicInteger restrictions = new AtomicInteger();

        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Consumer<Path> restriction = found -> restrictions.incrementAndGet();
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> SqliteDatabaseSecurity.keepPrivateJournal(journal, hardener, restriction));

        assertEquals("SQLite sidecar path must be a regular non-symbolic file", refused.getMessage());
        assertEquals(0, restrictions.get());
    }

    private static void delete(Path file) {
        try {
            Files.delete(file);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
