package com.morpheus.architecture;

import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.RequirementHistoryQueryService;
import com.morpheus.application.query.RequirementHistoryResult;
import com.morpheus.application.query.RequirementHistoryResult.UnknownOriginReason;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SnapshotSpecificationVersionBinding;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.version.EntityVersion;
import com.morpheus.domain.version.EntityVersionId;
import com.morpheus.domain.version.SpecificationVersion;
import com.morpheus.domain.version.SpecificationVersionId;
import com.morpheus.store.memory.MemorySnapshotBusinessContentStore;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteVersionedRequirementStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequirementHistoryQueryServiceTest {
    private static final Instant T0 = Instant.parse("2026-12-30T12:00:00Z");
    private static final ProviderId PROVIDER = new ProviderId("openspec");
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/specs/auth/spec.md");

    @TempDir
    Path directory;

    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final Evidence evidence = new Evidence(EvidenceId.generate(), SOURCE, Optional.empty(), Optional.empty());
    private final Provenance provenance = new Provenance(
            PROVIDER, Optional.empty(), SOURCE, Optional.empty(), Optional.empty(), evidence.id());
    private final Map<String, ChangeProposal> changes = new LinkedHashMap<>();
    private final List<RequirementWriting> writings = new ArrayList<>();
    private final RequirementId current = RequirementId.generate();
    private int databases;

    @Test
    void theAdditionThatEveryOtherChangeFollowsIsTheOrigin() {
        change("add", "2026-01-01");
        change("modify", "2026-02-01");
        write("modify", RequirementWritingKind.MODIFIED, current);
        write("add", RequirementWritingKind.ADDED, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(Optional.empty(), result.origin().reason());
        assertEquals("add", result.origin().addition().orElseThrow().changeTitle());
        assertEquals(List.of("add", "modify"), titles(result));
        assertEquals(List.of(true, true), positions(result));
        assertEquals("Current title", result.title());
    }

    @Test
    void aRenamingLeadsBackToTheWritingsOfTheFormerTitleAndNotToItsLaterReuse() {
        RequirementId former = RequirementId.generate();
        change("add", "2026-01-01");
        change("rename", "2026-02-01");
        change("reuse", "2026-03-01");
        write("add", RequirementWritingKind.ADDED, former);
        rename("rename", former, current);
        write("reuse", RequirementWritingKind.ADDED, former);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("add", "rename"), titles(result));
        assertEquals("add", result.origin().addition().orElseThrow().changeTitle());
    }

    @Test
    void aTitleRewrittenWithoutADeclaredRenamingIsNotFollowed() {
        change("add", "2026-01-01");
        change("rewrite", "2026-02-01");
        write("add", RequirementWritingKind.ADDED, RequirementId.generate());
        write("rewrite", RequirementWritingKind.MODIFIED, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("rewrite"), titles(result));
        assertEquals(Optional.of(UnknownOriginReason.ADDITION_NOT_FOUND), result.origin().reason());
    }

    @Test
    void theChangeThatRenamesAndAddsTheFormerTitleAgainKeepsThatAdditionOut() {
        RequirementId former = RequirementId.generate();
        change("add", "2026-01-01");
        change("rename", "2026-02-01");
        write("add", RequirementWritingKind.ADDED, former);
        rename("rename", former, current);
        write("rename", RequirementWritingKind.ADDED, former);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(2, result.totalMatches());
        assertEquals("add", result.origin().addition().orElseThrow().changeTitle());
    }

    /** A title given up, given to a new requirement and renamed again: both renamings lead back to it. */
    @Test
    void aFormerTitleReachedByTwoRenamingsIsReadUpToTheLatest() {
        RequirementId reused = RequirementId.generate();
        RequirementId detour = RequirementId.generate();
        change("first", "2026-01-01");
        change("rename", "2026-02-01");
        change("remove", "2026-03-01");
        change("second", "2026-04-01");
        change("away", "2026-05-01");
        change("back", "2026-06-01");
        write("first", RequirementWritingKind.ADDED, reused);
        rename("rename", reused, current);
        write("remove", RequirementWritingKind.REMOVED, current);
        write("second", RequirementWritingKind.ADDED, reused);
        rename("away", reused, detour);
        rename("back", detour, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("first", "rename", "remove", "second", "away", "back"), titles(result));
        assertEquals(Optional.of(UnknownOriginReason.SEVERAL_ADDITIONS), result.origin().reason());
    }

    @Test
    void renamingsThatLoopAreFollowedOnce() {
        RequirementId other = RequirementId.generate();
        change("add", "2026-01-01");
        change("away", "2026-02-01");
        change("back", "2026-03-01");
        write("add", RequirementWritingKind.ADDED, current);
        rename("away", current, other);
        rename("back", other, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("add", "away", "back"), titles(result));
        assertEquals("add", result.origin().addition().orElseThrow().changeTitle());
    }

    @Test
    void twentyRenamingsAreFollowedAndTheNextOneIsDeclaredUnreached() {
        renamingChain(20);
        RequirementHistoryResult within = read(RequirementHistoryCoverage.COMPLETE);
        assertEquals(21, within.totalMatches());
        assertEquals("c00", within.origin().addition().orElseThrow().changeTitle());

        changes.clear();
        writings.clear();
        renamingChain(21);
        RequirementHistoryResult beyond = read(RequirementHistoryCoverage.COMPLETE);
        assertEquals(21, beyond.totalMatches());
        assertEquals(Optional.of(UnknownOriginReason.RENAMING_DEPTH_REACHED), beyond.origin().reason());
    }

    @Test
    void eachUnknownOriginIsNamedByItsReason() {
        assertReason(UnknownOriginReason.HISTORY_NOT_READ, null);
        assertReason(UnknownOriginReason.NO_WRITING_FOUND, RequirementHistoryCoverage.COMPLETE);

        change("modify", "2026-02-01");
        write("modify", RequirementWritingKind.MODIFIED, current);
        assertReason(UnknownOriginReason.ADDITION_NOT_FOUND, RequirementHistoryCoverage.COMPLETE);
        assertReason(UnknownOriginReason.HISTORY_PARTIALLY_READ, RequirementHistoryCoverage.PARTIAL);

        change("add", "2026-03-01");
        write("add", RequirementWritingKind.ADDED, current);
        assertReason(UnknownOriginReason.ADDITION_NOT_FIRST, RequirementHistoryCoverage.COMPLETE);

        change("again", "2026-04-01");
        write("again", RequirementWritingKind.ADDED, current);
        assertReason(UnknownOriginReason.SEVERAL_ADDITIONS, RequirementHistoryCoverage.COMPLETE);
    }

    @Test
    void anAdditionNoDateCanPlaceBeforeAnotherChangeIsNotNamed() {
        change("add", "2026-01-01");
        change("same-day", "2026-01-01");
        write("add", RequirementWritingKind.ADDED, current);
        write("same-day", RequirementWritingKind.MODIFIED, current);
        RequirementHistoryResult sameDay = read(RequirementHistoryCoverage.COMPLETE);
        assertEquals(Optional.of(UnknownOriginReason.ADDITION_NOT_FIRST), sameDay.origin().reason());
        assertEquals(List.of(false, false), positions(sameDay));

        changes.clear();
        writings.clear();
        change("add", "2026-01-01");
        change("undated", null);
        write("add", RequirementWritingKind.ADDED, current);
        write("undated", RequirementWritingKind.MODIFIED, current);
        RequirementHistoryResult undated = read(RequirementHistoryCoverage.COMPLETE);
        assertEquals(Optional.of(UnknownOriginReason.ADDITION_NOT_FIRST), undated.origin().reason());
        assertEquals(List.of("add", "undated"), titles(undated));
        assertEquals(List.of(true, false), positions(undated));
    }

    @Test
    void aPageCutsTheHistoryAndLeavesItsOriginAlone() {
        change("add", "2026-01-01");
        change("modify", "2026-02-01");
        change("remove", "2026-03-01");
        write("add", RequirementWritingKind.ADDED, current);
        write("modify", RequirementWritingKind.MODIFIED, current);
        write("remove", RequirementWritingKind.REMOVED, current);

        RequirementHistoryResult middle = read(RequirementHistoryCoverage.COMPLETE, new PageRequest(1, 1));
        assertEquals(List.of("modify"), titles(middle));
        assertEquals(3, middle.totalMatches());
        assertEquals(true, middle.hasMore());
        assertEquals("add", middle.origin().addition().orElseThrow().changeTitle());

        RequirementHistoryResult beyond = read(RequirementHistoryCoverage.COMPLETE, new PageRequest(7, 2));
        assertEquals(List.of(), beyond.items());
        assertEquals(false, beyond.hasMore());
    }

    @Test
    void aRequirementThatIsNotCurrentHasNoHistoryToAnswer() {
        assertEquals(Optional.empty(), answers(RequirementId.generate(), RequirementHistoryCoverage.COMPLETE,
                PageRequest.first(10)));
    }

    private void renamingChain(int renamings) {
        List<RequirementId> identities = new ArrayList<>();
        for (int index = 0; index < renamings; index++) {
            identities.add(RequirementId.generate());
        }
        identities.add(current);
        LocalDate day = LocalDate.of(2026, 1, 1);
        change("c00", day.toString());
        write("c00", RequirementWritingKind.ADDED, identities.getFirst());
        for (int index = 1; index <= renamings; index++) {
            String key = String.format("c%02d", index);
            change(key, day.plusDays(index).toString());
            rename(key, identities.get(index - 1), identities.get(index));
        }
    }

    private void change(String key, String archivedOn) {
        changes.put(key, new ChangeProposal(ChangeId.generate(), projectId, Optional.of(key), key, "Intent " + key,
                List.of(), List.of(), List.of(),
                ChangeSourceFiling.archived(Optional.ofNullable(archivedOn).map(LocalDate::parse)), provenance));
    }

    private void write(String change, RequirementWritingKind kind, RequirementId requirement) {
        writings.add(new RequirementWriting(changes.get(change).id(), writings.size(), kind, requirement,
                Optional.empty(), Optional.empty(), "Title", SOURCE));
    }

    private void rename(String change, RequirementId from, RequirementId to) {
        writings.add(new RequirementWriting(changes.get(change).id(), writings.size(), RequirementWritingKind.RENAMED,
                to, Optional.of(from), Optional.of("Former"), "Title", SOURCE));
    }

    private void assertReason(UnknownOriginReason reason, RequirementHistoryCoverage coverage) {
        assertEquals(Optional.of(reason), read(coverage).origin().reason());
    }

    private static List<String> titles(RequirementHistoryResult result) {
        return result.items().stream().map(entry -> entry.filed().changeTitle()).toList();
    }

    private static List<Boolean> positions(RequirementHistoryResult result) {
        return result.items().stream().map(RequirementHistoryResult.Entry::positionKnown).toList();
    }

    private RequirementHistoryResult read(RequirementHistoryCoverage coverage) {
        return read(coverage, PageRequest.first(100));
    }

    private RequirementHistoryResult read(RequirementHistoryCoverage coverage, PageRequest page) {
        return answers(current, coverage, page).orElseThrow();
    }

    /** The one answer both stores give; {@code coverage} is {@code null} for a publication that read no history. */
    private Optional<RequirementHistoryResult> answers(
            RequirementId asked, RequirementHistoryCoverage coverage, PageRequest page) {
        KnowledgeSnapshotId snapshotId = KnowledgeSnapshotId.generate();
        SpecificationVersionId versionId = SpecificationVersionId.generate();
        RequirementHistory history = coverage == null
                ? RequirementHistory.none()
                : new RequirementHistory(writings, Map.of(PROVIDER, coverage));
        SnapshotBusinessContent content = new SnapshotBusinessContent(snapshotId, versionId, List.of(), List.of(),
                List.copyOf(changes.values()), List.of(), List.of(), List.of(), List.of(), List.of(evidence), 0, history);

        MemorySpecificationKnowledgeStore memoryCore = new MemorySpecificationKnowledgeStore();
        MemorySnapshotBusinessContentStore memoryContent =
                new MemorySnapshotBusinessContentStore(memoryCore, memoryCore);
        seed(memoryCore, memoryCore, memoryContent, content);
        Optional<RequirementHistoryResult> memory =
                new RequirementHistoryQueryService(memoryCore, memoryCore, memoryContent)
                        .active(projectId, asked, page);

        Path database = directory.resolve("history-" + databases++ + ".db");
        try (var snapshots = new SqliteSpecificationKnowledgeStore(database);
             var versions = new SqliteVersionedRequirementStore(database);
             var stored = new SqliteSnapshotBusinessContentStore(database)) {
            seed(snapshots, versions, stored, content);
            assertEquals(memory, new RequirementHistoryQueryService(snapshots, versions, stored)
                    .active(projectId, asked, page));
        }
        return memory;
    }

    private void seed(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore versions,
            SnapshotBusinessContentStore stored,
            SnapshotBusinessContent content) {
        snapshots.putProject(new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), PROVIDER));
        snapshots.putSnapshot(new KnowledgeSnapshotMetadata(content.snapshotId(), projectId, Optional.empty(),
                KnowledgeSnapshotState.READY, Optional.empty(), T0));
        versions.putSpecificationVersion(new SpecificationVersion(content.specificationVersionId(), projectId,
                Optional.of(1L), Optional.empty(), Optional.empty(), T0, Optional.empty()));
        versions.bindSnapshotVersion(new SnapshotSpecificationVersionBinding(
                content.snapshotId(), content.specificationVersionId()));
        versions.putRequirementVersion(new RequirementVersionRecord(content.snapshotId(), new EntityVersion<>(
                EntityVersionId.generate(), current.value(), content.specificationVersionId(), TemporalState.CURRENT,
                new Requirement(current, SpecificationId.generate(), Optional.empty(), "Current title",
                        "The system SHALL answer", provenance))));
        stored.putSnapshotContent(content);
        snapshots.activateSnapshot(content.snapshotId(), Optional.empty());
    }
}
