package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.files.LocalWritePermissionHardener;
import com.morpheus.store.sqlite.adapter.SqliteChangeLifecycleMutationStore;
import com.morpheus.store.sqlite.adapter.SqliteCompositionStateStore;
import com.morpheus.store.sqlite.adapter.SqliteEntityIdentityStore;
import com.morpheus.store.sqlite.adapter.SqliteExternalReferenceStore;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSyncStateStore;
import com.morpheus.store.sqlite.adapter.SqliteTraceabilityStore;
import com.morpheus.store.sqlite.adapter.SqliteVersionedRequirementStore;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sixteen openers meet an empty database at once, twenty-five times over, each with the five-second busy timeout of the
 * product. The test saturates SQLite on purpose, so it is {@code @Isolated}: run beside the other tests of the module on
 * a slow disk, the contention is theirs as much as its own and the timeout is met for a reason that is not the one under
 * test (ADR-0115).
 */
@Isolated
class SqliteLocalSecurityContractTest {

    @TempDir
    Path tempDir;

    @Test
    void everyPublicSqliteAdapterUsesTheSecureDatabaseEntryPoint() throws Exception {
        List<Function<Path, AutoCloseable>> entryPoints = List.of(
                SqliteSpecificationKnowledgeStore::new,
                SqliteVersionedRequirementStore::new,
                SqliteSnapshotBusinessContentStore::new,
                SqliteTraceabilityStore::new,
                SqliteExternalReferenceStore::new,
                SqliteEntityIdentityStore::new,
                SqliteSyncStateStore::new,
                SqliteChangeLifecycleMutationStore::new,
                SqliteCompositionStateStore::new);

        for (int index = 0; index < entryPoints.size(); index++) {
            Path database = tempDir.resolve("entry-" + index).resolve("morpheus.db");
            try (AutoCloseable ignored = entryPoints.get(index).apply(database)) {
                assertTrue(Files.isRegularFile(database, LinkOption.NOFOLLOW_LINKS));
                assertFalse(Files.isSymbolicLink(database));
                assertOwnerOnlyWhenSupported(database);
            }
            assertSecurePersistentSidecars(database);
        }
    }

    @Test
    void sqliteSecureDefaultsUseOneOwnerOnlyPersistentJournalWithoutWalShm() throws Exception {
        Path database = tempDir.resolve("profile").resolve("morpheus.db");
        try (Connection connection = SqliteDatabaseSecurity.open(database);
             Statement statement = connection.createStatement()) {
            assertEquals("persist", pragmaText(statement, "journal_mode"));
            assertEquals("normal", pragmaText(statement, "locking_mode"));
            assertEquals(2, pragmaInt(statement, "temp_store"));
            assertEquals(1, pragmaInt(statement, "foreign_keys"));
            assertEquals(SqliteDatabaseSecurity.DEFAULT_BUSY_TIMEOUT_MILLIS,
                    pragmaInt(statement, "busy_timeout"));

            statement.execute("CREATE TABLE sidecar_probe(id INTEGER PRIMARY KEY, value TEXT NOT NULL)");
            connection.setAutoCommit(false);
            statement.executeUpdate("INSERT INTO sidecar_probe(value) VALUES ('local')");
            connection.commit();
        }

        assertOwnerOnlyWhenSupported(database);
        assertSecurePersistentSidecars(database);
    }

    @Test
    void activePersistentJournalRemainsOwnerOnlyInsideAPreexistingParent() throws Exception {
        Path parent = Files.createDirectories(tempDir.resolve("preexisting-parent"));
        Path database = parent.resolve("morpheus.db");
        Path journal = Path.of(database + "-journal");

        try (Connection connection = SqliteDatabaseSecurity.open(database);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE journal_probe(id INTEGER PRIMARY KEY, value TEXT NOT NULL)");
            connection.setAutoCommit(false);
            statement.executeUpdate("INSERT INTO journal_probe(value) VALUES ('protected')");

            assertTrue(Files.isRegularFile(journal, LinkOption.NOFOLLOW_LINKS));
            assertFalse(Files.exists(Path.of(database + "-wal"), LinkOption.NOFOLLOW_LINKS));
            assertFalse(Files.exists(Path.of(database + "-shm"), LinkOption.NOFOLLOW_LINKS));
            assertOwnerOnlyWhenSupported(journal);
            connection.rollback();
        }

        assertSecurePersistentSidecars(database);
    }

