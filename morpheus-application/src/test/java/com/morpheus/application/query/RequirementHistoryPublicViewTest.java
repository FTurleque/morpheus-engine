package com.morpheus.application.query;

import com.morpheus.application.query.RequirementHistoryResult.Entry;
import com.morpheus.application.query.RequirementHistoryResult.Origin;
import com.morpheus.application.query.RequirementHistoryResult.UnknownOriginReason;
import com.morpheus.application.store.FiledRequirementWriting;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequirementHistoryPublicViewTest {
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/specs/auth/spec.md");

    private final KnowledgeSnapshotId snapshotId = new KnowledgeSnapshotId(identity(1));
    private final RequirementId requirementId = new RequirementId(identity(2));
    private final ChangeId changeId = new ChangeId(identity(3));

    private final FiledRequirementWriting addition = new FiledRequirementWriting(
            new RequirementWriting(changeId, 0, RequirementWritingKind.ADDED, requirementId,
                    Optional.empty(), Optional.empty(), "Added", SOURCE),
            Optional.of("add-auth"), "Add authentication", Optional.of(LocalDate.of(2026, 1, 31)));
    private final FiledRequirementWriting renaming = new FiledRequirementWriting(
            new RequirementWriting(changeId, 1, RequirementWritingKind.RENAMED, requirementId,
                    Optional.of(new RequirementId(identity(4))), Optional.of("Former"), "Renamed", SOURCE),
            Optional.empty(), "Rename", Optional.empty());

    @Test
    void aKnownOriginNamesItsChangeInTheHeader() {
        Map<String, Object> header = RequirementHistoryPublicView.header(
                history(new Origin(Optional.of(addition), Optional.empty()), List.of()));

        assertEquals(List.of("snapshotId", "requirementId", "title", "origin", "archivedChangesLeftOut"),
                List.copyOf(header.keySet()));
        assertEquals(Map.of(
                "snapshotId", snapshotId.toString(),
                "requirementId", requirementId.toString(),
                "title", "Current title",
                "origin", Map.of("state", "KNOWN", "change", Map.of(
                        "id", changeId.toString(),
                        "key", "add-auth",
                        "title", "Add authentication",
                        "archivedOn", "2026-01-31")),
                "archivedChangesLeftOut", 2), header);
    }

    @Test
    void anUnknownOriginGivesItsReasonAndNoChange() {
        Map<String, Object> header = RequirementHistoryPublicView.header(history(
                new Origin(Optional.empty(), Optional.of(UnknownOriginReason.SEVERAL_ADDITIONS)), List.of()));

        assertEquals(Map.of("state", "UNKNOWN", "reason", "SEVERAL_ADDITIONS"), header.get("origin"));
    }

    @Test
    void itemsKeepTheOrderOfThePageAndWriteAnAbsentValueAsTheEmptyString() {
        List<Map<String, Object>> items = RequirementHistoryPublicView.items(history(
                new Origin(Optional.of(addition), Optional.empty()),
                List.of(new Entry(addition, true), new Entry(renaming, false))));

        assertEquals(List.of("kind", "title", "previousTitle", "source", "position", "change"),
                List.copyOf(items.getFirst().keySet()));
        assertEquals(List.of(
                Map.of("kind", "ADDED", "title", "Added", "previousTitle", "", "source", SOURCE.value(),
                        "position", "KNOWN", "change", Map.of("id", changeId.toString(), "key", "add-auth",
                                "title", "Add authentication", "archivedOn", "2026-01-31")),
                Map.of("kind", "RENAMED", "title", "Renamed", "previousTitle", "Former", "source", SOURCE.value(),
                        "position", "UNKNOWN", "change", Map.of("id", changeId.toString(), "key", "",
                                "title", "Rename", "archivedOn", ""))), items);
    }

    @Test
    void anEmptyPageHasNoItem() {
        assertEquals(List.of(), RequirementHistoryPublicView.items(history(
                new Origin(Optional.empty(), Optional.of(UnknownOriginReason.NO_WRITING_FOUND)), List.of())));
    }

    private RequirementHistoryResult history(Origin origin, List<Entry> items) {
        return new RequirementHistoryResult(snapshotId, requirementId, "Current title", origin, 2,
                PageRequest.first(10), items.size(), false, items);
    }

    private static DomainIdentity identity(int sequence) {
        return DomainIdentity.parse("00000000-0000-7000-8000-%012d".formatted(sequence));
    }
}
