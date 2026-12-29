package com.morpheus.application.store;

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
}
