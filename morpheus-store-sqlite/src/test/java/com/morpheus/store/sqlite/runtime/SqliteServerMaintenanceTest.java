package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteServerMaintenanceTest {
    @TempDir
    Path temp;

    @Test
    void backupIsIntegrityCheckedVersionedAndRestorableOffline() throws Exception {
        Path database = temp.resolve("morpheus.db");
        try (SqliteSpecificationKnowledgeStore ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Opening the store creates and validates the current schema.
        }

        SqliteServerMaintenance maintenance = new SqliteServerMaintenance();
        SqliteServerMaintenance.BackupVerification backup =
                maintenance.createBackup(database, temp.resolve("backups"));

        assertTrue(Files.isRegularFile(backup.path()));
        assertTrue(backup.integrityOk());
        assertEquals(SqliteServerMaintenance.SUPPORTED_SCHEMA_VERSION, backup.schemaVersion());
        assertEquals(backup.sha256(), maintenance.verify(backup.path()).sha256());

        Path restored = temp.resolve("restored.db");
        SqliteServerMaintenance.BackupVerification restoredView =
                maintenance.restoreOffline(backup.path(), restored, true);
        assertTrue(restoredView.integrityOk());
        assertEquals(backup.schemaVersion(), restoredView.schemaVersion());
        assertEquals(backup.sha256(), restoredView.sha256());
    }

    /**
     * The backup target reaches SQLite as a bound value, never as SQL text: a quote in an operator-chosen
     * directory is a filename character, not a string delimiter.
     */
    @Test
    void aBackupDirectoryContainingAQuoteIsAFilenameNotSql() throws Exception {
        Path database = temp.resolve("morpheus.db");
        try (SqliteSpecificationKnowledgeStore ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Opening the store creates and validates the current schema.
        }
        Path directory = temp.resolve("o'brien backups'); DROP TABLE schema_migrations; --");

        SqliteServerMaintenance.BackupVerification backup =
                new SqliteServerMaintenance().createBackup(database, directory);

        assertEquals(directory.toAbsolutePath().normalize(), backup.path().getParent());
        assertTrue(backup.integrityOk());
        assertEquals(SqliteServerMaintenance.SUPPORTED_SCHEMA_VERSION, backup.schemaVersion());
    }

    @Test
    void restoreRequiresConfirmationAndFailsWhileAnyMorpheusLeaseIsHeld() throws Exception {
        Path database = temp.resolve("morpheus.db");
        try (SqliteSpecificationKnowledgeStore ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // initialize
        }
        SqliteServerMaintenance maintenance = new SqliteServerMaintenance();
        SqliteServerMaintenance.BackupVerification backup =
                maintenance.createBackup(database, temp.resolve("backups"));

        IllegalArgumentException unconfirmedFailure = assertThrows(IllegalArgumentException.class,
                () -> maintenance.restoreOffline(backup.path(), database, false));
        assertEquals("offline restore requires explicit confirmation", unconfirmedFailure.getMessage());
        try (SqliteServerMaintenance.ServerLease ignored = maintenance.acquireServerLease(database)) {
            IllegalStateException leaseHeldFailure = assertThrows(IllegalStateException.class,
                    () -> maintenance.restoreOffline(backup.path(), database, true));
            assertEquals("MORPHEUS server lease is already held for this database", leaseHeldFailure.getMessage());
        }
        try (var activeLocalConnection = SqliteDatabaseSecurity.open(database)) {
            IllegalStateException failure = assertThrows(IllegalStateException.class,
                    () -> maintenance.restoreOffline(backup.path(), database, true));
            assertTrue(failure.getMessage().contains("still open"));
        }
    }

    @Test
    void futureSchemaBackupIsRejectedInsteadOfBeingDowngraded() throws Exception {
        Path database = temp.resolve("morpheus.db");
        try (SqliteSpecificationKnowledgeStore ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // initialize
        }
        SqliteServerMaintenance maintenance = new SqliteServerMaintenance();
        Path future = temp.resolve("future.db");
        Files.copy(maintenance.createBackup(database, temp.resolve("backups")).path(), future,
                StandardCopyOption.REPLACE_EXISTING);

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + future);
             var statement = connection.prepareStatement(
                     "INSERT INTO schema_migrations(version, name, checksum, applied_at) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, SqliteServerMaintenance.SUPPORTED_SCHEMA_VERSION + 1);
            statement.setString(2, "future-test");
            statement.setString(3, "future-checksum");
            statement.setString(4, "2026-07-29T00:00:00Z");
            statement.executeUpdate();
        }

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class, () -> maintenance.verify(future));
        assertTrue(failure.getMessage().contains("newer than supported"));
    }

    @Test
    void theBackupIsPrivateBeforeSqliteWritesIntoItAndStaysSo() throws Exception {
        Path database = migratedDatabase();
        Path directory = OtherAccounts.canReadWhatIsCreatedIn(temp.resolve("backups"));
        Path target = directory.resolve("watched.db");

        try (Connection connection = SqliteDatabaseSecurity.open(database)) {
            Connection watched = VacuumWatch.around(connection, () -> {
                assertTrue(Files.exists(target), "SQLite would create the backup with the permissions of any file");
                assertFalse(OtherAccounts.canOpen(target), "another account can open the backup before it is written");
            }, () -> assertFalse(OtherAccounts.canOpen(target), "writing the backup opened it to another account"));

            assertTrue(new SqliteServerMaintenance().writeBackup(watched, target).integrityOk());
        }
        assertFalse(OtherAccounts.canOpen(target));

        String directoryBefore = OtherAccounts.permissions(directory);
        Path created = new SqliteServerMaintenance().createBackup(database, directory).path();
        assertFalse(OtherAccounts.canOpen(created));
        assertEquals(directoryBefore, OtherAccounts.permissions(directory));
    }

    @Test
    void aBackupWhoseWritingFailsIsRefusedAndLeavesNoFile() throws Exception {
        Path target = temp.resolve("partial.db");
        try (Connection connection = SqliteDatabaseSecurity.open(migratedDatabase())) {
            Connection failing = VacuumWatch.around(connection, () -> {
                Files.writeString(target, "the first pages");
                throw new SQLException("disk full");
            }, () -> { });

            SQLException failure = assertThrows(SQLException.class,
                    () -> new SqliteServerMaintenance().writeBackup(failing, target));

            assertEquals("disk full", failure.getMessage());
        }
        assertFalse(Files.exists(target), "an incomplete backup must not stay under the name of a backup");
    }

    @Test
    void aBackupNeverReplacesAFileAndDoesNotRemoveIt() throws Exception {
        Path occupied = Files.writeString(temp.resolve("occupied.db"), "not ours");
        try (Connection connection = SqliteDatabaseSecurity.open(migratedDatabase())) {
            KnowledgeStoreException refused = assertThrows(KnowledgeStoreException.class,
                    () -> new SqliteServerMaintenance().writeBackup(connection, occupied));

            assertEquals("Cannot create SQLite server backup: " + PrivateFileRefusal.NAME_TAKEN.words(), refused.getMessage());
        }
        assertEquals("not ours", Files.readString(occupied));
    }

    /** The replacement is injected to read the permissions of the staging copy at the moment it takes its final name. */
    @Test
    void restoringABackupOthersCanReadDoesNotLetThemReadTheDatabase() throws Exception {
        Path backup = new SqliteServerMaintenance()
                .createBackup(migratedDatabase(), temp.resolve("backups")).path();
        OtherAccounts.letRead(backup);
        assertTrue(OtherAccounts.canOpen(backup));
        Path restored = OtherAccounts.canReadWhatIsCreatedIn(temp.resolve("restored")).resolve("morpheus.db");
        AtomicInteger observed = new AtomicInteger();

        new SqliteServerMaintenance().restoreOffline(backup, restored, true, (from, to, options) -> {
            assertFalse(OtherAccounts.canOpen(from), "another account can open the staging copy of the restore");
            observed.incrementAndGet();
            Files.move(from, to, options);
            assertFalse(OtherAccounts.canOpen(to), "another account can open the restored database");
            return to;
        });

        assertEquals(1, observed.get());
        assertFalse(OtherAccounts.canOpen(restored));
        assertTrue(OtherAccounts.canOpen(backup), "the backup itself is only read");
    }

    /** Another account that can write in the directory could replace the file, so its permissions guarantee nothing. */
    @Test
    void aLocationThatDoesNotKeepACopyPrivateIsRefusedWithItsReasonAndWithoutAPath() throws Exception {
        Path database = migratedDatabase();
        Path shared = Files.createDirectory(temp.resolve("shared"));
        OtherAccounts.letWriteIn(shared);

        KnowledgeStoreException backup;
        try (Connection connection = SqliteDatabaseSecurity.open(database)) {
            backup = assertThrows(KnowledgeStoreException.class,
                    () -> new SqliteServerMaintenance().writeBackup(connection, shared.resolve("backup.db")));
        }
        KnowledgeStoreException restore = assertThrows(KnowledgeStoreException.class,
                () -> SqliteServerMaintenance.createPrivateStagingFile(new LocalWritePermissionHardener(), shared));
        KnowledgeStoreException missing = assertThrows(KnowledgeStoreException.class,
                () -> SqliteServerMaintenance.createPrivateStagingFile(
                        new LocalWritePermissionHardener(), temp.resolve("missing")));

        assertEquals("Cannot create SQLite server backup: " + PrivateFileRefusal.NOT_PRIVATE.words(), backup.getMessage());
        assertEquals("Cannot restore SQLite server backup: " + PrivateFileRefusal.NOT_PRIVATE.words(), restore.getMessage());
        assertEquals("Cannot restore SQLite server backup: " + PrivateFileRefusal.NOT_CREATED.words(), missing.getMessage());
        try (var entries = Files.list(shared)) {
            assertEquals(0, entries.count());
        }
    }

    /** The staging copy is observed while it is still empty: permissions given later do not close an open descriptor. */
    @Test
    void theStagingCopyOfARestoreIsPrivateBeforeItIsFilled() throws Exception {
        Path directory = OtherAccounts.canReadWhatIsCreatedIn(temp.resolve("restored"));

        Path staging = SqliteServerMaintenance.createPrivateStagingFile(new LocalWritePermissionHardener(), directory);

        assertEquals(0, Files.size(staging));
        assertFalse(OtherAccounts.canOpen(staging));
    }

    @Test
    @EnabledOnOs(value = {OS.LINUX, OS.MAC}, disabledReason = "the JDK exposes no POSIX permission view on Windows")
    void everyMissingDirectoryIsCreatedPrivateWhicheverOperationComesFirst() throws Exception {
        OtherAccounts.canReadWhatIsCreatedIn(temp.resolve("control"));
        SqliteServerMaintenance maintenance = new SqliteServerMaintenance();
        Path served = temp.resolve("served").resolve("data");
        try (SqliteServerMaintenance.ServerLease ignored = maintenance.acquireServerLease(served.resolve("m.db"))) {
            assertPrivateDirectories(served);
        }
        Path backups = temp.resolve("kept").resolve("backups");
        Path backup = maintenance.createBackup(migratedDatabase(), backups).path();
        assertPrivateDirectories(backups);
        Path restored = temp.resolve("restored").resolve("data");
        maintenance.restoreOffline(backup, restored.resolve("m.db"), true);
        assertPrivateDirectories(restored);
        Path leased = temp.resolve("leased").resolve("data");
        try (SqliteDatabaseLease.Lease ignored = SqliteDatabaseLease.acquireExclusive(leased.resolve("m.db"))) {
            assertPrivateDirectories(leased);
        }
    }

    private static void assertPrivateDirectories(Path deepest) throws Exception {
        assertEquals("rwx------", OtherAccounts.permissions(deepest));
        assertEquals("rwx------", OtherAccounts.permissions(deepest.getParent()));
    }

    @Test
    void aBackupDirectoryAnotherAccountCanWriteInIsRefusedAndLeftAsItIs() throws Exception {
        Path database = migratedDatabase();
        Path directory = Files.createDirectory(temp.resolve("backups"));
        OtherAccounts.letWriteIn(directory);
        String before = OtherAccounts.permissions(directory);

        LocalWritePermissionHardener.LocalWritePermissionException refused = assertThrows(
                LocalWritePermissionHardener.LocalWritePermissionException.class,
                () -> new SqliteServerMaintenance().createBackup(database, directory));

        assertTrue(refused.getMessage().startsWith("Sensitive path "), refused::getMessage);
        assertEquals(before, OtherAccounts.permissions(directory));
        try (var entries = Files.list(directory)) {
            assertEquals(0, entries.count());
        }
    }

    private Path migratedDatabase() {
        Path database = temp.resolve("morpheus.db");
        try (SqliteSpecificationKnowledgeStore ignored = new SqliteSpecificationKnowledgeStore(database)) {
            return database;
        }
    }
}
