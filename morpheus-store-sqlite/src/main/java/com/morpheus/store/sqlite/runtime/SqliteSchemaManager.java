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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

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
                    "/db/migration/V026__portfolio_reference_order_index.sql"),
            new Migration(27, "drop-unread-policy-audit-index",
                    "/db/migration/V027__drop_unread_policy_audit_index.sql"),
            new Migration(28, "project-provider", "/db/migration/V028__project_provider.sql"),
            new Migration(29, "change-source-filing", "/db/migration/V029__change_source_filing.sql"),
            new Migration(30, "archived-changes-left-out", "/db/migration/V030__archived_changes_left_out.sql"),
            new Migration(31, "requirement-history", "/db/migration/V031__requirement_history.sql"));
    static final int SUPPORTED_SCHEMA_VERSION = 31;

    /** The one read of the ledger, shared by the verification of an operation and that of a backup. */
    static final String LEDGER_READ = "SELECT version, name, checksum FROM schema_migrations ORDER BY version";

    private final Supplier<Catalog> catalog;

    SqliteSchemaManager() {
        this(Catalog::ofProcess);
    }

    SqliteSchemaManager(Catalog catalog) {
        Objects.requireNonNull(catalog, "catalog");
        this.catalog = () -> catalog;
    }

    private SqliteSchemaManager(Supplier<Catalog> catalog) {
        this.catalog = catalog;
    }

    void migrate(Connection connection) {
        if (SqliteConnectionScope.schemaReadyIfActive()) return;
        SqliteTransactionRunner.runVoid(connection, "SQLite schema migration failed", current -> {
            createMigrationLedger(current);
            Catalog known = catalog.get();
            Map<Integer, AppliedMigration> recorded = readLedger(current);
            rejectFutureSchema(recorded);

            for (Catalog.Known migration : known.migrations()) {
                applyMigration(current, migration, recorded.get(migration.version()));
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

    private Map<Integer, AppliedMigration> readLedger(Connection connection) throws SQLException {
        Map<Integer, AppliedMigration> recorded = new LinkedHashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(LEDGER_READ)) {
            while (result.next()) {
                recorded.put(result.getInt("version"),
                        new AppliedMigration(result.getString("name"), result.getString("checksum")));
            }
        }
        return recorded;
    }

    private static void rejectFutureSchema(Map<Integer, AppliedMigration> recorded) {
        int version = recorded.keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (version > SUPPORTED_SCHEMA_VERSION) {
            throw new KnowledgeStoreException(
                    "SQLite schema version " + version + " is newer than supported " + SUPPORTED_SCHEMA_VERSION);
        }
    }

    private void applyMigration(Connection connection, Catalog.Known migration, AppliedMigration applied)
            throws SQLException {
        if (applied != null) {
            if (!migration.accepts(applied.name(), applied.checksum())) {
                throw new KnowledgeStoreException(
                        "SQLite migration history mismatch for version " + migration.version());
            }
            return;
        }

        executeScript(connection, migration.script());
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO schema_migrations(version, name, checksum, applied_at) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, migration.version());
            statement.setString(2, migration.name());
            statement.setString(3, migration.canonicalChecksum());
            statement.setString(4, Instant.now().toString());
            statement.executeUpdate();
        }
    }

    void executeScript(Connection connection, String script) throws SQLException {
        for (String sql : SqliteSqlStatements.split(script)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }
    }

    /** Whether a recorded migration is one this runtime knows, by the rule of {@link Catalog.Known#accepts}. */
    static boolean accepts(int version, String name, String checksum) {
        Catalog.Known migration = Catalog.ofProcess().find(version);
        return migration != null && migration.accepts(name, checksum);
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

    /**
     * The migrations this runtime knows, each with its canonical text and the two checksums it admits. Immutable once
     * built, read at most once per process: only the ledger of the database changes between two operations, so the
     * comparison to it is redone each time and the migrations are not read again.
     */
    static final class Catalog {
        /** Reads the text of one migration resource; a test hands one that counts its reads. */
        @FunctionalInterface
        interface ScriptLoader {
            String load(String resourcePath);
        }

        private static final AtomicReference<Catalog> PROCESS = new AtomicReference<>();

        private final List<Known> migrations;
        private final Map<Integer, Known> byVersion;

        Catalog(ScriptLoader loader) {
            Objects.requireNonNull(loader, "loader");
            List<Known> loaded = new ArrayList<>(MIGRATIONS.size());
            Map<Integer, Known> indexed = new LinkedHashMap<>();
            for (Migration migration : MIGRATIONS) {
                Known known = Known.of(migration, loader.load(migration.resourcePath()));
                loaded.add(known);
                indexed.put(known.version(), known);
            }
            this.migrations = Collections.unmodifiableList(loaded);
            this.byVersion = Collections.unmodifiableMap(indexed);
        }

        /** The catalog of the process, read on first use. A failed read is not kept: the next call reads again. */
        static Catalog ofProcess() {
            Catalog current = PROCESS.get();
            if (current != null) {
                return current;
            }
            PROCESS.compareAndSet(null, new Catalog(SqliteSchemaManager::loadScript));
            return PROCESS.get();
        }

        List<Known> migrations() {
            return migrations;
        }

        Known find(int version) {
            return byVersion.get(version);
        }

        record Known(int version, String name, String script, String canonicalChecksum, String crlfChecksum) {
            private static Known of(Migration migration, String text) {
                String script = text.replace("\r\n", "\n");
                return new Known(migration.version(), migration.name(), script, TextDigest.sha256(script),
                        TextDigest.sha256(script.replace("\n", "\r\n")));
            }

            /**
             * Whether a recorded migration is this one. The checksum identifies the text of the migration, not the
             * bytes a checkout produced: builds of the same commit made from an LF and a CRLF checkout must accept
             * each other's databases, and databases written before the checksum was normalised hold the digest of
             * whichever convention their build used. Exactly those two digests are accepted, so a change to the
             * content is still refused. The recorded value is never rewritten (ADR-0184).
             */
            boolean accepts(String recordedName, String recordedChecksum) {
                return name.equals(recordedName)
                        && (canonicalChecksum.equals(recordedChecksum) || crlfChecksum.equals(recordedChecksum));
            }
        }
    }
}
