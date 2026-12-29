package com.morpheus.application.store;

import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Objects;

/**
 * What a refusal, or the reason of an unknown fact, says of a change its snapshot does not hold. When the publication
 * left archived changes out, the change may be one of them, so the text says how many are missing instead of passing the
 * history for complete.
 */
public final class AbsentChange {
    private AbsentChange() {
    }

    /** {@code notFound} as it is, or followed by the count of the archived changes {@code snapshotId} lacks. */
    public static String refusal(
            String notFound, SnapshotBusinessContentStore contentStore, KnowledgeSnapshotId snapshotId) {
        return refusal(notFound, contentStore.findArchivedChangesLeftOut(snapshotId));
    }

    /** The same sentence for a caller that has already read the count with the content of the snapshot. */
    public static String refusal(String notFound, int archivedChangesLeftOut) {
        Objects.requireNonNull(notFound, "notFound");
        return archivedChangesLeftOut == 0
                ? notFound
                : notFound + "; archived changes left out of this snapshot: " + archivedChangesLeftOut;
    }
}
