package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.FiledRequirementWriting;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.version.SpecificationVersionId;
import com.morpheus.store.sqlite.runtime.SqliteStoreConnection;
import com.morpheus.store.sqlite.runtime.SqliteTransactionRunner;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** SQLite adapter for snapshot-owned non-Requirement business-content projection. */
public final class SqliteSnapshotBusinessContentStore implements SnapshotBusinessContentStore, AutoCloseable {
    private static final Pattern SQL_IDENTIFIER = Pattern.compile("[a-z][a-z0-9_]{0,63}");

    private final Connection connection;
    private final SqliteSnapshotBusinessContentReader reader;
    private final SqliteSnapshotBusinessContentWriter writer;
    private boolean closed;

    public SqliteSnapshotBusinessContentStore(Path databasePath) {
        Objects.requireNonNull(databasePath, "databasePath");
        this.connection = SqliteStoreConnection.openAndMigrate(
                databasePath, "Cannot initialize SQLite snapshot business content store", SqliteSnapshotBusinessContentStore::configure);
        this.reader = new SqliteSnapshotBusinessContentReader(connection);
        this.writer = new SqliteSnapshotBusinessContentWriter(connection);
    }

    /** Over a connection the caller opened on a migrated database, so that a test can count what the store reads. */
    SqliteSnapshotBusinessContentStore(Connection connection) {
        this.connection = Objects.requireNonNull(connection, "connection");
        this.reader = new SqliteSnapshotBusinessContentReader(connection);
        this.writer = new SqliteSnapshotBusinessContentWriter(connection);
    }

    @Override
    public void putSnapshotContent(SnapshotBusinessContent content) {
        ensureOpen();
        Objects.requireNonNull(content, "content");
        try {
            ProjectSpecificationId projectId = reader.snapshotProject(content.snapshotId())
                    .orElseThrow(() -> new KnowledgeStoreException("snapshot not found: " + content.snapshotId()));
            SpecificationVersionId boundVersion = reader.snapshotVersion(content.snapshotId())
                    .orElseThrow(() -> new KnowledgeStoreException(
                            "snapshot has no specification version binding: " + content.snapshotId()));
            content.requireBoundTo(boundVersion);
            content.requireOwnedBy(projectId);

            Optional<SnapshotBusinessContent> existing = reader.find(content.snapshotId());
            if (existing.isPresent()) {
                if (!existing.orElseThrow().equals(content)) {
                    throw new KnowledgeStoreException("snapshot business content collision: " + content.snapshotId());
                }
                return;
            }

            SqliteTransactionRunner.runVoid(
                    connection,
                    "Cannot store snapshot business content " + content.snapshotId(),
                    ignored -> writer.insert(content));
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot store snapshot business content " + content.snapshotId(), exception);
        }
    }

    @Override
    public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        try {
            return reader.find(snapshotId);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read snapshot business content " + snapshotId, exception);
        }
    }

    @Override
    public Optional<SnapshotBusinessContent> findUnarchivedContent(KnowledgeSnapshotId snapshotId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        try {
            return reader.findUnarchived(snapshotId);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read the current business content of snapshot " + snapshotId, exception);
        }
    }

    @Override
    public Optional<List<Evidence>> findEvidence(KnowledgeSnapshotId snapshotId, Set<EvidenceId> evidenceIds) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(evidenceIds, "evidenceIds");
        try {
            return reader.findEvidence(snapshotId, evidenceIds);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read the evidence of snapshot " + snapshotId, exception);
        }
    }

    @Override
    public List<FiledRequirementWriting> requirementWritings(
            KnowledgeSnapshotId snapshotId, RequirementId requirementId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(requirementId, "requirementId");
        try {
            return reader.requirementWritings(snapshotId, requirementId);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot read the requirement writings of snapshot " + snapshotId, exception);
        }
    }

    @Override
    public Optional<RequirementHistoryCoverage> findRequirementHistoryCoverage(
            KnowledgeSnapshotId snapshotId, ProviderId providerId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(providerId, "providerId");
        try {
            return reader.requirementHistoryCoverage(snapshotId, providerId);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException(
                    "Cannot read the requirement history coverage of snapshot " + snapshotId, exception);
        }
    }

    @Override
    public int findArchivedChangesLeftOut(KnowledgeSnapshotId snapshotId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        try {
            return reader.archivedChangesLeftOut(snapshotId);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException(
                    "Cannot read the archived changes left out of snapshot " + snapshotId, exception);
        }
    }

    @Override
    public NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
        ensureOpen();
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(changeId, "changeId");
        try {
            return reader.standingOf(snapshotId, changeId);
        } catch (SQLException exception) {
            throw new KnowledgeStoreException(
                    "Cannot read where change " + changeId + " stands in snapshot " + snapshotId, exception);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        try {
            connection.close();
            closed = true;
        } catch (SQLException exception) {
            throw new KnowledgeStoreException("Cannot close SQLite snapshot business content store", exception);
        }
    }

    /** Rejects every interpolated SQL identifier outside the deliberately tiny internal identifier grammar. */
    static String requireSqlIdentifier(String identifier, String role) {
        Objects.requireNonNull(identifier, role);
        if (!SQL_IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalArgumentException(
                    "SQLite " + role + " identifier must match " + SQL_IDENTIFIER.pattern());
        }
        return identifier;
    }

    private static void configure(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new KnowledgeStoreException("SQLite snapshot business content store is closed");
        }
    }
}
