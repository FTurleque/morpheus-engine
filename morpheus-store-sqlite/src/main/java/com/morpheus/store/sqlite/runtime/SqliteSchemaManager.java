package com.morpheus.store.sqlite.runtime;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.store.KnowledgeStoreException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;

/** Minimal explicit SQL migration runner for the embedded SQLite adapter. */
final class SqliteSchemaManager {
    private static final List<Migration> MIGRATIONS = List.of(
            new Migration(1, "foundation", "/db/migration/V001__foundation.sql"),
            new Migration(2, "project-root-uniqueness", "/db/migration/V002__project_root_uniqueness.sql"),
            new Migration(3, "entity-identity-bindings", "/db/migration/V003__entity_identity_bindings.sql"),
            new Migration(4, "versioned-requirement-persistence", "/db/migration/V004__versioned_requirement_persistence.sql"),
            new Migration(5, "snapshot-traceability-persistence", "/db/migration/V005__snapshot_traceability_persistence.sql"),
            new Migration(6, "snapshot-external-reference-persistence", "/db/migration/V006__snapshot_external_reference_persistence.sql"),
            new Migration(7, "snapshot-business-content-projection", "/db/migration/V007__snapshot_business_content_projection.sql"),
            new Migration(8, "sync-state-and-source-inventory", "/db/migration/V008__sync_state_and_source_inventory.sql"),
            new Migration(9, "snapshot-acceptance-criteria", "/db/migration/V009__snapshot_acceptance_criteria.sql"),
            new Migration(10, "constraint-semantics", "/db/migration/V010__constraint_semantics.sql"),
            new Migration(11, "controlled-lifecycle-mutations", "/db/migration/V011__controlled_lifecycle_mutations.sql"),
            new Migration(12, "multi-provider-composition", "/db/migration/V012__multi_provider_composition.sql"),
            new Migration(13, "portfolio-intelligence", "/db/migration/V013__portfolio_intelligence.sql"),
            new Migration(14, "saved-views", "/db/migration/V014__saved_views.sql"),
            new Migration(15, "policy-packs", "/db/migration/V015__policy_packs.sql"),
            new Migration(16, "specification-version-sequence-integrity",
                    "/db/migration/V016__specification_version_sequence_integrity.sql"),
            new Migration(17, "specification-version-sequence-reservations",
                    "/db/migration/V017__specification_version_sequence_reservations.sql"),
            new Migration(18, "policy-version-sequence-integrity",
                    "/db/migration/V018__policy_version_sequence_integrity.sql"),
            new Migration(19, "sync-state-revision", "/db/migration/V019__sync_state_revision.sql"),
            new Migration(20, "composition-precedence-recorded",
                    "/db/migration/V020__composition_precedence_recorded.sql"),
            new Migration(21, "policy-audit-order-key", "/db/migration/V021__policy_audit_order_key.sql"),
            new Migration(22, "serve-ordered-reads-from-an-index",
                    "/db/migration/V022__serve_ordered_reads_from_an_index.sql"),
            new Migration(23, "source-archive-order-key", "/db/migration/V023__source_archive_order_key.sql"),
            new Migration(24, "requirement-page-order-keys", "/db/migration/V024__requirement_page_order_keys.sql"),
            new Migration(25, "composition-state-snapshot-key",
                    "/db/migration/V025__composition_state_snapshot_key.sql"),
            new Migration(26, "portfolio-reference-order-index",
                    "/db/migration/V026__portfolio_reference_order_index.sql"));
    static final int SUPPORTED_SCHEMA_VERSION = 26;

    void migrate(Connection connection) {
        if (SqliteConnectionScope.schemaReadyIfActive()) return;
        SqliteTransactionRunner.runVoid(connection, "SQLite schema migration failed", current -> {
            createMigrationLedger(current);
            rejectFutureSchema(current);

            for (Migration migration : MIGRATIONS) {
                applyMigration(current, migration);
            }
        });
        SqliteConnectionScope.markSchemaReadyIfActive();
    }

    int currentVersion(Connection connection) {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_migrations")) {
            return result.next() ? result.getInt(1) : 0;
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read SQLite schema version", exception);
        }
    }

    private void createMigrationLedger(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        version INTEGER PRIMARY KEY,
                        name TEXT NOT NULL,
                        checksum TEXT NOT NULL,
                        applied_at TEXT NOT NULL
                    )
                    """);
        }
    }

    private void rejectFutureSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_migrations")) {
            int version = result.next() ? result.getInt(1) : 0;
            if (version > SUPPORTED_SCHEMA_VERSION) {
                throw new KnowledgeStoreException(
                        "SQLite schema version " + version + " is newer than supported " + SUPPORTED_SCHEMA_VERSION);
            }
        }
    }

    private void applyMigration(Connection connection, Migration migration) throws SQLException {
        String script = canonicalScript(migration);
        AppliedMigration applied = findAppliedMigration(connection, migration.version());

        if (applied != null) {
            if (!accepts(migration.version(), applied.name(), applied.checksum())) {
                throw new KnowledgeStoreException(
                        "SQLite migration history mismatch for version " + migration.version());
            }
            return;
        }

        executeScript(connection, script);
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schema_migrations(version, name, checksum, applied_at) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, migration.version());
            statement.setString(2, migration.name());
            statement.setString(3, TextDigest.sha256(script));
            statement.setString(4, Instant.now().toString());
            statement.executeUpdate();
        }
    }

    private AppliedMigration findAppliedMigration(Connection connection, int version) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT name, checksum FROM schema_migrations WHERE version = ?")) {
            statement.setInt(1, version);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return null;
                }
                return new AppliedMigration(result.getString("name"), result.getString("checksum"));
            }
        }
    }

    void executeScript(Connection connection, String script) throws SQLException {
        for (String sql : SqliteSqlStatements.split(script)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }
    }

    /**
     * Whether a recorded migration is one this runtime knows. The checksum identifies the text of the migration, not
     * the bytes a checkout produced: builds of the same commit made from an LF and a CRLF checkout must accept each
     * other's databases, and databases written before the checksum was normalised hold the digest of whichever
     * convention their build used. Exactly those two digests are accepted, so a change to the content is still
     * refused. The recorded value is never rewritten (ADR-0021).
     */
    static boolean accepts(int version, String name, String checksum) {
        for (Migration migration : MIGRATIONS) {
            if (migration.version() == version) {
                String script = canonicalScript(migration);
                return migration.name().equals(name)
                        && (TextDigest.sha256(script).equals(checksum)
                                || TextDigest.sha256(script.replace("\n", "\r\n")).equals(checksum));
            }
        }
        return false;
    }

    private static String canonicalScript(Migration migration) {
        return loadScript(migration.resourcePath()).replace("\r\n", "\n");
    }

    private static String loadScript(String resourcePath) {
        try (var stream = SqliteSchemaManager.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new KnowledgeStoreException("SQLite migration resource not found: " + resourcePath);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new KnowledgeStoreException("Cannot read SQLite migration resource: " + resourcePath, exception);
        }
    }

    private record Migration(int version, String name, String resourcePath) {
    }

    private record AppliedMigration(String name, String checksum) {
    }
}
