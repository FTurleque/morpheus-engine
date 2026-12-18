package com.morpheus.store.sqlite.adapter;

import com.morpheus.application.composition.CompositionCandidate;
import com.morpheus.application.composition.CompositionConflict;
import com.morpheus.application.composition.CompositionEntityType;
import com.morpheus.application.composition.CompositionProviderState;
import com.morpheus.application.composition.CompositionResolution;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Composition state: what a snapshot keeps of the providers that took part and of the conflicts they raised.
 *
 * <p>The state is replaced as a whole by each save, so the ways it can be wrong are a conflict that survives its
 * replacement, a candidate that loses its order or its empty value, and a state read for the wrong snapshot. Each is asserted against a real database read back through a second store on the same file.</p>
 */
class SqliteCompositionStatePersistenceTest {
    private static final Instant OBSERVED = Instant.parse("2026-11-17T09:00:00Z");
    private static final ProviderId OPENSPEC = new ProviderId("openspec");
    private static final ProviderId MARKDOWN = new ProviderId("markdown");

    @TempDir
    Path tempDir;

    @Test
    void theProvidersAndTheConflictsOfASnapshotAreReadBackInTheirOrderAfterAReopen() {
        Path database = tempDir.resolve("composition.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        CompositionConflict precedence = new CompositionConflict(
                CompositionEntityType.REQUIREMENT, "REQ-1", "title",
                List.of(candidate(MARKDOWN, 10, "Login", "docs/a.md", "ev-b"),
                        candidate(OPENSPEC, 20, "Sign in", "specs/a.md", "ev-a")),
                CompositionResolution.PRECEDENCE_RECORDED, Optional.of(OPENSPEC), "openspec ranks first");
        CompositionConflict unresolved = new CompositionConflict(
                CompositionEntityType.TASK, "TASK-1", "description",
                List.of(candidate(OPENSPEC, 20, "", "specs/t.md", "ev-c"),
                        candidate(MARKDOWN, 20, "Write it", "docs/t.md", "ev-d")),
                CompositionResolution.UNRESOLVED, Optional.empty(), "equal priority disagree");
        CompositionSnapshotState state = new CompositionSnapshotState(
                snapshotId, OPENSPEC,
                List.of(new CompositionProviderState(MARKDOWN, 10, false, true, 2),
                        new CompositionProviderState(OPENSPEC, 20, true, true, 0)),
                List.of(unresolved, precedence));

        try (SqliteCompositionStateStore store = new SqliteCompositionStateStore(database)) {
            store.save(state);
        }

        try (SqliteCompositionStateStore reopened = new SqliteCompositionStateStore(database)) {
            CompositionSnapshotState read = reopened.find(snapshotId).orElseThrow();
            assertEquals(state, read);
            assertEquals(List.of(OPENSPEC, MARKDOWN),
                    read.providers().stream().map(CompositionProviderState::providerId).toList(),
                    "providers by priority, highest first");
            assertEquals(List.of(CompositionEntityType.REQUIREMENT, CompositionEntityType.TASK),
                    read.conflicts().stream().map(CompositionConflict::entityType).toList());
            CompositionConflict readUnresolved = read.conflicts().get(1);
            assertEquals(Optional.empty(), readUnresolved.selectedProviderId());
            assertEquals("", readUnresolved.candidates().stream()
                    .filter(item -> item.providerId().equals(OPENSPEC)).findFirst().orElseThrow().value(),
                    "an observed absence is kept as an empty value");
            assertEquals(Optional.of(OPENSPEC), read.conflicts().getFirst().selectedProviderId());
            assertEquals(2, read.providers().get(1).diagnosticCount());
            assertTrue(read.providers().getFirst().required());
        }
    }

    @Test
    void savingAgainReplacesTheWholeStateAndLeavesNoConflictOfTheFirstSave() {
        Path database = tempDir.resolve("replace.db");
        KnowledgeSnapshotId snapshotId = snapshot(database);
        CompositionSnapshotState first = new CompositionSnapshotState(
                snapshotId, OPENSPEC,
                List.of(new CompositionProviderState(OPENSPEC, 20, true, true, 0),
                        new CompositionProviderState(MARKDOWN, 10, false, false, 1)),
                List.of(new CompositionConflict(
                        CompositionEntityType.REQUIREMENT, "REQ-1", "title",
                        List.of(candidate(OPENSPEC, 20, "A", "specs/a.md", "ev-1"),
                                candidate(MARKDOWN, 10, "B", "docs/a.md", "ev-2")),
                        CompositionResolution.PRECEDENCE_RECORDED, Optional.of(OPENSPEC), "first")));
        CompositionSnapshotState second = new CompositionSnapshotState(
                snapshotId, MARKDOWN,
                List.of(new CompositionProviderState(MARKDOWN, 10, true, true, 0)),
                List.of());

        try (SqliteCompositionStateStore store = new SqliteCompositionStateStore(database)) {
            store.save(first);
            store.save(second);

            CompositionSnapshotState read = store.find(snapshotId).orElseThrow();
            assertEquals(second, read);
            assertEquals(List.of(), read.conflicts(), "the conflict of the first save is gone with its candidates");
            assertEquals(1, read.providers().size());
        }
    }

