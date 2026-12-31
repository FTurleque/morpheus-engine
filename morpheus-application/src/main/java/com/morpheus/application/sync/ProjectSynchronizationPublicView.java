package com.morpheus.application.sync;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.ingestion.BoundedDiagnostics;

import java.util.Map;

/**
 * The receipt of a synchronization as the servers relay it: one set of keys for HTTP and for MCP, which differ only in
 * what they may say of a diagnostic. An absent rebuild reason or unattached revision is written
 * {@code none}.
 */
public final class ProjectSynchronizationPublicView {
    private ProjectSynchronizationPublicView() {
    }

    /** For a caller of the same machine: each diagnostic as the read produced it. */
    public static Map<String, Object> local(ProjectSynchronizationReceipt receipt) {
        return view(receipt, BoundedDiagnostics.local(receipt.diagnostics()));
    }

    /** For a caller of another machine: the diagnostics name no location of the server. */
    public static Map<String, Object> remote(ProjectSynchronizationReceipt receipt) {
        return view(receipt, BoundedDiagnostics.remote(receipt.diagnostics()));
    }

    private static Map<String, Object> view(ProjectSynchronizationReceipt receipt, BoundedDiagnostics diagnostics) {
        return PayloadMap.of(
                "projectId", receipt.projectId().toString(),
                "snapshotId", receipt.snapshotId().toString(),
                "mode", receipt.mode().name(),
                "fullRebuildReason", receipt.fullRebuildReason().map(Enum::name).orElse("none"),
                "unattachedRevision", receipt.unattachedRevision().orElse("none"),
                "sourceCount", receipt.sourceCount(),
                "requirementCount", receipt.requirementCount(),
                "traceabilityLinkCount", receipt.traceabilityLinkCount(),
                "archivedChangesLeftOut", receipt.archivedChangesLeftOut(),
                "diagnosticCount", receipt.diagnostics().size(),
                "published", receipt.published(),
                "diagnostics", diagnostics);
    }
}
