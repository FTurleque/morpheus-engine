package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;

import java.util.Objects;
import java.util.Optional;

/**
 * Where the change a caller names stands in one published snapshot. It says how the source files the change, never its
 * lifecycle or temporal state.
 */
public enum NamedChangeStanding {
    /** The snapshot holds the change and its source does not archive it: what it lacks is an observed fact. */
    UNARCHIVED,
    /** The snapshot holds the change and its source archives it: nothing follows about current work. */
    ARCHIVED,
    /** The snapshot does not hold the change: nothing was observed of it. */
    ABSENT;

    /**
     * The standing of the change in the snapshot whose unarchived content the caller has read. That content answers for
     * the changes it holds; the store is asked, of the same snapshot, only for one it lacks. A store that then calls the
     * change unarchived contradicts the content it gave, and is refused.
     */
    public static NamedChangeStanding of(
            ChangeId changeId, SnapshotBusinessContent unarchived, SnapshotBusinessContentStore contentStore) {
        Objects.requireNonNull(contentStore, "contentStore");
        Optional<NamedChangeStanding> held = heldBy(unarchived, changeId);
        if (held.isPresent()) {
            return held.orElseThrow();
        }
        NamedChangeStanding standing = contentStore.standingOf(unarchived.snapshotId(), changeId);
        if (standing == UNARCHIVED) {
            throw new KnowledgeStoreException("snapshot " + unarchived.snapshotId() + " holds change " + changeId
                    + " as current work, but the content read from it lacks that change");
        }
        return standing;
    }

    /**
     * Refuses the change unless it is current work, for a caller that assesses nothing else. The count, read with the
     * content of the snapshot, completes the refusal of an absent change, which may be one of those left out.
     *
     * @throws ArchivedChangeException        when the snapshot holds the change as archived
     * @throws ProjectEntityNotFoundException when the snapshot does not hold the change
     */
    public void requireUnarchived(ChangeId changeId, int archivedChangesLeftOut) {
        Objects.requireNonNull(changeId, "changeId");
        Optional<RuntimeException> refusal = switch (this) {
            case UNARCHIVED -> Optional.empty();
            case ARCHIVED -> Optional.of(new ArchivedChangeException(changeId));
            case ABSENT -> Optional.of(ProjectEntityNotFoundException.change(changeId, archivedChangesLeftOut));
        };
        refusal.ifPresent(refused -> {
            throw refused;
        });
    }

    /** What a content says of the change by itself: empty when it lacks the change, which only the whole content makes absent. */
    public static Optional<NamedChangeStanding> heldBy(SnapshotBusinessContent content, ChangeId changeId) {
        Objects.requireNonNull(changeId, "changeId");
        return content.changes().stream()
                .filter(change -> change.id().equals(changeId))
                .findFirst()
                .map(change -> change.filing().archived() ? ARCHIVED : UNARCHIVED);
    }
}