    @Test
    void theStateOfOneSnapshotIsNotTheStateOfAnother() {
        Path database = tempDir.resolve("scoped.db");
        KnowledgeSnapshotId withState = snapshot(database);
        KnowledgeSnapshotId withoutState = snapshot(database);

        try (SqliteCompositionStateStore store = new SqliteCompositionStateStore(database)) {
            store.save(new CompositionSnapshotState(
                    withState, OPENSPEC, List.of(new CompositionProviderState(OPENSPEC, 20, true, true, 0)), List.of()));

            assertTrue(store.find(withState).isPresent());
            assertEquals(Optional.empty(), store.find(withoutState));
            assertEquals(Optional.empty(), store.find(KnowledgeSnapshotId.generate()));
        }
    }

    @Test
    void aStateForAnUnknownSnapshotIsRefusedByNameAndWritesNothing() throws SQLException {
        Path database = tempDir.resolve("unknown.db");
        KnowledgeSnapshotId known = snapshot(database);
        KnowledgeSnapshotId unknown = KnowledgeSnapshotId.generate();
        CompositionSnapshotState kept = conflicted(known);

        try (SqliteCompositionStateStore store = new SqliteCompositionStateStore(database)) {
            store.save(kept);

            KnowledgeStoreException refused = assertThrows(
                    KnowledgeStoreException.class, () -> store.save(conflicted(unknown)));

            assertEquals("snapshot not found for composition state: " + unknown, refused.getMessage());
            assertEquals(Optional.empty(), store.find(unknown));
            assertEquals(Optional.of(kept), store.find(known));
        }
        assertEquals(List.of(1, 2, 1, 2), compositionRowCounts(database), "only the rows of the known snapshot");
    }

    @Test
    void deletingASnapshotRemovesItsWholeCompositionStateAndNoOther() throws SQLException {
        Path database = tempDir.resolve("cascade.db");
        KnowledgeSnapshotId deleted = snapshot(database);
        KnowledgeSnapshotId kept = snapshot(database);
        try (SqliteCompositionStateStore store = new SqliteCompositionStateStore(database)) {
            store.save(conflicted(deleted));
            store.save(conflicted(kept));
        }

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath())) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM knowledge_snapshots WHERE id = ?")) {
                delete.setString(1, deleted.toString());
                assertEquals(1, delete.executeUpdate());
            }
        }

        assertEquals(List.of(1, 2, 1, 2), compositionRowCounts(database), "only the rows of the kept snapshot");
        try (SqliteCompositionStateStore store = new SqliteCompositionStateStore(database)) {
            assertEquals(Optional.of(conflicted(kept)), store.find(kept));
        }
    }

    @Test
    void aNullArgumentIsRefusedByItsNameAndAClosedStoreByItsState() {
        SqliteCompositionStateStore store = new SqliteCompositionStateStore(tempDir.resolve("null.db"));

        assertEquals("state", assertThrows(NullPointerException.class, () -> store.save(null)).getMessage());
        assertEquals("snapshotId", assertThrows(NullPointerException.class, () -> store.find(null)).getMessage());

        store.close();
        store.close();
        assertEquals("SQLite composition state store is closed", assertThrows(
                KnowledgeStoreException.class, () -> store.find(KnowledgeSnapshotId.generate())).getMessage());
    }

    /** One state with two providers and one conflict of two candidates: rows in each of the four tables. */
    private static CompositionSnapshotState conflicted(KnowledgeSnapshotId snapshotId) {
        return new CompositionSnapshotState(
                snapshotId, OPENSPEC,
                List.of(new CompositionProviderState(OPENSPEC, 20, true, true, 0),
                        new CompositionProviderState(MARKDOWN, 10, false, true, 0)),
                List.of(new CompositionConflict(
                        CompositionEntityType.REQUIREMENT, "REQ-1", "title",
                        List.of(candidate(OPENSPEC, 20, "A", "specs/a.md", "ev-1"),
                                candidate(MARKDOWN, 10, "B", "docs/a.md", "ev-2")),
                        CompositionResolution.PRECEDENCE_RECORDED, Optional.of(OPENSPEC), "openspec ranks first")));
    }

    /** Rows of the state, provider, conflict and candidate tables, in that order. */
    private static List<Integer> compositionRowCounts(Path database) throws SQLException {
        List<Integer> counts = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            for (String table : List.of("composition_snapshot_state", "composition_provider_state",
                    "composition_conflict", "composition_conflict_candidate")) {
                try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    rows.next();
                    counts.add(rows.getInt(1));
                }
            }
        }
        return counts;
    }

    private static CompositionCandidate candidate(
            ProviderId provider, int priority, String value, String source, String evidence) {
        return new CompositionCandidate(provider, priority, value, source, evidence);
    }

    private KnowledgeSnapshotId snapshot(Path database) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        try (SqliteSpecificationKnowledgeStore store = new SqliteSpecificationKnowledgeStore(database)) {
            store.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
            store.putSnapshot(new KnowledgeSnapshotMetadata(
                    snapshotId, projectId, Optional.empty(), KnowledgeSnapshotState.BUILDING,
                    Optional.of("revision"), OBSERVED));
        }
        return snapshotId;
    }
}
