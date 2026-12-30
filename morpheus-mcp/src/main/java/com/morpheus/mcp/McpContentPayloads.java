package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.query.SnapshotPage;

import java.util.List;

/**
 * The page envelopes the catalogue tools answer with, written once for all of them.
 *
 * <p>A domain type the HTTP adapter also shows is projected by {@code PublicPayloads}, and a result of the application by
 * the {@code *PublicView} beside its type, not here.</p>
 */
final class McpContentPayloads {

    private McpContentPayloads() {
    }

    static Object page(SnapshotPage<?> page, List<?> items) {
        return PagedEnvelope.snapshotPage(page, items);
    }

    /** A page of archived changes, which says how many the snapshot lacks beside how many it holds. */
    static Object archivePage(SnapshotPage<?> page, List<?> items, int archivedChangesLeftOut) {
        return PagedEnvelope.following(
                PayloadMap.of(
                        "snapshotId", page.snapshot().id().toString(),
                        "archivedChangesLeftOut", archivedChangesLeftOut),
                PagedEnvelope.page(page.pageRequest(), page.totalMatches(), page.hasMore(), items));
    }
}
