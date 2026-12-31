package com.morpheus.application.query;

import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.Objects;

/**
 * What one change owns in a published snapshot, one page at a time, with where the change stands in that snapshot. The
 * page of an absent change is as empty as that of a change which owns nothing, so the page is not a plain component:
 * {@link #requirePage()} gives it or refuses the absent change, and is what a surface calls.
 */
public final class NamedChangePage<T> {
    private final ChangeId changeId;
    private final NamedChangeStanding standing;
    private final int archivedChangesLeftOut;
    private final SnapshotPage<T> page;

    NamedChangePage(
            ChangeId changeId, NamedChangeStanding standing, int archivedChangesLeftOut, SnapshotPage<T> page) {
        this.changeId = Objects.requireNonNull(changeId, "changeId");
        this.standing = Objects.requireNonNull(standing, "standing");
        this.archivedChangesLeftOut = archivedChangesLeftOut;
        this.page = Objects.requireNonNull(page, "page");
    }

    public KnowledgeSnapshotMetadata snapshot() {
        return page.snapshot();
    }

    public NamedChangeStanding standing() {
        return standing;
    }

    /**
     * The page of a change the snapshot holds, archived or not; it is empty only when the change owns nothing.
     *
     * @throws ProjectEntityNotFoundException when the snapshot does not hold the change
     */
    public SnapshotPage<T> requirePage() {
        if (standing == NamedChangeStanding.ABSENT) {
            throw ProjectEntityNotFoundException.change(changeId, archivedChangesLeftOut);
        }
        return pageWhateverTheStanding();
    }

    /** The page as it was read, for a caller that has looked at {@link #standing()}: it says nothing of an absent change. */
    public SnapshotPage<T> pageWhateverTheStanding() {
        return page;
    }
}
