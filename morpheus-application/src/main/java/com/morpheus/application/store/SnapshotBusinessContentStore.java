package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Optional;

/** Technology-neutral persistence port for snapshot-owned non-Requirement business content. */
public interface SnapshotBusinessContentStore {
    void putSnapshotContent(SnapshotBusinessContent content);

    /**
     * Everything the snapshot holds, archived changes included: for a read that asks for them or that designates one
     * change. Every other read starts from {@link #findUnarchivedContent}.
     */
    Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId);

    /** The same content without its archived changes and what they carry. */
    default Optional<SnapshotBusinessContent> findUnarchivedContent(KnowledgeSnapshotId snapshotId) {
        return findSnapshotContent(snapshotId).map(SnapshotBusinessContent::withoutArchivedChanges);
    }

    /**
     * How many archived changes the publication of the snapshot left out, zero for a snapshot without business content:
     * the one fact a receipt, a page or a refusal needs, which a store may read without the content.
     */
    default int findArchivedChangesLeftOut(KnowledgeSnapshotId snapshotId) {
        return findSnapshotContent(snapshotId).map(SnapshotBusinessContent::archivedChangesLeftOut).orElse(0);
    }

    /**
     * Where the change stands in the snapshot. A store may answer without reading the content. A snapshot without business
     * content, unknown ones included, is refused, as is a store that cannot be read: neither says that a change is absent.
     */
    default NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
        SnapshotBusinessContent content = findSnapshotContent(snapshotId)
                .orElseThrow(() -> new KnowledgeStoreException(
                        "published snapshot has no business-content projection: " + snapshotId));
        return NamedChangeStanding.heldBy(content, changeId).orElse(NamedChangeStanding.ABSENT);
    }
}
