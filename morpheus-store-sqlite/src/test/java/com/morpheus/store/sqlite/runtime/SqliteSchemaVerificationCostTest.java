package com.morpheus.store.sqlite.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifying the schema of a database that is already current costs one read of the ledger and no read of a migration
 * resource, whichever operation of the process asks.
 *
 * <p>The check ran one prepared statement on the ledger for every migration and read, hashed and re-hashed the text of
 * every migration resource, on every HTTP request, MCP call and CLI command. Only the ledger of the database changes
 * between two operations of a process; the text of the migrations does not. The counts are statements and resource
 * reads, never a timer.</p>
 *
 * <p>Planted violation, run once and reverted: the code before the catalog made
 * {@link #aCurrentDatabaseIsVerifiedByOneReadOfTheLedger} fail, listing a read of the highest version and one lookup of
 * the ledger per migration instead of the single read.</p>
 */
class SqliteSchemaVerificationCostTest {
    private static final String LEDGER_READ = SqliteSchemaManager.LEDGER_READ;

    @TempDir
    Path tempDir;

    @Test
    void aCurrentDatabaseIsVerifiedByOneReadOfTheLedger() throws Exception {
        Path database = tempDir.resolve("current.db");
        try (Connection real = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            new SqliteSchemaManager().migrate(real);

            List<String> statements = new ArrayList<>();
            new SqliteSchemaManager().migrate(recording(real, statements));

            List<String> ledgerReads = statements.stream().filter(sql -> sql.contains("schema_migrations")
                    && sql.startsWith("SELECT")).toList();
            assertEquals(List.of(LEDGER_READ), ledgerReads, "one read of the ledger, whatever the number of migrations: "
                    + statements);
            assertTrue(statements.stream().noneMatch(sql -> sql.startsWith("INSERT")),
                    "a current database records nothing: " + statements);
        }
    }

    @Test
    void theMigrationsAreReadOncePerCatalogWhateverTheNumberOfOperations() throws Exception {
        List<String> reads = new ArrayList<>();
        SqliteSchemaManager manager = new SqliteSchemaManager(new SqliteSchemaManager.Catalog(path -> {
            reads.add(path);
            return resource(path);
        }));

        try (Connection fresh = DriverManager.getConnection(
                "jdbc:sqlite:" + tempDir.resolve("fresh.db").toAbsolutePath())) {
            manager.migrate(fresh);
            manager.migrate(fresh);
            manager.migrate(fresh);
        }

        assertEquals(SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION, reads.size(),
                "each migration resource is read once for the catalog: " + reads);
        assertEquals(reads.size(), reads.stream().distinct().count(), "no resource is read twice: " + reads);
    }

    private static String resource(String path) {
        try (var stream = SqliteSchemaVerificationCostTest.class.getResourceAsStream(path)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static Connection recording(Connection real, List<String> statements) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[] {Connection.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("prepareStatement")) {
                        statements.add(String.valueOf(arguments[0]));
                    }
                    Object result = invoke(method, real, arguments);
                    if (method.getName().equals("createStatement")) {
                        return recording((Statement) result, statements);
                    }
                    return result;
                });
    }

    private static Statement recording(Statement real, List<String> statements) {
        return (Statement) Proxy.newProxyInstance(
                Statement.class.getClassLoader(),
                new Class<?>[] {Statement.class},
                (proxy, method, arguments) -> {
                    if (method.getName().startsWith("execute") && arguments != null && arguments.length > 0
                            && arguments[0] instanceof String sql) {
                        statements.add(sql.strip());
                    }
                    return invoke(method, real, arguments);
                });
    }

    private static Object invoke(java.lang.reflect.Method method, Object target, Object[] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }
}
