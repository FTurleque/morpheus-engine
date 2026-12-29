package com.morpheus.cli;

import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An archived change that leaves the window the budget reads, then comes back into it, is the same change: its identity
 * binding outlives the publication that left it out, on a real database reopened at each step.
 */
class ArchivedChangeKeepsItsIdentityOutsideTheWindowTest {
    @TempDir
    Path temp;

    @Test
    void aChangeThatLeavesTheWindowAndComesBackKeepsTheIdentityItsFirstPublicationGaveIt() throws Exception {
        TruncatedArchiveFixture fixture = new TruncatedArchiveFixture(temp);
        KnowledgeSnapshotId first = synchronize(fixture, 0);
        SnapshotBusinessContent published = content(fixture, first);
        ChangeProposal oldest = oldest(published).orElseThrow();

        fixture.addTheRecentArchivedChanges();
        KnowledgeSnapshotId truncated = synchronize(fixture, TruncatedArchiveFixture.LEFT_OUT);
        assertTrue(oldest(content(fixture, truncated)).isEmpty(), "the oldest change is out of the window");

        fixture.removeTheRecentArchivedChanges();
        KnowledgeSnapshotId last = synchronize(fixture, 0);

        SnapshotBusinessContent back = content(fixture, last);
        assertEquals(oldest.id(), oldest(back).orElseThrow().id());
        assertEquals(decisionsOf(published, oldest), decisionsOf(back, oldest));
        assertEquals(tasksOf(published, oldest), tasksOf(back, oldest));
        SnapshotBusinessContent readAgain = content(fixture, first);
        assertEquals(published, readAgain, "the first snapshot is unchanged");
        assertEquals(1, decisionsOf(readAgain, oldest).size());
        assertEquals(1, tasksOf(readAgain, oldest).size());
    }

    private static List<DesignDecisionId> decisionsOf(SnapshotBusinessContent content, ChangeProposal change) {
        return content.designDecisions().stream()
                .filter(decision -> decision.changeId().equals(change.id())).map(DesignDecision::id).toList();
    }

    private static List<TaskId> tasksOf(SnapshotBusinessContent content, ChangeProposal change) {
        return content.tasks().stream()
                .filter(task -> task.changeId().equals(change.id())).map(ImplementationTask::id).toList();
    }

    private static KnowledgeSnapshotId synchronize(TruncatedArchiveFixture fixture, int leftOut) {
        String receipt = fixture.answered("sync", "--project", fixture.projectId());
        assertEquals("true", TruncatedArchiveFixture.value(receipt, "published"), receipt);
        assertEquals(Integer.toString(leftOut),
                TruncatedArchiveFixture.value(receipt, "archivedChangesLeftOut"), receipt);
        return KnowledgeSnapshotId.parse(TruncatedArchiveFixture.value(receipt, "snapshotId"));
    }

    private static SnapshotBusinessContent content(TruncatedArchiveFixture fixture, KnowledgeSnapshotId snapshotId) {
        try (var store = new SqliteSnapshotBusinessContentStore(fixture.database())) {
            return store.findSnapshotContent(snapshotId).orElseThrow();
        }
    }

    private static Optional<ChangeProposal> oldest(SnapshotBusinessContent content) {
        return content.changes().stream()
                .filter(change -> change.key().equals(Optional.of(TruncatedArchiveFixture.OLDEST))).findFirst();
    }
}
