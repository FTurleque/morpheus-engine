package com.morpheus.application.sync;

import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The rules a successful synchronization obeys whatever the storage: both stores ask the types. */
class SyncPersistenceInvariantsTest {
    private static final Instant ATTEMPTED = Instant.parse("2026-10-28T10:00:00Z");
    private static final Instant COMPLETED = Instant.parse("2026-10-28T10:00:05Z");

    @Test
    void aCompletionBeforeItsAttemptIsRefused() {
        assertDoesNotThrow(() -> ProjectSyncState.requireCompletionBounds(ATTEMPTED, ATTEMPTED, Optional.empty()));
        assertDoesNotThrow(() -> ProjectSyncState.requireCompletionBounds(ATTEMPTED, COMPLETED, Optional.empty()));
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> ProjectSyncState.requireCompletionBounds(COMPLETED, ATTEMPTED, Optional.empty()));

        assertEquals("completedAt must not be before attemptedAt", refusal.getMessage());
    }

    @Test
    void anObservedChangeAfterTheCompletionIsRefused() {
        assertDoesNotThrow(() -> ProjectSyncState.requireCompletionBounds(
                ATTEMPTED, COMPLETED, Optional.of(COMPLETED)));
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> ProjectSyncState.requireCompletionBounds(ATTEMPTED, COMPLETED, Optional.of(COMPLETED.plusSeconds(1))));

        assertEquals("lastObservedChangeAt must not be after completedAt", refusal.getMessage());
    }

    @Test
    void theCompletionIsCheckedBeforeTheObservedChange() {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> ProjectSyncState.requireCompletionBounds(COMPLETED, ATTEMPTED, Optional.of(COMPLETED)));

        assertEquals("completedAt must not be before attemptedAt", refusal.getMessage());
    }

    @Test
    void anArchiveOfAnotherProjectIsRefused() {
        ProjectSpecificationId project = ProjectSpecificationId.generate();
        SourceArchiveRecord archive = new SourceArchiveRecord(
                project,
                new SourceInventory.Entry(new SourcePath("spec/a.md"), new SourceFingerprint("1".repeat(64)), 1),
                COMPLETED,
                SourceArchiveRecord.ArchiveReason.DELETED,
                Optional.empty(),
                Optional.empty());

        assertDoesNotThrow(() -> archive.requireOwnedBy(project));
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> archive.requireOwnedBy(ProjectSpecificationId.generate()));

        assertEquals("archive belongs to another project", refusal.getMessage());
    }
}
