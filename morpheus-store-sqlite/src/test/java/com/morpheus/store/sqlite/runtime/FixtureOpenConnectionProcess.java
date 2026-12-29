package com.morpheus.store.sqlite.runtime;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Child-process fixture that opens a connection on the database it is given, writes one transaction and exits:
 * {@code 0} when both succeeded. It stops at the connection: two processes that migrate one database at once may
 * refuse one of the two, which is another subject.
 */
public final class FixtureOpenConnectionProcess {
    private FixtureOpenConnectionProcess() {
    }

    public static void main(String[] arguments) throws SQLException {
        try (Connection connection = SqliteDatabaseSecurity.open(Path.of(arguments[0]));
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS openers(id INTEGER PRIMARY KEY)");
            statement.execute("INSERT INTO openers DEFAULT VALUES");
        }
    }
}
