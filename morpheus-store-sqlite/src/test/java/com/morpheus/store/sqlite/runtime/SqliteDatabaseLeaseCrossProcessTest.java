package com.morpheus.store.sqlite.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The lease is an operating-system lock, so it holds across processes, not only across threads of one JVM: another
 * MORPHEUS process sharing the database does not stop this one from reading it, and keeps offline maintenance out
 * (STO-AUD-5).
 */
class SqliteDatabaseLeaseCrossProcessTest {
    @TempDir
    Path temp;

    @Test
    void aDatabaseSharedByAnotherProcessCanBeSharedButNotTakenExclusively() throws Exception {
        Path database = temp.resolve("shared.db").toAbsolutePath().normalize();
        try (var created = SqliteDatabaseSecurity.open(database)) {
            assertFalse(created.isClosed());
        }

        Process holder = startHolder("shared", database);
        try {
            try (var reader = SqliteDatabaseSecurity.open(database)) {
                assertFalse(reader.isClosed());
            }
            IllegalStateException refused = assertThrows(IllegalStateException.class,
                    () -> SqliteDatabaseLease.acquireExclusive(database));
            assertEquals("SQLite database is still open in another MORPHEUS process", refused.getMessage());
        } finally {
            release(holder);
        }

        try (SqliteDatabaseLease.Lease exclusive = SqliteDatabaseLease.acquireExclusive(database)) {
            assertNotNull(exclusive);
        }
    }

    @Test
    void aDatabaseReservedByAnotherProcessCannotBeOpened() throws Exception {
        Path database = temp.resolve("reserved.db").toAbsolutePath().normalize();
        try (var created = SqliteDatabaseSecurity.open(database)) {
            assertFalse(created.isClosed());
        }

        Process holder = startHolder("exclusive", database);
        try {
            IllegalStateException refused = assertThrows(IllegalStateException.class,
                    () -> SqliteDatabaseSecurity.open(database));
            assertEquals("SQLite database is reserved for exclusive maintenance", refused.getMessage());
        } finally {
            release(holder);
        }

        try (var reopened = SqliteDatabaseSecurity.open(database)) {
            assertFalse(reopened.isClosed());
        }
    }

    /** The journal is not observed between its creation and its restriction: the state left by the race is. */
    @Test
    void processesThatOpenANewDatabaseTogetherAllSucceedAndLeaveItPrivate() throws Exception {
        for (int round = 0; round < 3; round++) {
            Path directory = OtherAccounts.canReadWhatIsCreatedIn(temp.resolve("round-" + round));
            Path database = directory.resolve("new.db").toAbsolutePath().normalize();
            List<Process> openers = new ArrayList<>();
            try {
                for (int opener = 0; opener < 4; opener++) {
                    openers.add(new ProcessBuilder(List.of(java(), "-cp", classpath(),
                            FixtureOpenConnectionProcess.class.getName(), database.toString()))
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .redirectError(ProcessBuilder.Redirect.INHERIT)
                            .start());
                }
                for (Process opener : openers) {
                    assertTrue(opener.waitFor(60, TimeUnit.SECONDS), "a process did not finish opening the database");
                    assertEquals(0, opener.exitValue());
                }
            } finally {
                openers.forEach(Process::destroyForcibly);
            }

            assertFalse(OtherAccounts.canOpen(database));
            assertFalse(OtherAccounts.canOpen(Path.of(database + "-journal")));
            try (var connection = SqliteDatabaseSecurity.open(database);
                 var statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT COUNT(*) FROM openers")) {
                assertTrue(rows.next());
                assertEquals(4, rows.getInt(1));
            }
        }
    }

    private static String java() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java").toString();
    }

    private static String classpath() {
        return System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
    }

    private static Process startHolder(String mode, Path database) throws Exception {
        Process process = new ProcessBuilder(List.of(java(), "-cp", classpath(),
                SqliteLeaseHoldingProcess.class.getName(), mode, database.toString()))
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        String line = output.readLine();
        if (!"HELD".equals(line)) {
            process.destroyForcibly();
            throw new AssertionError("the second process did not take the lease: " + line);
        }
        return process;
    }

    private static void release(Process holder) throws Exception {
        holder.getOutputStream().close();
        if (!holder.waitFor(30, TimeUnit.SECONDS)) {
            holder.destroyForcibly();
            throw new AssertionError("the second process did not release the lease");
        }
        assertEquals(0, holder.exitValue());
    }
}
