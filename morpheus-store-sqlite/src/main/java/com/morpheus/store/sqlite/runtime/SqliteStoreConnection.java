package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.operability.StartupOwnership;
import com.morpheus.application.store.KnowledgeStoreException;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Opens the connection a SQLite store owns, and migrates it under explicit ownership.
 *
 * <p>Every store used to write this out itself: open, migrate, and on failure {@code closeQuietly(opened)} from
 * a {@code catch (SQLException | RuntimeException)}. An {@link Error} raised while migrating -- an
 * {@link ExceptionInInitializerError} from a static initializer, a {@link LinkageError} from a mismatched
 * driver -- walked straight past that catch, so the connection and the shared database lease behind it stayed
 * held with nobody left to release them: the constructor never returns, so the object that would have closed
 * them was never built.</p>
 *
 * <p>The connection is registered with {@link StartupOwnership} the moment it exists. Anything that fails
 * afterwards releases it, whatever its type, and the failure that caused it keeps propagating with the release
 * failure attached as suppressed rather than substituted.</p>
 */
public final class SqliteStoreConnection {

    private SqliteStoreConnection() {
    }

    /** A store-specific step that must run on the connection before the schema is migrated. */
    @FunctionalInterface
    public interface Preparation {
        void apply(Connection connection) throws SQLException;
    }

    /**
     * @param initializationFailureMessage names the store in the exception a checked failure is wrapped in
     */
    public static Connection openAndMigrate(Path databasePath, String initializationFailureMessage) {
        return openAndMigrate(databasePath, initializationFailureMessage, connection -> { });
    }

    public static Connection openAndMigrate(
            Path databasePath, String initializationFailureMessage, Preparation prepare) {
        Objects.requireNonNull(prepare, "prepare");
        return open(
                databasePath,
                initializationFailureMessage,
                () -> SqliteDatabaseSecurity.open(databasePath),
                prepare);
    }

    public static Connection openAndMigrate(
            Path databasePath, int busyTimeoutMillis, String initializationFailureMessage) {
        if (busyTimeoutMillis <= 0 || busyTimeoutMillis > 60_000) {
            throw new IllegalArgumentException("busyTimeoutMillis must be between 1 and 60000");
        }
        return open(
                databasePath,
                initializationFailureMessage,
                () -> SqliteDatabaseSecurity.open(databasePath, busyTimeoutMillis),
                connection -> { });
    }

    private static Connection open(
            Path databasePath,
            String initializationFailureMessage,
            Opening opening,
            Preparation prepare) {
        Objects.requireNonNull(databasePath, "databasePath");
        Objects.requireNonNull(initializationFailureMessage, "initializationFailureMessage");
        try (StartupOwnership owned = new StartupOwnership()) {
            Connection connection = owned.keep(opening.open(), SqliteStoreConnection::release);
            prepare.apply(connection);
            bringSchemaUpToDate(connection, databasePath);
            owned.transferred();
            return connection;
        } catch (KnowledgeStoreException failure) {
            throw failure;
        } catch (SQLException | RuntimeException failure) {
            throw new KnowledgeStoreException(initializationFailureMessage, failure);
        }
    }

    /**
     * Verifies the schema beside the other connections of this process when it is already the supported one, and
     * otherwise takes its turn alone. A connection that waited for that turn finds the schema another one migrated,
     * which is why the version is read again under it.
     */
    private static void bringSchemaUpToDate(Connection connection, Path databasePath) throws SQLException {
        if (SqliteConnectionScope.schemaReadyIfActive()) {
            return;
        }
        SqliteSchemaManager schema = new SqliteSchemaManager();
        SqliteInitializationGate gate = SqliteDatabaseLease.initializationGate(databasePath);
        boolean alreadySupported = gate.verify(() -> {
            if (SqlitePreMigrationCopy.recordedVersion(connection) != SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION) {
                return false;
            }
            schema.migrate(connection);
            return true;
        });
        if (alreadySupported) {
            return;
        }
        gate.prepare(() -> {
            new SqlitePreMigrationCopy().keepIfTheSchemaWillAdvance(connection, databasePath);
            schema.migrate(connection);
            return null;
        });
    }

    @FunctionalInterface
    private interface Opening {
        Connection open() throws SQLException;
    }

    /**
     * {@link Connection#close()} is declared to throw, and {@link StartupOwnership} releases through a consumer.
     * Converting here keeps the release failure reportable: it reaches the caller as a suppressed exception on
     * the initialization failure, which stays primary.
     */
    private static void release(Connection connection) {
        try {
            connection.close();
        } catch (SQLException failure) {
            throw new KnowledgeStoreException("Cannot release the SQLite connection opened for initialization", failure);
        }
    }
}
