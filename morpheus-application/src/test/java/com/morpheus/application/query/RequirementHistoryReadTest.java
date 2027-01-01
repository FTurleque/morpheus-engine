package com.morpheus.application.query;

import com.morpheus.application.query.RequirementHistoryResult.Entry;
import com.morpheus.application.query.RequirementHistoryResult.Origin;
import com.morpheus.application.query.RequirementHistoryResult.UnknownOriginReason;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequirementHistoryReadTest {
    private static final ProviderId PROVIDER = new ProviderId("world-provider");
    private static final SourceLocator SOURCE = SourceLocator.file("openspec/changes/archive/a/specs/auth/spec.md");

    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();
    private final Requirement requirement = world
            .requirement(world.specification("auth").id(), "R1", "The system SHALL answer")
            .entityVersion()
            .content();
    private final RequirementId current = requirement.id();
    private final List<RequirementWriting> writings = new ArrayList<>();

    @Test
    void theAdditionEveryOtherChangeFollowsIsTheKnownOriginAndWritingsComeOldestFirst() {
        ChangeProposal modify = change("modify", "2026-02-01");
        ChangeProposal add = change("add", "2026-01-01");
        write(modify, RequirementWritingKind.MODIFIED, current);
        write(add, RequirementWritingKind.ADDED, current);
        world.leaveOutArchivedChanges(3);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(world.active().id(), result.snapshotId());
        assertEquals(current, result.requirementId());
        assertEquals("Requirement R1", result.title());
        assertEquals(3, result.archivedChangesLeftOut());
        assertEquals(Optional.empty(), result.origin().reason());
        assertEquals(add.id(), result.origin().addition().orElseThrow().writing().changeId());
        assertEquals(List.of("add", "modify"), keys(result));
        assertEquals(List.of(true, true), positions(result));
    }

    @Test
    void writingsOfOneDateAreOrderedByKeyThenOrdinalAndAnUndatedOneComesLast() {
        ChangeProposal undated = change("a-undated", null);
        ChangeProposal second = change("c", "2026-01-01");
        ChangeProposal first = change("b", "2026-01-01");
        write(undated, RequirementWritingKind.MODIFIED, current);
        write(second, RequirementWritingKind.MODIFIED, current);
        write(first, RequirementWritingKind.MODIFIED, current);
        write(first, RequirementWritingKind.REMOVED, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("b", "b", "c", "a-undated"), keys(result));
        assertEquals(List.of(2, 3, 1, 0),
                result.items().stream().map(entry -> entry.filed().writing().ordinal()).toList());
        assertEquals(List.of(false, false, false, false), positions(result));
    }

    @Test
    void aDateHeldByOneChangeAloneGivesAKnownPositionToEachOfItsWritings() {
        ChangeProposal only = change("only", "2026-01-01");
        write(only, RequirementWritingKind.ADDED, current);
        write(only, RequirementWritingKind.MODIFIED, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of(true, true), positions(result));
        assertEquals(RequirementWritingKind.ADDED,
                result.origin().addition().orElseThrow().writing().kind());
    }

    @Test
    void eachUnknownOriginIsNamedByTheFirstReasonThatHolds() {
        assertEquals(Optional.of(UnknownOriginReason.HISTORY_NOT_READ), read(null).origin().reason());
        assertReason(UnknownOriginReason.NO_WRITING_FOUND);

        write(change("modify", "2026-02-01"), RequirementWritingKind.MODIFIED, current);
        assertReason(UnknownOriginReason.ADDITION_NOT_FOUND);
        assertEquals(Optional.of(UnknownOriginReason.HISTORY_PARTIALLY_READ),
                read(RequirementHistoryCoverage.PARTIAL).origin().reason());

        write(change("add", "2026-03-01"), RequirementWritingKind.ADDED, current);
        assertReason(UnknownOriginReason.ADDITION_NOT_FIRST);

        write(change("again", "2026-04-01"), RequirementWritingKind.ADDED, current);
        assertReason(UnknownOriginReason.SEVERAL_ADDITIONS);
    }

    @Test
    void aPartlyReadHistoryDoesNotNameEvenItsOnlyAdditionButStillGivesIt() {
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.PARTIAL);

        assertEquals(Optional.empty(), result.origin().addition());
        assertEquals(Optional.of(UnknownOriginReason.HISTORY_PARTIALLY_READ), result.origin().reason());
        assertEquals(List.of("add"), keys(result));
    }

    @Test
    void aPartlyReadHistoryIsSaidSoBeforeThatNoWritingWasFound() {
        RequirementHistoryResult result = read(RequirementHistoryCoverage.PARTIAL);

        assertEquals(Optional.of(UnknownOriginReason.HISTORY_PARTIALLY_READ), result.origin().reason());
        assertEquals(List.of(), result.items());
    }

    @Test
    void aPartlyReadHistoryIsSaidSoBeforeTheRenamingDepthReached() {
        renamingChain(21);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.PARTIAL);

        assertEquals(Optional.of(UnknownOriginReason.HISTORY_PARTIALLY_READ), result.origin().reason());
        assertEquals(21, result.totalMatches());
    }

    @Test
    void anAdditionNoDateCanPlaceBeforeAnotherChangeIsNotNamed() {
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, current);
        write(change("undated", null), RequirementWritingKind.MODIFIED, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(Optional.of(UnknownOriginReason.ADDITION_NOT_FIRST), result.origin().reason());
        assertEquals(List.of(true, false), positions(result));
    }

    @Test
    void aSnapshotWithoutBusinessContentHasAHistoryThatWasNotRead() {
        world.withoutContent();

        RequirementHistoryResult result = query(current, PageRequest.first(10)).orElseThrow();

        assertEquals(Optional.of(UnknownOriginReason.HISTORY_NOT_READ), result.origin().reason());
        assertEquals(0, result.totalMatches());
        assertEquals(List.of(), result.items());
    }

    @Test
    void aRenamingLeadsBackToTheFormerTitleButNotToItsLaterReuse() {
        RequirementId former = new RequirementId(world.next());
        ChangeProposal add = change("add", "2026-01-01");
        ChangeProposal rename = change("rename", "2026-02-01");
        write(add, RequirementWritingKind.ADDED, former);
        rename(rename, former, current);
        write(rename, RequirementWritingKind.ADDED, former);
        write(change("reuse", "2026-03-01"), RequirementWritingKind.ADDED, former);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("add", "rename"), keys(result));
        assertEquals(add.id(), result.origin().addition().orElseThrow().writing().changeId());
    }

    @Test
    void aModificationOfTheFormerTitleByTheRenamingChangeBelongsToTheHistory() {
        RequirementId former = new RequirementId(world.next());
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, former);
        ChangeProposal rename = change("rename", "2026-02-01");
        rename(rename, former, current);
        write(rename, RequirementWritingKind.MODIFIED, former);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("add", "rename", "rename"), keys(result));
        assertEquals(List.of(0, 1, 2),
                result.items().stream().map(entry -> entry.filed().writing().ordinal()).toList());
    }

    @Test
    void anUndatedRenamingCannotPlaceALaterReuseOfTheFormerTitleAfterItSoTheReuseIsKept() {
        RequirementId former = new RequirementId(world.next());
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, former);
        rename(change("rename", null), former, current);
        write(change("reuse", "2026-03-01"), RequirementWritingKind.ADDED, former);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("add", "reuse", "rename"), keys(result));
        assertEquals(Optional.of(UnknownOriginReason.SEVERAL_ADDITIONS), result.origin().reason());
    }

    @Test
    void aFormerTitleReachedByTwoRenamingsIsReadUpToTheLatest() {
        RequirementId reused = new RequirementId(world.next());
        RequirementId detour = new RequirementId(world.next());
        write(change("first", "2026-01-01"), RequirementWritingKind.ADDED, reused);
        rename(change("rename", "2026-02-01"), reused, current);
        write(change("remove", "2026-03-01"), RequirementWritingKind.REMOVED, current);
        write(change("second", "2026-04-01"), RequirementWritingKind.ADDED, reused);
        rename(change("away", "2026-05-01"), reused, detour);
        rename(change("back", "2026-06-01"), detour, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("first", "rename", "remove", "second", "away", "back"), keys(result));
        assertEquals(Optional.of(UnknownOriginReason.SEVERAL_ADDITIONS), result.origin().reason());
    }

    @Test
    void renamingsThatLoopGiveEachWritingOnce() {
        RequirementId other = new RequirementId(world.next());
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, current);
        rename(change("away", "2026-02-01"), current, other);
        rename(change("back", "2026-03-01"), other, current);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(List.of("add", "away", "back"), keys(result));
        assertEquals(3, result.totalMatches());
    }

    @Test
    void twentyRenamingsAreFollowedToTheAddition() {
        renamingChain(20);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(21, result.totalMatches());
        assertEquals("c00", result.origin().addition().orElseThrow().changeKey().orElseThrow());
    }

    @Test
    void theTwentyFirstRenamingIsDeclaredUnreached() {
        renamingChain(21);

        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        assertEquals(21, result.totalMatches());
        assertEquals("c01", keys(result).getFirst());
        assertEquals(Optional.of(UnknownOriginReason.RENAMING_DEPTH_REACHED), result.origin().reason());
    }

    @Test
    void aPageCutsTheHistoryAndLeavesItsOriginAndPositionsAlone() {
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, current);
        write(change("modify", "2026-02-01"), RequirementWritingKind.MODIFIED, current);
        write(change("same-day", "2026-02-01"), RequirementWritingKind.MODIFIED, current);
        publish(RequirementHistoryCoverage.COMPLETE);

        RequirementHistoryResult middle = query(current, new PageRequest(1, 1)).orElseThrow();
        assertEquals(List.of("modify"), keys(middle));
        assertEquals(List.of(false), positions(middle));
        assertEquals(new PageRequest(1, 1), middle.pageRequest());
        assertEquals(3, middle.totalMatches());
        assertTrue(middle.hasMore());
        assertEquals("add", middle.origin().addition().orElseThrow().changeKey().orElseThrow());

        RequirementHistoryResult last = query(current, new PageRequest(2, 1)).orElseThrow();
        assertEquals(List.of("same-day"), keys(last));
        assertFalse(last.hasMore());

        RequirementHistoryResult beyond = query(current, new PageRequest(7, 2)).orElseThrow();
        assertEquals(List.of(), beyond.items());
        assertEquals(3, beyond.totalMatches());
        assertFalse(beyond.hasMore());
    }

    @Test
    void aProjectWithoutActiveSnapshotOrAnUnknownRequirementHasNoHistory() {
        assertEquals(Optional.empty(), service().active(
                new ProjectSpecificationId(world.next()), current, PageRequest.first(10)));
        assertEquals(Optional.empty(), query(new RequirementId(world.next()), PageRequest.first(10)));
    }

    @Test
    void aMissingArgumentIsRefusedByItsName() {
        RequirementHistoryQueryService service = service();
        PageRequest page = PageRequest.first(10);

        assertRefused("snapshotStore", () -> new RequirementHistoryQueryService(
                null, world.requirementStore(), world.contentStore()));
        assertRefused("requirementStore", () -> new RequirementHistoryQueryService(
                world.snapshots(), null, world.contentStore()));
        assertRefused("contentStore", () -> new RequirementHistoryQueryService(
                world.snapshots(), world.requirementStore(), null));
        assertRefused("projectId", () -> service.active(null, current, page));
        assertRefused("requirementId", () -> service.active(world.projectId(), null, page));
        assertRefused("pageRequest", () -> service.active(world.projectId(), current, null));
    }

    @Test
    void anOriginIsEitherAnAdditionOrAReasonAndTheItemsOfAResultCannotChange() {
        write(change("add", "2026-01-01"), RequirementWritingKind.ADDED, current);
        RequirementHistoryResult result = read(RequirementHistoryCoverage.COMPLETE);

        IllegalArgumentException neither = assertThrows(IllegalArgumentException.class,
                () -> new Origin(Optional.empty(), Optional.empty()));
        var addition = result.origin().addition();
        Optional<UnknownOriginReason> reason = Optional.of(UnknownOriginReason.NO_WRITING_FOUND);
        IllegalArgumentException both = assertThrows(IllegalArgumentException.class,
                () -> new Origin(addition, reason));
        assertEquals("an origin is either an addition or the reason it is unknown", neither.getMessage());
        assertEquals(neither.getMessage(), both.getMessage());
        assertRefused("filed", () -> new Entry(null, true));

        List<Entry> source = new ArrayList<>(result.items());
        RequirementHistoryResult copy = new RequirementHistoryResult(result.snapshotId(), current, "Title",
                result.origin(), 0, PageRequest.first(1), 1, false, source);
        source.clear();
        assertEquals(result.items(), copy.items());
        var copied = copy.items();
        UnsupportedOperationException refusal = assertThrows(UnsupportedOperationException.class, copied::clear);
        assertTrue(refusal.getStackTrace()[0].getClassName().startsWith("java.util.ImmutableCollections"));
    }

    private static void assertRefused(String name, Runnable call) {
        NullPointerException refusal = assertThrows(NullPointerException.class, call::run);
        assertEquals(name, refusal.getMessage());
    }

    private void renamingChain(int renamings) {
        List<RequirementId> identities = new ArrayList<>();
        for (int index = 0; index < renamings; index++) {
            identities.add(new RequirementId(world.next()));
        }
        identities.add(current);
        LocalDate day = LocalDate.of(2026, 1, 1);
        write(change("c00", day.toString()), RequirementWritingKind.ADDED, identities.getFirst());
        for (int index = 1; index <= renamings; index++) {
            ChangeProposal renaming = change("c%02d".formatted(index), day.plusDays(index).toString());
            rename(renaming, identities.get(index - 1), identities.get(index));
        }
    }

    private ChangeProposal change(String key, String archivedOn) {
        return world.change(key,
                ChangeSourceFiling.archived(Optional.ofNullable(archivedOn).map(LocalDate::parse)), world.definition());
    }

    private void write(ChangeProposal change, RequirementWritingKind kind, RequirementId written) {
        writings.add(new RequirementWriting(change.id(), writings.size(), kind, written,
                Optional.empty(), Optional.empty(), "Title", SOURCE));
    }

    private void rename(ChangeProposal change, RequirementId from, RequirementId to) {
        writings.add(new RequirementWriting(change.id(), writings.size(), RequirementWritingKind.RENAMED,
                to, Optional.of(from), Optional.of("Former"), "Title", SOURCE));
    }

    /** {@code coverage} is {@code null} for a publication whose provider read no history. */
    private void publish(RequirementHistoryCoverage coverage) {
        world.history(new RequirementHistory(writings, coverage == null ? Map.of() : Map.of(PROVIDER, coverage)));
    }

    private RequirementHistoryResult read(RequirementHistoryCoverage coverage) {
        publish(coverage);
        return query(current, PageRequest.first(100)).orElseThrow();
    }

    private void assertReason(UnknownOriginReason reason) {
        assertEquals(Optional.of(reason), read(RequirementHistoryCoverage.COMPLETE).origin().reason());
    }

    private RequirementHistoryQueryService service() {
        return new RequirementHistoryQueryService(world.snapshots(), world.requirementStore(), world.contentStore());
    }

    private Optional<RequirementHistoryResult> query(RequirementId asked, PageRequest page) {
        return service().active(world.projectId(), asked, page);
    }

    private static List<String> keys(RequirementHistoryResult result) {
        return result.items().stream().map(entry -> entry.filed().changeKey().orElseThrow()).toList();
    }

    private static List<Boolean> positions(RequirementHistoryResult result) {
        return result.items().stream().map(Entry::positionKnown).toList();
    }
}
