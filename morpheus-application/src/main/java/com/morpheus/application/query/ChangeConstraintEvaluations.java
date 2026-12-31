package com.morpheus.application.query;

import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.domain.constraint.ConstraintEvaluation;

import java.util.Objects;

/**
 * A page of the constraint evaluations of one change, with where the change stands in the snapshot of the page: an
 * empty page says that the change has no constraint only when it is {@link NamedChangeStanding#UNARCHIVED}. An absent
 * change may be one of the archived changes the publication left out, so their count comes with it.
 */
public record ChangeConstraintEvaluations(
        NamedChangeStanding change, int archivedChangesLeftOut, SnapshotPage<ConstraintEvaluation> page) {
    public ChangeConstraintEvaluations {
        Objects.requireNonNull(change, "change");
        Objects.requireNonNull(page, "page");
        if (change != NamedChangeStanding.UNARCHIVED && page.totalMatches() > 0) {
            throw new IllegalArgumentException("only an unarchived change has constraint evaluations, not one that is " + change);
        }
    }
}
