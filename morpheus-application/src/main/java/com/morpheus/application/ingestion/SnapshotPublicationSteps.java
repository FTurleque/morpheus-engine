package com.morpheus.application.ingestion;

import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * What a caller adds to a publication, which knows neither what the steps do nor why.
 *
 * <p>{@code beforeValidation} receives the candidate while it is BUILDING, its content and links stored: a failure
 * leaves it FAILED. {@code beforeActivation} runs last, on a candidate that is READY: a failure leaves it READY, never
 * activated. Either failure reaches the caller and leaves the ACTIVE snapshot in place.</p>
 */
public record SnapshotPublicationSteps(Consumer<KnowledgeSnapshotId> beforeValidation, Runnable beforeActivation) {

    public SnapshotPublicationSteps {
        Objects.requireNonNull(beforeValidation, "beforeValidation");
        Objects.requireNonNull(beforeActivation, "beforeActivation");
    }

    public static SnapshotPublicationSteps none() {
        return new SnapshotPublicationSteps(candidate -> { }, () -> { });
    }

    public static SnapshotPublicationSteps beforeValidation(Consumer<KnowledgeSnapshotId> step) {
        return new SnapshotPublicationSteps(step, () -> { });
    }

    public static SnapshotPublicationSteps beforeActivation(Runnable step) {
        return new SnapshotPublicationSteps(candidate -> { }, step);
    }
}
