package com.morpheus.architecture;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.SourceArchiveRecord;
import com.morpheus.application.sync.SourceFingerprint;
import com.morpheus.application.sync.SourceInventory;
import com.morpheus.application.sync.SourcePath;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.application.sync.SyncStateStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.memory.MemorySyncStateStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSyncStateStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A synchronization commit that breaks a rule independent of the storage is refused the same way by both stores,
 * with the same exception type and the same message: the rule is written once, on the types that carry the data.
 *
 * <p>A message is compared, not only a type: asserted by type alone, a refusal passes for any other refusal of the
 * same type, which is how two copies of a rule drift apart.</p>
 */
class SyncStatePersistenceParityTest {
    private static final Instant ATTEMPTED = Instant.parse("2026-09-03T10:00:00Z");
    private static final Instant COMPLETED = Instant.parse("2026-09-03T10:00:05Z");

    @TempDir
    Path tempDir;

    @Test
    void aCompletionBeforeItsAttemptIsRefusedWithTheSameMessageByBothStores() {
        assertBothRefuse("completed-before-attempt", "completedAt must not be before attemptedAt",
                (target) -> commit(target, ATTEMPTED.plusSeconds(10), ATTEMPTED, Optional.empty(), List.of()));
    }

    @Test
    void anObservedChangeAfterTheCompletionIsRefusedWithTheSameMessageByBothStores() {
        assertBothRefuse("change-after-completion", "lastObservedChangeAt must not be after completedAt",
                (target) -> commit(target, ATTEMPTED, COMPLETED, Optional.of(COMPLETED.plusSeconds(1)), List.of()));
    }

    @Test
    void anArchiveOfAnotherProjectIsRefusedWithTheSameMessageByBothStores() {
        assertBothRefuse("foreign-archive", "archive belongs to another project", (target) -> {
            SourceArchiveRecord foreign = new SourceArchiveRecord(
                    ProjectSpecificationId.generate(), entry("spec/gone.md"), COMPLETED,
                    SourceArchiveRecord.ArchiveReason.DELETED, Optional.empty(), Optional.empty());
            commit(target, ATTEMPTED, COMPLETED, Optional.empty(), List.of(foreign));
        });
    }

    private void assertBothRefuse(String name, String message, Consumer<Commit> attempt) {
        ProjectSpecificationId project = ProjectSpecificationId.generate();
        ProjectStoreEntry entry = new ProjectStoreEntry(project, SourceLocator.file("workspace"), new ProviderId("openspec"));
        MemorySpecificationKnowledgeStore knowledge = new MemorySpecificationKnowledgeStore();
        knowledge.putProject(entry);
        String memory = refusal(new MemorySyncStateStore(knowledge), project, attempt);
        Path database = tempDir.resolve(name + ".db");
        try (SqliteSpecificationKnowledgeStore projects = new SqliteSpecificationKnowledgeStore(database)) {
            projects.putProject(entry);
        }
        String sqlite;
        try (SqliteSyncStateStore store = new SqliteSyncStateStore(database)) {
            sqlite = refusal(store, project, attempt);
        }

        assertEquals(message, memory, "the memory store must give the refusal of the rule");
        assertEquals(message, sqlite, "the SQLite store must give the refusal of the rule");
    }

    private static String refusal(SyncStateStore store, ProjectSpecificationId project, Consumer<Commit> attempt) {
        return assertThrows(IllegalArgumentException.class, () -> attempt.accept(new Commit(store, project)))
                .getMessage();
    }

    private static void commit(
            Commit target, Instant attemptedAt, Instant completedAt, Optional<Instant> observedChange,
            List<SourceArchiveRecord> archives) {
        SourceInventory inventory = new SourceInventory(
                target.project(), Optional.of("revision-1"), ATTEMPTED, List.of(entry("spec/a.md")));
        target.store().commitSuccessfulSync(
                inventory, 0L, SyncPlan.SyncMode.FULL_REBUILD, attemptedAt, completedAt, observedChange, archives);
    }

    private static SourceInventory.Entry entry(String path) {
        byte[] bytes = path.getBytes(StandardCharsets.UTF_8);
        return new SourceInventory.Entry(new SourcePath(path), new SourceFingerprint(TextDigest.sha256(path)), bytes.length);
    }

    private record Commit(SyncStateStore store, ProjectSpecificationId project) {
    }
}
