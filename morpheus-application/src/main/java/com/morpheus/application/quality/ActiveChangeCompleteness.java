package com.morpheus.application.quality;

import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Objects;

/** The completeness of one change, with the snapshot it was assessed on: the one that was ACTIVE when it was read. */
public record ActiveChangeCompleteness(KnowledgeSnapshotId snapshotId, ChangeCompletenessAssessment assessment) {
    public ActiveChangeCompleteness {
        Objects.requireNonNull(snapshotId, "snapshotId");
        Objects.requireNonNull(assessment, "assessment");
    }
}
