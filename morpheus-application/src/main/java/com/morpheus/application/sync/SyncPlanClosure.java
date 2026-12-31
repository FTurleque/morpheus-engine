package com.morpheus.application.sync;

import java.time.Clock;
import java.util.Objects;
import java.util.function.Supplier;

/** The steps of an open synchronization plan, whichever use case runs them: a step that fails closes the plan. */
final class SyncPlanClosure {
    private final IncrementalSyncService planner;
    private final Clock clock;

    SyncPlanClosure(IncrementalSyncService planner, Clock clock) {
        this.planner = Objects.requireNonNull(planner, "planner");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Runs one step of an open plan; its failure closes the plan in failure and reaches the caller. A plan that cannot
     * be closed does not replace that failure, which carries it as a suppressed one.
     */
    <T> T closingInFailure(SyncPlan plan, Supplier<T> step) {
        try {
            return step.get();
        } catch (RuntimeException failure) {
            try {
                planner.fail(plan, clock.instant());
            } catch (RuntimeException unclosed) {
                failure.addSuppressed(unclosed);
            }
            throw failure;
        }
    }
}
