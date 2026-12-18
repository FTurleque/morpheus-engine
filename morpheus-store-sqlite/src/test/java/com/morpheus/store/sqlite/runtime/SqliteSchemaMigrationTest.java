package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteSchemaMigrationTest {

    @TempDir
    Path tempDir;

    @Test
    void migrationsCreateVersionedNormalizedFoundationWithoutGenericJsonPayload() throws Exception {
        Path database = tempDir.resolve("schema.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Constructor applies migrations.
        }

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            assertEquals(SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION, new SqliteSchemaManager().currentVersion(connection));
            List<String> expectedTables = List.of(
                    "schema_migrations",
                    "projects",
                    "knowledge_snapshots",
                    "entity_identity_bindings",
                    "specification_versions",
                    "specification_version_sequences",
                    "snapshot_specification_versions",
                    "requirement_versions",
                    "traceability_links",
                    "traceability_link_evidence",
                    "snapshot_traceability_links",
                    "snapshot_external_references",
                    "snapshot_external_reference_attributes",
                    "snapshot_external_reference_history",
                    "snapshot_business_content",
                    "snapshot_evidence",
                    "snapshot_specifications",
                    "snapshot_scenarios",
                    "snapshot_scenario_preconditions",
                    "snapshot_changes",
                    "snapshot_change_scope",
                    "snapshot_change_out_of_scope",
                    "snapshot_change_risks",
                    "snapshot_constraints",
                    "snapshot_constraint_blocking_targets",
                    "snapshot_constraint_supporting_evidence",
                    "snapshot_design_decisions",
                    "snapshot_implementation_tasks",
                    "snapshot_acceptance_criteria",
                    "snapshot_acceptance_verification_evidence",
                    "sync_state",
                    "sync_inventory_entries",
                    "sync_source_archives",
                    "change_lifecycle_state",
                    "change_lifecycle_mutation_audit",
                    "composition_snapshot_state",
                    "composition_provider_state",
                    "composition_conflict",
                    "composition_conflict_candidate",
                    "portfolios",
                    "portfolio_memberships",
                    "portfolio_cross_project_references",
                    "portfolio_freshness",
                    "saved_views",
                    "saved_view_versions",
                    "policy_packs",
                    "policy_pack_versions",
                    "policy_pack_activations",
                    "policy_overrides",
                    "policy_audit");
            expectedTables.forEach(table -> assertTrue(tableExistsUnchecked(connection, table), "missing table " + table));
            assertTrue(indexExists(connection, "uq_projects_root"));
            assertTrue(indexExists(connection, "idx_entity_identity_bindings_domain_identity"));
            assertTrue(indexExists(connection, "uq_requirement_versions_current_snapshot_identity"));
            assertTrue(indexExists(connection, "idx_requirement_versions_current_order"));
            assertTrue(indexExists(connection, "uq_specification_versions_project_sequence"));
            assertTrue(indexExists(connection, "idx_traceability_links_source"));
            assertTrue(indexExists(connection, "idx_traceability_links_target"));
            assertFalse(indexExists(connection, "idx_snapshot_traceability_links_snapshot"));
            assertTrue(indexExists(connection, "idx_snapshot_external_references_owner"));
            assertFalse(indexExists(connection, "idx_snapshot_specifications_snapshot"));
            assertFalse(indexExists(connection, "idx_snapshot_scenarios_snapshot"));
            assertFalse(indexExists(connection, "idx_snapshot_changes_snapshot"));
            assertTrue(indexExists(connection, "idx_snapshot_constraints_change"));
            assertFalse(indexExists(connection, "idx_snapshot_constraint_blocking_targets"));
            assertFalse(indexExists(connection, "idx_snapshot_constraint_supporting_evidence"));
            assertTrue(indexExists(connection, "idx_snapshot_design_decisions_change"));
            assertTrue(indexExists(connection, "idx_snapshot_implementation_tasks_change"));
            assertTrue(indexExists(connection, "idx_snapshot_acceptance_requirement"));
            assertTrue(indexExists(connection, "idx_snapshot_acceptance_change"));
            assertTrue(indexExists(connection, "idx_snapshot_acceptance_status"));
            assertFalse(indexExists(connection, "idx_sync_inventory_entries_project"));
            assertFalse(indexExists(connection, "idx_sync_source_archives_project_time"));
            assertTrue(indexExists(connection, "idx_sync_source_archives_project_order"));
            assertTrue(indexExists(connection, "idx_change_lifecycle_audit_change"));
            assertTrue(indexExists(connection, "composition_conflict_unique"));
            assertTrue(indexExists(connection, "idx_portfolio_memberships_project"));
            assertTrue(indexExists(connection, "idx_portfolio_reference_source"));
            assertTrue(indexExists(connection, "idx_portfolio_reference_target"));
            assertTrue(indexExists(connection, "idx_saved_views_scope"));
            assertFalse(indexExists(connection, "idx_saved_view_versions_identity"));
            assertFalse(indexExists(connection, "idx_policy_pack_versions_pack"));
            assertFalse(indexExists(connection, "idx_policy_pack_activations_scope"));
            assertFalse(indexExists(connection, "idx_policy_overrides_scope"));
            assertFalse(indexExists(connection, "idx_policy_audit_pack"));
            assertTrue(indexExists(connection, "idx_policy_audit_pack_order"));
            assertTrue(triggerExists(connection, "trg_policy_packs_revision_step"));
            assertTrue(triggerExists(connection, "trg_policy_pack_versions_latest"));
            assertEquals(
                    List.of("UNKNOWN"),
                    defaultValues(connection, "snapshot_constraints", "applicability"));

            for (String table : expectedTables) {
                if (!table.equals("schema_migrations")) {
                    assertFalse(columnNames(connection, table).stream()
                            .anyMatch(name -> name.toLowerCase().contains("json")), "JSON-like column in " + table);
                }
            }
        }
    }

    @Test
    void migrationReplayIsIdempotentAndLedgerContainsOneEntryPerSupportedMigration() throws Exception {
        Path database = tempDir.resolve("replay.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // First application.
        }
        List<Integer> afterFirstOpening = ledgerVersions(database);
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Replay must be a no-op.
        }
        List<Integer> afterReplay = ledgerVersions(database);

        assertEquals(afterFirstOpening, afterReplay, "reopening must neither add, remove nor duplicate a ledger row");
        List<Integer> oneEntryPerSupportedVersion = new ArrayList<>();
        for (int version = 1; version <= SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION; version++) {
            oneEntryPerSupportedVersion.add(version);
        }
        assertEquals(oneEntryPerSupportedVersion, afterReplay);

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT COUNT(*) AS count, MIN(LENGTH(checksum)) AS min_checksum, MAX(LENGTH(checksum)) AS max_checksum, "
                             + "SUM(checksum GLOB '*[^0-9a-f]*') AS not_hexadecimal FROM schema_migrations")) {
            assertTrue(result.next());
            assertEquals(SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION, result.getInt("count"));
            assertEquals(64, result.getInt("min_checksum"));
            assertEquals(64, result.getInt("max_checksum"));
            assertEquals(0, result.getInt("not_hexadecimal"), "every checksum is a SHA-256 in lower-case hexadecimal");
        }
    }

    private static List<Integer> ledgerVersions(Path database) throws Exception {
        List<Integer> versions = new ArrayList<>();
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT version FROM schema_migrations ORDER BY version")) {
            while (result.next()) {
                versions.add(result.getInt(1));
            }
        }
        return versions;
    }

    @Test
    void migrationSixteenRepairsHistoricalDuplicateSequencesBeforeAddingUniqueness() throws Exception {
        Path database = tempDir.resolve("duplicate-sequences.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Build the current schema so the fixture can downgrade only migration 16.
        }

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement()) {
            statement.execute("DROP INDEX uq_specification_versions_project_sequence");
            statement.execute("DELETE FROM schema_migrations WHERE version = 16");
            statement.execute("INSERT INTO projects(id, root_scheme, root_value) VALUES ('project-seq', 'file', 'fixture')");
            statement.execute("""
                    INSERT INTO specification_versions(
                        id, project_id, sequence, provider_version, source_revision, created_at, predecessor_id)
                    VALUES
                        ('version-a', 'project-seq', 1, NULL, 'a', '2026-08-19T10:00:00Z', NULL),
                        ('version-b', 'project-seq', 1, NULL, 'b', '2026-08-19T10:00:01Z', NULL),
                        ('version-c', 'project-seq', 2, NULL, 'c', '2026-08-19T10:00:02Z', NULL)
                    """);
        }

        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Reopen applies V016 and repairs the duplicate sequence before adding the unique index.
        }

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement();
             ResultSet result = statement.executeQuery(
                     "SELECT sequence FROM specification_versions WHERE project_id = 'project-seq' ORDER BY sequence")) {
            List<Long> sequences = new ArrayList<>();
            while (result.next()) sequences.add(result.getLong(1));
            assertEquals(List.of(1L, 2L, 3L), sequences);
            assertTrue(indexExists(connection, "uq_specification_versions_project_sequence"));
            assertEquals(SqliteSchemaManager.SUPPORTED_SCHEMA_VERSION, new SqliteSchemaManager().currentVersion(connection));
        }
    }

    @Test
    void theSchemaTiesEveryCompositionStateToItsSnapshot() throws Exception {
        Path database = tempDir.resolve("composition-key.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Constructor applies migrations.
        }

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement()) {
            try (ResultSet keys = statement.executeQuery("PRAGMA foreign_key_list(composition_snapshot_state)")) {
                assertTrue(keys.next(), "composition_snapshot_state declares no foreign key");
                assertEquals(
                        List.of("knowledge_snapshots", "snapshot_id", "id", "CASCADE"),
                        List.of(keys.getString("table"), keys.getString("from"), keys.getString("to"),
                                keys.getString("on_delete")));
            }
            statement.execute("PRAGMA foreign_keys = ON");

            SQLException refused = assertThrows(SQLException.class, () -> statement.execute(
                    "INSERT INTO composition_snapshot_state(snapshot_id, primary_provider_id) "
                            + "VALUES ('no-such-snapshot', 'openspec')"));

            assertTrue(refused.getMessage().contains("FOREIGN KEY constraint failed"), refused.getMessage());
            try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM composition_snapshot_state")) {
                assertTrue(rows.next());
                assertEquals(0, rows.getInt(1));
            }
        }
    }

    @Test
    void modifiedMigrationHistoryIsRejected() throws Exception {
        Path database = tempDir.resolve("tampered.db");
        try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
            // Apply the canonical migrations first.
        }

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             var statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE schema_migrations SET checksum = 'tampered' WHERE version = 1");
        }

        KnowledgeStoreException refused = assertThrows(KnowledgeStoreException.class, () -> {
            try (var ignored = new SqliteSpecificationKnowledgeStore(database)) {
                // Opening must fail before the store becomes usable.
            }
        });
        assertEquals("SQLite migration history mismatch for version 1", refused.getMessage());
    }

    @Test
    void projectAndActiveSnapshotSurviveStoreReopen() {
        Path database = tempDir.resolve("persistence.db");
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        ProjectStoreEntry project = new ProjectStoreEntry(projectId, new SourceLocator("file", "workspace"), new ProviderId("openspec"));
        KnowledgeSnapshotMetadata snapshot = new KnowledgeSnapshotMetadata(
                snapshotId,
                projectId,
                Optional.empty(),
                KnowledgeSnapshotState.READY,
                Optional.of("revision-1"),
                Instant.parse("2026-07-22T12:00:00Z"));

        try (var store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putProject(project);
            store.putSnapshot(snapshot);
            store.activateSnapshot(snapshotId, Optional.empty());
        }

        try (var reopened = new SqliteSpecificationKnowledgeStore(database)) {
            assertEquals(project, reopened.findProject(projectId).orElseThrow());
            assertEquals(project, reopened.findProjectByRoot(project.rootLocator()).orElseThrow());
            assertEquals(1, reopened.listProjects().size());
            assertEquals(snapshotId, reopened.activeSnapshot(projectId).orElseThrow().id());
            assertEquals(KnowledgeSnapshotState.ACTIVE, reopened.findSnapshot(snapshotId).orElseThrow().state());
        }
    }

    private boolean tableExistsUnchecked(java.sql.Connection connection, String tableName) {
        try {
            return tableExists(connection, tableName);
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private boolean tableExists(java.sql.Connection connection, String tableName) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
            statement.setString(1, tableName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean indexExists(java.sql.Connection connection, String indexName) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'index' AND name = ?")) {
            statement.setString(1, indexName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private boolean triggerExists(java.sql.Connection connection, String triggerName) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'trigger' AND name = ?")) {
            statement.setString(1, triggerName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private List<String> columnNames(java.sql.Connection connection, String tableName) throws Exception {
        List<String> names = new ArrayList<>();
        try (var statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (result.next()) {
                names.add(result.getString("name"));
            }
            return names;
        }
    }

    private List<String> defaultValues(java.sql.Connection connection, String tableName, String columnName) throws Exception {
        List<String> values = new ArrayList<>();
        try (var statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (result.next()) {
                if (columnName.equals(result.getString("name"))) {
                    String value = result.getString("dflt_value");
                    values.add(value == null ? "" : value.replace("'", ""));
                }
            }
            return values;
        }
    }
}
