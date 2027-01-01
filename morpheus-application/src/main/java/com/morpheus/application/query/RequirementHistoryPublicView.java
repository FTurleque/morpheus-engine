package com.morpheus.application.query;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.store.FiledRequirementWriting;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * The history of a requirement as CLI, HTTP and MCP answer it: the identifiers that precede the page, and the items of
 * the page. A value the source does not give is the empty string; a source is the locator relative to the workspace.
 */
public final class RequirementHistoryPublicView {
    private static final String TITLE = "title";
    private RequirementHistoryPublicView() {
    }

    public static Map<String, Object> header(RequirementHistoryResult history) {
        return PayloadMap.of(
                "snapshotId", history.snapshotId().toString(),
                "requirementId", history.requirementId().toString(),
                TITLE, history.title(),
                "origin", origin(history.origin()),
                "archivedChangesLeftOut", history.archivedChangesLeftOut());
    }

    public static List<Map<String, Object>> items(RequirementHistoryResult history) {
        return history.items().stream().map(RequirementHistoryPublicView::item).toList();
    }

    private static Map<String, Object> origin(RequirementHistoryResult.Origin origin) {
        return origin.addition()
                .map(addition -> PayloadMap.of("state", "KNOWN", "change", change(addition)))
                .orElseGet(() -> PayloadMap.of("state", "UNKNOWN", "reason", origin.reason().orElseThrow().name()));
    }

    private static Map<String, Object> item(RequirementHistoryResult.Entry entry) {
        FiledRequirementWriting filed = entry.filed();
        return PayloadMap.of(
                "kind", filed.writing().kind().name(),
                TITLE, filed.writing().title(),
                "previousTitle", filed.writing().previousTitle().orElse(""),
                "source", filed.writing().source().value(),
                "position", entry.positionKnown() ? "KNOWN" : "UNKNOWN",
                "change", change(filed));
    }

    private static Map<String, Object> change(FiledRequirementWriting filed) {
        return PayloadMap.of(
                "id", filed.writing().changeId().toString(),
                "key", filed.changeKey().orElse(""),
                TITLE, filed.changeTitle(),
                "archivedOn", filed.archivedOn().map(LocalDate::toString).orElse(""));
    }
}
