package com.morpheus.application.store;

import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Objects;

/**
 * What a refusal says of a change its snapshot does not hold. When the publication left archived changes out, the
 * change may be one of them, so the refusal says how many are missing instead of passing the history for complete.
 */
public final class AbsentChange {
    private AbsentChange() {
    }

    /** {@code notFound} as it is, or followed by the count of the archived changes {@code snapshotId} lacks. */
    public static String refusal(
            String notFound, SnapshotBusinessContentStore contentStore, KnowledgeSnapshotId snapshotId) {
        Objects.requireNonNull(notFound, "notFound");
        int leftOut = contentStore.findArchivedChangesLeftOut(snapshotId);
        return leftOut == 0 ? notFound : notFound + "; archived changes left out of this snapshot: " + leftOut;
    }
}
