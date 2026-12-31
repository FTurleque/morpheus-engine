package com.morpheus.application.sync;

import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SyncFreshnessPublicViewTest {
    private static final ProjectSpecificationId PROJECT = ProjectSpecificationId.generate();
    private static final Instant SYNCHRONIZED = Instant.parse("2026-12-30T08:00:00Z");
    private static final Instant OBSERVED = Instant.parse("2026-12-30T08:00:30Z");
    private static final List<String> KEYS = List.of("projectId", "state", "lastSuccessfulSyncAt", "ageSeconds",
            "lastObservedChangeAt", "sourceRevision", "lastSuccessfulMode", "pendingFullRebuildReason",
            "currentSourceCount");

    @Test
    void everyKnownValueIsWritten() {
        Map<String, Object> view = SyncFreshnessPublicView.of(new SyncFreshness(PROJECT,
                SyncFreshness.State.REBUILD_REQUIRED, SYNCHRONIZED.plusSeconds(90), Duration.ofMinutes(5),
                Optional.of(Duration.ofSeconds(90)), Optional.of(SYNCHRONIZED), Optional.of(OBSERVED), Optional.of("rev-1"),
                Optional.of(SyncPlan.SyncMode.INCREMENTAL), Optional.of(SyncPlan.FullRebuildReason.SCAN_INCOMPLETE), 7));

        assertEquals(KEYS, List.copyOf(view.keySet()));
        assertEquals(List.of(PROJECT.toString(), "REBUILD_REQUIRED", SYNCHRONIZED.toString(), "90", OBSERVED.toString(),
                "rev-1", "INCREMENTAL", "SCAN_INCOMPLETE", 7), List.copyOf(view.values()));
    }

    @Test
    void whatNoSynchronizationEstablishedIsUnknownAndNoRebuildIsPending() {
        Map<String, Object> view = SyncFreshnessPublicView.of(new SyncFreshness(PROJECT, SyncFreshness.State.UNKNOWN,
                SYNCHRONIZED, Duration.ofMinutes(5), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), 0));

        assertEquals(KEYS, List.copyOf(view.keySet()));
        assertEquals(List.of(PROJECT.toString(), "UNKNOWN", "unknown", "unknown", "unknown", "unknown", "unknown", "none", 0),
                List.copyOf(view.values()));
    }
}
