package com.morpheus.domain.change.lifecycle;

/** Explicit facts used to validate a change lifecycle transition. */
public record ChangeLifecycleFacts(
        boolean requirementsIdentified,
        boolean criticalConstraintsKnown,
        boolean acceptanceCriteriaDefined,
        boolean designRequired,
        boolean designDecisionsAvailable,
        boolean planPresent,
        boolean knownBlocker,
        boolean blockingAcceptanceCriterionFailed,
        boolean blockingAcceptanceCriterionUnverified) {
}
