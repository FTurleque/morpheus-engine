package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.store.FiledRequirementWriting;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteRequirementHistoryPersistenceTest {
    private static final Instant NOW = Instant.parse("2026-12-30T12:00:00Z");
    private static final ProviderId PROVIDER = new ProviderId("openspec");
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/specs/auth/spec.md");

    @TempDir
    Path directory;

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
    private final SpecificationVersionId versionId = SpecificationVersionId.generate();
    private final RequirementId requirement = RequirementId.generate();
    private final RequirementId former = RequirementId.generate();

    @Test
    void theHistoryOfASnapshotIsReadBackWholeAndByRequirementAfterReopening() {
        Path database = directory.resolve("history.db");
        SnapshotBusinessContent content = content();
        store(database, content);

        try (var reopened = new SqliteSnapshotBusinessContentStore(database)) {
            assertEquals(content, reopened.findSnapshotContent(snapshotId).orElseThrow());
            assertEquals(content.withoutArchivedChanges(), reopened.findUnarchivedContent(snapshotId).orElseThrow());
            ChangeProposal change = content.changes().getFirst();
            assertEquals(
                    content.requirementHistory().writings().stream()
                            .filter(writing -> writing.requirementId().equals(requirement))
                            .map(writing -> FiledRequirementWriting.of(writing, change))
                            .toList(),
                    reopened.requirementWritings(snapshotId, requirement));
            assertEquals(List.of(), reopened.requirementWritings(snapshotId, RequirementId.generate()));
            assertEquals(List.of(), reopened.requirementWritings(KnowledgeSnapshotId.generate(), requirement));
            assertEquals(Optional.of(RequirementHistoryCoverage.PARTIAL),
                    reopened.findRequirementHistoryCoverage(snapshotId, PROVIDER));
            assertEquals(Optional.empty(),
                    reopened.findRequirementHistoryCoverage(snapshotId, new ProviderId("structured-markdown")));
        }
    }

    @Test
    void theWritingsOfARequirementAreSearchedByTheirIndex() throws SQLException {
        Path database = directory.resolve("plan.db");
        store(database, content());

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.prepareStatement(
                     "EXPLAIN QUERY PLAN " + SqliteSnapshotBusinessContentReader.WRITINGS_OF_A_REQUIREMENT)) {
            statement.setString(1, "snapshot");
            statement.setString(2, "requirement");
            StringBuilder plan = new StringBuilder();
            try (var result = statement.executeQuery()) {
                while (result.next()) {
                    plan.append(result.getString("detail")).append(" | ");
                }
            }
            assertTrue(plan.toString().contains("idx_snapshot_requirement_writings_requirement"), plan.toString());
            assertFalse(plan.toString().contains("SCAN"), plan.toString());
        }
    }

    @Test
    void theSchemaRefusesAWritingThatContradictsItsNature() throws SQLException {
        Path database = directory.resolve("constraints.db");
        SnapshotBusinessContent content = content();
        store(database, content);
        String change = content.changes().getFirst().id().toString();

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
            assertEquals("CHECK", refused(connection, change, 10, "APPLIED", null, null));
            assertEquals("CHECK", refused(connection, change, -1, "ADDED", null, null));
            assertEquals("CHECK", refused(connection, change, 11, "ADDED", "former", "Former"));
            assertEquals("CHECK", refused(connection, change, 12, "RENAMED", null, null));
            assertEquals("CHECK", refused(connection, change, 13, "RENAMED", "former", null));
            assertEquals("CHECK", refused(connection, change, 14, "RENAMED", "requirement", "Former"));
            assertEquals("FOREIGNKEY", refused(connection, "unknown-change", 15, "ADDED", null, null));
            try (Statement statement = connection.createStatement()) {
                SQLException coverage = assertThrows(SQLException.class, () -> statement.executeUpdate(
                        "INSERT INTO snapshot_requirement_history_coverage VALUES ('" + snapshotId
                                + "', 'other', 'UNKNOWN')"));
                assertTrue(coverage.getMessage().contains("CHECK"), coverage.getMessage());
            }
        }
    }

    private String refused(
            Connection connection, String change, int ordinal, String kind, String previousId, String previousTitle) {
        SQLException refusal = assertThrows(SQLException.class, () -> {
            try (var statement = connection.prepareStatement(
                    "INSERT INTO snapshot_requirement_writings VALUES (?, ?, ?, ?, 'requirement', ?, ?, 'T', 'file', 'f')")) {
                statement.setString(1, snapshotId.toString());
                statement.setString(2, change);
                statement.setInt(3, ordinal);
                statement.setString(4, kind);
                statement.setString(5, previousId);
                statement.setString(6, previousTitle);
                statement.executeUpdate();
            }
        });
        return refusal.getMessage().contains("FOREIGN KEY") ? "FOREIGNKEY"
                : refusal.getMessage().contains("CHECK") ? "CHECK" : refusal.getMessage();
    }

    private SnapshotBusinessContent content() {
        Evidence evidence = new Evidence(EvidenceId.generate(), SOURCE, Optional.empty(), Optional.empty());
        ChangeProposal archived = new ChangeProposal(
                ChangeId.generate(), projectId, Optional.of("2026-01-01-a"), "Archived", "Intent", List.of(), List.of(),
                List.of(), ChangeSourceFiling.archived(Optional.of(LocalDate.of(2026, 1, 1))),
                new Provenance(PROVIDER, Optional.empty(), SOURCE, Optional.of("change:a"), Optional.empty(),
                        evidence.id()));
        RequirementHistory history = new RequirementHistory(
                List.of(
                        new RequirementWriting(archived.id(), 0, RequirementWritingKind.ADDED, former,
                                Optional.empty(), Optional.empty(), "Former", SOURCE),
                        new RequirementWriting(archived.id(), 1, RequirementWritingKind.RENAMED, requirement,
                                Optional.of(former), Optional.of("Former"), "Title", SOURCE),
                        new RequirementWriting(archived.id(), 2, RequirementWritingKind.MODIFIED, requirement,
                                Optional.empty(), Optional.empty(), "Title", SOURCE)),
                Map.of(PROVIDER, RequirementHistoryCoverage.PARTIAL));
        return new SnapshotBusinessContent(snapshotId, versionId, List.of(), List.of(), List.of(archived), List.of(),
                List.of(), List.of(), List.of(), List.of(evidence), 1, history);
    }

    private void store(Path database, SnapshotBusinessContent content) {
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var store = new SqliteSnapshotBusinessContentStore(database)) {
            snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), PROVIDER));
            snapshots.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.READY, Optional.empty(), NOW));
            versions.putSpecificationVersion(new SpecificationVersion(
                    versionId, projectId, Optional.of(1L), Optional.empty(), Optional.empty(), NOW, Optional.empty()));
            versions.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(snapshotId, versionId));
            store.putSnapshotContent(content);
        }
    }
}
