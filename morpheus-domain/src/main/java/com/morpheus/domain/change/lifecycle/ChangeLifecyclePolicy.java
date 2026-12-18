package com.morpheus.domain.change.lifecycle;

/** Explicit policy for lifecycle revisions; no backward transition is implicit. */
public record ChangeLifecyclePolicy(
        boolean allowBackwardTransitions,
        boolean allowCompletedReopen) {

    public static ChangeLifecyclePolicy forwardOnly() {
        return new ChangeLifecyclePolicy(false, false);
    }
}
