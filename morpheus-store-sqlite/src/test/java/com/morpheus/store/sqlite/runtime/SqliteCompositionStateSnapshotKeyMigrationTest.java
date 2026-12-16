package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.store.sqlite.adapter.SqliteCompositionStateStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The migration that ties the composition state to its snapshot, on a database of the level before it (24): the state of
 * an existing snapshot is kept with its conflict ids, and the state of an id that is no snapshot is removed with its
 * providers, conflicts and candidates, the pre-migration copy keeping them.
 */
class SqliteCompositionStateSnapshotKeyMigrationTest {
    private static final int LEVEL_BEFORE = 24;
    private static final String ORPHAN = KnowledgeSnapshotId.generate().toString();
    private static final Map<String, String> ORDERED_TABLES = orderedTables();

    @TempDir
    Path tempDir;

    /**
     * Planted violation, 16/12/2026: with the {@code WHERE snapshot_id IN (SELECT id FROM knowledge_snapshots)} filter
     * removed from the copy of the state table in {@code V025}, the open of this database failed with
     * {@code FOREIGN KEY constraint failed}; the filter was then restored.
     */
    @Test
    void theStateWithoutASnapshotIsRemovedAndTheCopyKeepsIt() throws Exception {
        Path database = tempDir.resolve("orphan.db");
        String snapshot = databaseBeforeTheMigration(database);
        write(database, snapshot, 7);
        Map<String, List<String>> keptBefore = rows(database);
        write(database, ORPHAN, 9);

        try (var store = new SqliteCompositionStateStore(database)) {
            CompositionSnapshotState read = store.find(KnowledgeSnapshotId.parse(snapshot)).orElseThrow();
            assertEquals(2, read.providers().size());
            assertEquals(2, read.conflicts().getFirst().candidates().size());
            assertEquals(Optional.empty(), store.find(KnowledgeSnapshotId.parse(ORPHAN)));
        }

        assertEquals(keptBefore, rows(database), "the rows of the existing snapshot, conflict ids included, and no other");
        assertEquals(List.of(), query(database, "PRAGMA foreign_key_check"));
        Map<String, List<String>> copied = rows(preMigrationCopy());
        assertTrue(copied.get("composition_snapshot_state").stream().anyMatch(row -> row.startsWith(ORPHAN)),
                "the pre-migration copy keeps the removed state");
        assertEquals(List.of(2, 4, 2, 4), copied.values().stream().map(List::size).toList());
    }

    @Test
    void aDatabaseWithoutOrphanIsMigratedUnchanged() throws Exception {
        Path database = tempDir.resolve("intact.db");
        String snapshot = databaseBeforeTheMigration(database);
        write(database, snapshot, 7);
        Map<String, List<String>> before = rows(database);

        try (var ignored = new SqliteCompositionStateStore(database)) {
            // Opening applies the migration.
        }

        assertEquals(before, rows(database));
        assertEquals(List.of(1, 2, 1, 2), before.values().stream().map(List::size).toList());
    }

    /** A database at the level before the migration, holding one snapshot, and its id. */
    private static String databaseBeforeTheMigration(Path database) throws Exception {
        ProjectSpecificationId project = ProjectSpecificationId.generate();
        String snapshot = KnowledgeSnapshotId.generate().toString();
        try (Connection connection = open(database)) {
            ReleasedSchemaUpgradeTest.applyBaseline(connection, LEVEL_BEFORE);
            insert(connection, "INSERT INTO projects(id, root_scheme, root_value) VALUES (?, 'file', 'workspace')",
                    project.toString());
            insert(connection, "INSERT INTO knowledge_snapshots(id, project_id, state, created_at) "
                    + "VALUES (?, ?, 'READY', '2026-12-16T09:00:00Z')", snapshot, project.toString());
        }
        return snapshot;
    }

    /** One state with two providers and a conflict of two candidates, written past the store, foreign keys off. */
    private static void write(Path database, String snapshot, long conflictId) throws SQLException {
        try (Connection connection = open(database)) {
            insert(connection, "INSERT INTO composition_snapshot_state VALUES (?, 'openspec')", snapshot);
            insert(connection, "INSERT INTO composition_provider_state VALUES "
                    + "(?, 'openspec', 100, 1, 1, 0), (?, 'markdown', 50, 0, 1, 2)", snapshot, snapshot);
            insert(connection, "INSERT INTO composition_conflict VALUES "
                    + "(?, ?, 'REQUIREMENT', 'auth', 'title', 'PRECEDENCE_RECORDED', 'openspec', 'higher precedence')",
                    conflictId, snapshot);
            insert(connection, "INSERT INTO composition_conflict_candidate VALUES "
                    + "(?, 0, 'openspec', 100, 'Login', 'specs/a.md', 'evidence-1'), "
                    + "(?, 1, 'markdown', 50, 'Sign in', 'docs/a.md', 'evidence-2')", conflictId, conflictId);
        }
    }

    private static void insert(Connection connection, String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < values.length; index++) {
                statement.setObject(index + 1, values[index]);
            }
            statement.executeUpdate();
        }
    }

    private static Map<String, String> orderedTables() {
        Map<String, String> tables = new LinkedHashMap<>();
        tables.put("composition_snapshot_state", "snapshot_id");
        tables.put("composition_provider_state", "snapshot_id, provider_id");
        tables.put("composition_conflict", "conflict_id");
        tables.put("composition_conflict_candidate", "conflict_id, candidate_order");
        return tables;
    }

    /** Every row of the four composition tables, each rendered column by column, in the order of its key. */
    private static Map<String, List<String>> rows(Path database) throws SQLException {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        for (Map.Entry<String, String> table : ORDERED_TABLES.entrySet()) {
            rows.put(table.getKey(), query(database,
                    "SELECT * FROM " + table.getKey() + " ORDER BY " + table.getValue()));
        }
        return rows;
    }

    private static List<String> query(Path database, String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection connection = open(database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            int columns = result.getMetaData().getColumnCount();
            while (result.next()) {
                StringBuilder row = new StringBuilder();
                for (int column = 1; column <= columns; column++) {
                    row.append(result.getString(column)).append('|');
                }
                rows.add(row.toString());
            }
        }
        return rows;
    }

    private Path preMigrationCopy() throws IOException {
        try (Stream<Path> files = Files.list(tempDir)) {
            List<Path> copies = files
                    .filter(path -> path.getFileName().toString().matches(
                            "orphan\\.db\\.pre-migration-v0" + LEVEL_BEFORE + "-.+\\.db"))
                    .toList();
            assertFalse(copies.isEmpty(), "no pre-migration copy was kept");
            return copies.getFirst();
        }
    }

    private static Connection open(Path database) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
    }
}
