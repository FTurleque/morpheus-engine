package com.morpheus.application.query;

import com.morpheus.application.store.FiledRequirementWriting;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The writings the archive declares for one current requirement, one page at a time, and the change it comes from when
 * the whole history says so. The origin is judged on the whole history, never on the page.
 */
public record RequirementHistoryResult(
        KnowledgeSnapshotId snapshotId,
        RequirementId requirementId,
        String title,
        Origin origin,
        int archivedChangesLeftOut,
        PageRequest pageRequest,
        int totalMatches,
        boolean hasMore,
        List<Entry> items) {

    /** Why a history does not say where its requirement comes from, in the order the reasons are tried. */
    public enum UnknownOriginReason {
        HISTORY_NOT_READ,
        HISTORY_PARTIALLY_READ,
        RENAMING_DEPTH_REACHED,
        NO_WRITING_FOUND,
        ADDITION_NOT_FOUND,
        SEVERAL_ADDITIONS,
        ADDITION_NOT_FIRST
    }

    /** Either the writing that added the requirement, or why none can be named: exactly one of the two. */
    public record Origin(Optional<FiledRequirementWriting> addition, Optional<UnknownOriginReason> reason) {
        public Origin {
            Objects.requireNonNull(addition, "addition");
            Objects.requireNonNull(reason, "reason");
            if (addition.isPresent() == reason.isPresent()) {
                throw new IllegalArgumentException("an origin is either an addition or the reason it is unknown");
            }
        }
    }

    /** One writing, and whether its change stands alone on its date among those of the history. */
    public record Entry(FiledRequirementWriting filed, boolean positionKnown) {
        public Entry {
            Objects.requireNonNull(filed, "filed");
        }
    }

    public RequirementHistoryResult {
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(requirementId, "requirementId");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(pageRequest, "pageRequest");
        items = List.copyOf(items);
    }
}
