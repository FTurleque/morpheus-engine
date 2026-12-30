package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The refusal each standing gives a caller that works on current changes only. */
class NamedChangeStandingTest {
    private final ChangeId changeId = ChangeId.generate();

    @Test
    void anUnarchivedChangeIsNotRefused() {
        assertDoesNotThrow(() -> NamedChangeStanding.UNARCHIVED.requireUnarchived(changeId, 2));
    }

    @Test
    void anArchivedChangeIsAStateRefusalWhateverTheSnapshotLacks() {
        KnowledgeStoreException refused = assertThrows(KnowledgeStoreException.class,
                () -> NamedChangeStanding.ARCHIVED.requireUnarchived(changeId, 2));

        assertEquals(ArchivedChangeException.class, refused.getClass());
        assertEquals("change is archived: " + changeId + "; only changes in progress are assessed", refused.getMessage());
    }

    @Test
    void anAbsentChangeIsNotFoundAndTheRefusalSaysWhatTheSnapshotLacks() {
        ProjectEntityNotFoundException complete = assertThrows(ProjectEntityNotFoundException.class,
                () -> NamedChangeStanding.ABSENT.requireUnarchived(changeId, 0));
        ProjectEntityNotFoundException truncated = assertThrows(ProjectEntityNotFoundException.class,
                () -> NamedChangeStanding.ABSENT.requireUnarchived(changeId, 2));

        assertEquals("change not found: " + changeId, complete.getMessage());
        assertEquals("change not found: " + changeId + "; archived changes left out of this snapshot: 2",
                truncated.getMessage());
    }
}
