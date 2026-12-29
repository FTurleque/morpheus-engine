package com.morpheus.application.sync;

import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectSynchronizationPublicViewTest {
    private static final ProjectSpecificationId PROJECT = ProjectSpecificationId.generate();
    private static final KnowledgeSnapshotId SNAPSHOT = KnowledgeSnapshotId.generate();
    private static final String SERVER_PATH = "/srv/morpheus/workspace/spec.md";
    private static final Diagnostic LEAKING =
            Diagnostic.warning(DiagnosticCode.INVALID_SOURCE, "cannot read " + SERVER_PATH, Map.of());

    @Test
    void bothViewsHaveTheSameKeysAndOnlyTheLocalOneNamesAServerLocation() {
        ProjectSynchronizationReceipt receipt = new ProjectSynchronizationReceipt(
                PROJECT, SNAPSHOT, SyncPlan.SyncMode.FULL_REBUILD, Optional.of(SyncPlan.FullRebuildReason.values()[0]),
                3, 5, 7, 2, List.of(LEAKING), true);

        Map<String, Object> local = ProjectSynchronizationPublicView.local(receipt);
        Map<String, Object> remote = ProjectSynchronizationPublicView.remote(receipt);

        assertEquals(Set.of("projectId", "snapshotId", "mode", "fullRebuildReason", "sourceCount", "requirementCount",
                "traceabilityLinkCount", "archivedChangesLeftOut", "diagnosticCount", "published", "diagnostics"), local.keySet());
        assertEquals(local.keySet(), remote.keySet());
        assertEquals(List.of(3, 5, 7, 2, 1), List.of(local.get("sourceCount"), local.get("requirementCount"),
                local.get("traceabilityLinkCount"), local.get("archivedChangesLeftOut"), local.get("diagnosticCount")));
        assertEquals(2, remote.get("archivedChangesLeftOut"));
        assertEquals(SyncPlan.FullRebuildReason.values()[0].name(), local.get("fullRebuildReason"));
        assertTrue(((BoundedDiagnostics) local.get("diagnostics")).items().toString().contains(SERVER_PATH));
        assertFalse(((BoundedDiagnostics) remote.get("diagnostics")).items().toString().contains(SERVER_PATH));
    }

    @Test
    void aReceiptThatPublishedNothingSaysThatNoReasonForcedARebuild() {
        Map<String, Object> view = ProjectSynchronizationPublicView.local(new ProjectSynchronizationReceipt(
                PROJECT, SNAPSHOT, SyncPlan.SyncMode.INCREMENTAL, Optional.empty(), 3, 5, 7, 0, List.of(), false));

        assertEquals("none", view.get("fullRebuildReason"));
        assertEquals(false, view.get("published"));
        assertEquals(0, view.get("archivedChangesLeftOut"), "a complete history is said, not left unsaid");
        assertEquals(SNAPSHOT.toString(), view.get("snapshotId"));
    }
}
