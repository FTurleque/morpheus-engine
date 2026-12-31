package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;

/**
 * The request names a change the snapshot holds as archived, for a read that assesses current work only. The change
 * exists, so this is a refusal of state and not an absent entity.
 */
public final class ArchivedChangeException extends KnowledgeStoreException {
    ArchivedChangeException(ChangeId changeId) {
        super("change is archived: " + changeId + "; only changes in progress are assessed");
    }
}