    @Test
    void concurrentFirstOpensMaterializeTheJournalWithoutRacingOnTheProbeTable() throws Exception {
        int rounds = 25;
        int openers = 16;

        try (var executor = Executors.newFixedThreadPool(openers)) {
            for (int round = 0; round < rounds; round++) {
                Path database = tempDir.resolve("concurrent-open-" + round).resolve("morpheus.db");
                CountDownLatch start = new CountDownLatch(1);
                List<Connection> opened = Collections.synchronizedList(new ArrayList<>());
                List<Future<Void>> futures = new ArrayList<>();

                for (int index = 0; index < openers; index++) {
                    Callable<Void> opener = () -> {
                        start.await();
                        opened.add(SqliteDatabaseSecurity.openPhysical(
                                database, SqliteDatabaseSecurity.DEFAULT_BUSY_TIMEOUT_MILLIS));
                        return null;
                    };
                    futures.add(executor.submit(opener));
                }
                start.countDown();
                try {
                    for (Future<Void> future : futures) {
                        future.get();
                    }
                } finally {
                    for (Connection connection : opened) {
                        connection.close();
                    }
                }

                assertEquals(openers, opened.size());
                assertSecurePersistentSidecars(database);
            }
        }
    }

    /** SQLite would create the missing file with the permissions of any file, and read them again only when it opens it. */
    @Test
    void aNewDatabaseIsPrivateBeforeTheFirstConnection() throws Exception {
        Path database = OtherAccounts.canReadWhatIsCreatedIn(tempDir.resolve("readable")).resolve("morpheus.db");

        try (Connection connection = SqliteDatabaseSecurity.connectToPrivateFile(
                database, new LocalWritePermissionHardener(), () -> {
                    assertTrue(Files.exists(database), "SQLite would create the database itself");
                    try {
                        assertFalse(OtherAccounts.canOpen(database), "another account can open the database");
                    } catch (IOException unreadable) {
                        throw new SQLException(unreadable);
                    }
                    return DriverManager.getConnection("jdbc:sqlite:" + database);
                });
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE created_in_the_empty_file(id INTEGER)");
        }
        try (Connection reopened = SqliteDatabaseSecurity.open(database)) {
            assertFalse(reopened.isClosed());
        }
        assertFalse(OtherAccounts.canOpen(database));
        assertFalse(OtherAccounts.canOpen(Path.of(database + "-journal")));
    }

    /** The file is the one of its creation, still empty: nothing was written while other accounts could open it. */
    @Test
    void theJournalIsPrivateBeforeSqliteWritesIntoItAndSqliteKeepsIt() throws Exception {
        for (String leftover : List.of("none", "journal of a removed database")) {
            Path directory = OtherAccounts.canReadWhatIsCreatedIn(tempDir.resolve("readable-" + leftover.length()));
            Path database = directory.resolve("morpheus.db");
            Path journal = Path.of(database + "-journal");
            if (!leftover.equals("none")) {
                Files.writeString(journal, leftover);
                OtherAccounts.letRead(journal);
            }
            LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
            hardener.createPrivateFile(database);

            try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
                 Statement statement = connection.createStatement()) {
                SqliteDatabaseSecurity.preparePrivateJournal(
                        connection, database, hardener, new SqliteInitializationGate());
                assertEquals(0, Files.size(journal));
                assertFalse(OtherAccounts.canOpen(journal), "another account can open the journal before it is written");

                statement.execute("CREATE TABLE journalled(id INTEGER)");
                connection.setAutoCommit(false);
                statement.execute("INSERT INTO journalled VALUES (1)");
                connection.commit();
            }
            assertTrue(Files.size(journal) > 0, "SQLite writes its transactions into the prepared file");
            assertFalse(OtherAccounts.canOpen(journal), "SQLite replaced the private journal");
        }
    }

    private String pragmaText(Statement statement, String name) throws Exception {
        try (ResultSet result = statement.executeQuery("PRAGMA " + name)) {
            assertTrue(result.next());
            return result.getString(1).toLowerCase(java.util.Locale.ROOT);
        }
    }

    private int pragmaInt(Statement statement, String name) throws Exception {
        try (ResultSet result = statement.executeQuery("PRAGMA " + name)) {
            assertTrue(result.next());
            return result.getInt(1);
        }
    }

    private void assertSecurePersistentSidecars(Path database) throws Exception {
        assertFalse(Files.exists(Path.of(database + "-wal"), LinkOption.NOFOLLOW_LINKS));
        assertFalse(Files.exists(Path.of(database + "-shm"), LinkOption.NOFOLLOW_LINKS));
        Path journal = Path.of(database + "-journal");
        assertTrue(Files.isRegularFile(journal, LinkOption.NOFOLLOW_LINKS));
        assertOwnerOnlyWhenSupported(journal);
    }

    private void assertOwnerOnlyWhenSupported(Path file) throws Exception {
        PosixFileAttributeView posix = Files.getFileAttributeView(
                file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posix != null) {
            assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS));
            return;
        }
        AclFileAttributeView acl = Files.getFileAttributeView(
                file, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (acl != null) {
            var account = FileSystems.getDefault().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            assertFalse(acl.getAcl().isEmpty());
            assertTrue(acl.getAcl().stream().allMatch(entry -> entry.principal().equals(account)));
        }
    }
}
