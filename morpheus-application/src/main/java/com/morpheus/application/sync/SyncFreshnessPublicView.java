package com.morpheus.application.sync;

import com.morpheus.application.foundation.PayloadMap;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * The freshness of a project as HTTP and MCP answer it. What no synchronization has established is written
 * {@code unknown}; the absence of a pending rebuild is known, and written {@code none}.
 */
public final class SyncFreshnessPublicView {
    private static final String UNKNOWN = "unknown";

    private SyncFreshnessPublicView() {
    }

    public static Map<String, Object> of(SyncFreshness freshness) {
        return PayloadMap.of(
                "projectId", freshness.projectId().toString(),
                "state", freshness.state().name(),
                "lastSuccessfulSyncAt", freshness.lastSuccessfulSyncAt().map(Instant::toString).orElse(UNKNOWN),
                "ageSeconds", freshness.ageSinceSuccessfulSync().map(Duration::toSeconds).map(Object::toString).orElse(UNKNOWN),
                "lastObservedChangeAt", freshness.lastObservedChangeAt().map(Instant::toString).orElse(UNKNOWN),
                "sourceRevision", freshness.sourceRevision().orElse(UNKNOWN),
                "lastSuccessfulMode", freshness.lastSuccessfulMode().map(Enum::name).orElse(UNKNOWN),
                "pendingFullRebuildReason", freshness.pendingFullRebuildReason().map(Enum::name).orElse("none"),
                "currentSourceCount", freshness.currentSourceCount());
    }
}
