package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.files.LocalWritePermissionHardener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/** Shared secure local SQLite entry point used by every persistent adapter. */
final class SqliteDatabaseSecurity {
    static final int DEFAULT_BUSY_TIMEOUT_MILLIS = 5_000;
    private static final int JOURNAL_ATTEMPTS = 8;

    private SqliteDatabaseSecurity() {
    }

    static Connection open(Path databasePath) throws SQLException {
        return open(databasePath, DEFAULT_BUSY_TIMEOUT_MILLIS);
    }

    static Connection open(Path databasePath, int busyTimeoutMillis) throws SQLException {
        Objects.requireNonNull(databasePath, "databasePath");
        Connection scoped = SqliteConnectionScope.borrowIfActive(databasePath, busyTimeoutMillis);
        return scoped != null ? scoped : openPhysical(databasePath, busyTimeoutMillis);
    }

    static Connection openPhysical(Path databasePath, int busyTimeoutMillis) throws SQLException {
        return openPhysical(databasePath, busyTimeoutMillis, SqliteContentionMetrics.processDefault());
    }

    /** Opens a connection whose transactions and whose failure to open are counted on {@code contention}. */
    static Connection openPhysical(Path databasePath, int busyTimeoutMillis, SqliteContentionMetrics contention)
            throws SQLException {
        Objects.requireNonNull(databasePath, "databasePath");
        Objects.requireNonNull(contention, "contention");
        if (busyTimeoutMillis <= 0 || busyTimeoutMillis > 60_000) {
            throw new IllegalArgumentException("busyTimeoutMillis must be between 1 and 60000");
        }

        Path absolutePath = databasePath.toAbsolutePath().normalize();
        rejectUnsafeDatabaseEntry(absolutePath);
        rejectUnsafeSidecarEntry(sidecar(absolutePath, "-wal"));
        rejectUnsafeSidecarEntry(sidecar(absolutePath, "-shm"));
        rejectUnsafeSidecarEntry(sidecar(absolutePath, "-journal"));
        LocalWritePermissionHardener hardener = new LocalWritePermissionHardener();
        Path parent = absolutePath.getParent();
        if (parent != null) {
            hardener.hardenDirectory(parent);
        }

        SqliteDatabaseLease.Lease lease = SqliteDatabaseLease.acquireShared(absolutePath);
        Connection connection = null;
        try {
            connection = connectToPrivateFile(absolutePath, hardener,
                    () -> DriverManager.getConnection("jdbc:sqlite:" + absolutePath));
            hardener.hardenFile(absolutePath);
            SqliteInitializationGate gate = SqliteDatabaseLease.initializationGate(absolutePath);
            configureSecureDefaults(connection, busyTimeoutMillis, gate);
            preparePrivateJournal(connection, absolutePath, hardener, gate);
            rejectWalAndShm(absolutePath);
            return SqliteDatabaseLease.guard(connection, lease, contention);
        } catch (SQLException | RuntimeException | Error failure) {
            contention.connectionOpenFailed(failure);
            unwind(absolutePath, connection, lease, failure);
            throw failure;
        }
    }

    /**
     * Connects to the database once its file exists. SQLite creates a missing file with the permissions the process
     * gives any file, and takes an empty one for a new database: the file is created private before the connection.
     */
    static Connection connectToPrivateFile(
            Path databasePath, LocalWritePermissionHardener hardener, ConnectionOpening opening) throws SQLException {
        hardener.createPrivateFileIfAbsent(databasePath);
        return opening.connect();
    }

    @FunctionalInterface
    interface ConnectionOpening {
        Connection connect() throws SQLException;
    }

    /**
     * Gives back what a failed open acquired, without ever claiming more than it can prove.
     *
     * <p>The lease is what keeps offline maintenance out while a physical handle may be held, so it goes back
     * only once a close has established the handle is gone. When that close fails the handle and its lease are
     * retained together instead: refusing to release them was already right, but leaving them unreachable meant
     * nothing could ever finish the job, and the database stayed reserved for the life of the process.</p>
     *
     * <p>The failure that brought us here stays primary. A cleanup failure is attached to it, never substituted
     * for it -- the caller needs to know why the open failed first.</p>
     */
    // java:S1181 catches Error deliberately: a driver failing on a LinkageError leaves the same unresolved
    // handle as a SQLException, and it must be retained rather than lost.
    @SuppressWarnings("java:S1181")
    private static void unwind(
            Path absolutePath, Connection connection, SqliteDatabaseLease.Lease lease, Throwable primary) {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException | RuntimeException | Error closeFailure) {
                SqliteDatabaseLease.retain(absolutePath, connection, lease, closeFailure);
                if (primary != closeFailure) {
                    primary.addSuppressed(closeFailure);
                }
                return;
            }
        }
        lease.close();
    }

    static void rejectUnsafeSidecarEntry(Path sidecar) {
        rejectUnsafeFile(sidecar, "SQLite sidecar path must be a regular non-symbolic file");
    }

    private static void rejectUnsafeDatabaseEntry(Path databasePath) {
        rejectUnsafeFile(databasePath, "SQLite database path must be a regular non-symbolic file");
    }

    private static void rejectUnsafeFile(Path file, String refusal) {
        BasicFileAttributes entry = entryAt(file);
        if (entry != null && !entry.isRegularFile()) {
            throw new IllegalArgumentException(refusal);
        }
    }

    /**
     * What the path designates, a link not followed, or {@code null} when there is nothing to inspect. Its presence and
     * its type come from one read: SQLite removes the files it keeps beside a database, and one that goes between two
     * reads is present for the first and no regular file for the second.
     */
    static BasicFileAttributes entryAt(Path path) {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException absent) {
            return null;
        }
    }

    private static void configureSecureDefaults(
            Connection connection, int busyTimeoutMillis, SqliteInitializationGate gate) throws SQLException {
        gate.verify(() -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
                statement.execute("PRAGMA busy_timeout = " + busyTimeoutMillis);
                statement.execute("PRAGMA temp_store = MEMORY");
                statement.execute("PRAGMA locking_mode = NORMAL");
            }
            return null;
        });
    }

    /**
     * PERSIST is a database-wide journal mode. Re-applying the assignment on every physical connection asks
     * SQLite for a write-level journal-mode lock even when the invariant is already satisfied. Under sustained
     * multi-writer pressure that unnecessary transition can exhaust the busy timeout on Windows. Read first and
     * only request the transition when the database is not already configured.
     */
    private static void ensurePersistentJournalMode(Statement statement) throws SQLException {
        try (ResultSet current = statement.executeQuery("PRAGMA journal_mode")) {
            if (current.next() && "persist".equals(current.getString(1).toLowerCase(Locale.ROOT))) {
                return;
            }
        }
        try (ResultSet changed = statement.executeQuery("PRAGMA journal_mode = PERSIST")) {
            if (!changed.next() || !"persist".equals(changed.getString(1).toLowerCase(Locale.ROOT))) {
                throw new SQLException("SQLite journal mode must be PERSIST for secure reusable sidecars");
            }
        }
    }

    /**
     * Gives the database a rollback journal that is private before SQLite writes into it. SQLite would create a missing
     * one with the permissions of its directory on Windows, and PERSIST reuses the file for every later transaction: a
     * descriptor another account opened meanwhile would read them all.
     *
     * <p>SQLite deletes a journal it finds beside a database without any page, so the first pages are written first.
     * That transaction holds no project data and runs in DELETE mode, whose journal is gone when it ends: the file
     * PERSIST keeps is the one created here. A database seen with pages never goes through DELETE mode, which would
     * remove a journal another process is using.</p>
     *
     * <p>Between two processes the view can be out of date: one that found no page can remove the journal of another
     * that has written them since. That journal is created again with the permissions of the directory, and restricted
     * by the next connection. The gate orders the threads of this process only.</p>
     *
     * <p>The journal is restricted here, whether this call created it or found it.</p>
     */
    static void preparePrivateJournal(
            Connection connection, Path databasePath, LocalWritePermissionHardener hardener,
            SqliteInitializationGate gate) throws SQLException {
        if (hasNoContent(databasePath)) {
            gate.prepare(() -> writeFirstPages(connection));
        }
        if (gate.verify(() -> persistJournalThenCountPages(connection)) == 0) {
            gate.prepare(() -> {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("PRAGMA journal_mode = DELETE");
                }
                return writeFirstPages(connection);
            });
            gate.verify(() -> persistJournalThenCountPages(connection));
        }
        keepPrivateJournal(sidecar(databasePath, "-journal"), hardener, hardener::hardenFile);
    }

    /**
     * Creates the journal private, or keeps the one there, then restricts it. Another connection can remove it between
     * these steps: it is then created private again. A refusal that lasts is given after a bounded number of attempts,
     * and an entry that is not a regular file is refused at once.
     */
    static void keepPrivateJournal(Path journal, LocalWritePermissionHardener hardener, Consumer<Path> restriction) {
        for (int attempt = 1; ; attempt++) {
            rejectUnsafeSidecarEntry(journal);
            try {
                hardener.createPrivateFileIfAbsent(journal);
                restriction.accept(journal);
                return;
            } catch (LocalWritePermissionHardener.LocalWritePermissionException | IllegalArgumentException refused) {
                if (attempt == JOURNAL_ATTEMPTS) {
                    throw refused;
                }
            }
        }
    }

    private static boolean hasNoContent(Path databasePath) throws SQLException {
        try {
            return Files.size(databasePath) == 0;
        } catch (IOException unreadable) {
            throw new SQLException("SQLite database file cannot be read", unreadable);
        }
    }

    /**
     * The count is read under SQLite's shared lock: it waits for another process that is writing the first pages, whose
     * temporary journal is gone when that lock is granted. An interrupted first transaction is rolled back to no page.
     */
    private static int persistJournalThenCountPages(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            ensurePersistentJournalMode(statement);
            return countPages(statement);
        }
    }

    private static int countPages(Statement statement) throws SQLException {
        try (ResultSet pages = statement.executeQuery("PRAGMA page_count")) {
            return pages.next() ? pages.getInt(1) : 0;
        }
    }

    /** The write lock is taken before the count: of two processes that find no page, one writes them. */
    private static Void writeFirstPages(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("BEGIN IMMEDIATE");
            if (countPages(statement) == 0) {
                statement.execute("CREATE TABLE morpheus_local_security_probe(id INTEGER PRIMARY KEY)");
                statement.execute("DROP TABLE morpheus_local_security_probe");
            }
            statement.execute("COMMIT");
        }
        return null;
    }

    private static void rejectWalAndShm(Path databasePath) throws SQLException {
        if (Files.exists(sidecar(databasePath, "-wal"), LinkOption.NOFOLLOW_LINKS)
                || Files.exists(sidecar(databasePath, "-shm"), LinkOption.NOFOLLOW_LINKS)) {
            throw new SQLException("SQLite WAL/SHM sidecars must be absent in PERSIST mode");
        }
    }

    private static Path sidecar(Path databasePath, String suffix) {
        return Path.of(databasePath + suffix);
    }
}
