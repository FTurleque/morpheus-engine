package com.morpheus.application.query;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.NamedChangeStanding;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.constraint.ConstraintEvaluation;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A page of constraint evaluations evaluates the constraints it returns and no other. Filtering and sorting still run
 * over the whole change -- they give the total and the order -- but evaluating it all on every page made a caller
 * walking every page quadratic in the size of the change.
 */
class ConstraintEvaluationPageTest {

    @Test
    void aPageEvaluatesOnlyItsOwnSlice() {
        ConstraintSnapshotFixture fixture = ConstraintSnapshotFixture.nonBlocking(250);
        AtomicInteger evaluations = new AtomicInteger();
        ConstraintEvaluationQueryService service = new ConstraintEvaluationQueryService(
                fixture.snapshots(),
                fixture.content(),
                (constraint, target) -> {
                    evaluations.incrementAndGet();
                    return constraint.evaluateFor(target);
                });

        var page = service.activeEvaluations(
                        fixture.projectId(), fixture.changeId(), ConstraintSnapshotFixture.TARGET, new PageRequest(120, 50))
                .orElseThrow()
                .page();

        assertEquals(50, evaluations.get(), "a page must evaluate its own slice and nothing else");
        assertEquals(250, page.totalMatches());
        assertTrue(page.hasMore());
        assertEquals(
                fixture.constraints().subList(120, 170).stream().map(item -> item.id()).toList(),
                page.items().stream().map(ConstraintEvaluation::constraintId).toList());
    }

    @Test
    void aPagePastTheEndEvaluatesNothingAndStillCountsTheChange() {
        ConstraintSnapshotFixture fixture = ConstraintSnapshotFixture.nonBlocking(7);
        AtomicInteger evaluations = new AtomicInteger();
        ConstraintEvaluationQueryService service = new ConstraintEvaluationQueryService(
                fixture.snapshots(),
                fixture.content(),
                (constraint, target) -> {
                    evaluations.incrementAndGet();
                    return constraint.evaluateFor(target);
                });

        var page = service.activeEvaluations(
                        fixture.projectId(), fixture.changeId(), ConstraintSnapshotFixture.TARGET, new PageRequest(40, 10))
                .orElseThrow()
                .page();

        assertEquals(0, evaluations.get());
        assertEquals(7, page.totalMatches());
        assertTrue(page.items().isEmpty());
    }

    /**
     * A publication between the read of the constraints and the read of the standing changes neither: the change is
     * archived in the snapshot the page comes from, whatever the snapshot published meanwhile says of it.
     */
    @Test
    void theStandingComesFromTheSnapshotThatGaveTheConstraints() {
        PublishedSnapshotWorld before = new PublishedSnapshotWorld();
        KnowledgeSnapshotMetadata published = before.snapshot(KnowledgeSnapshotState.ACTIVE);
        ChangeId changeId = before.change("one", ChangeSourceFiling.archived(Optional.empty()), before.definition()).id();
        AtomicInteger activeReads = new AtomicInteger();
        AtomicReference<KnowledgeSnapshotMetadata> active = new AtomicReference<>(before.active());
        List<KnowledgeSnapshotId> standingReads = new ArrayList<>();
        SnapshotBusinessContentStore publishing = new SnapshotBusinessContentStore() {
            @Override
            public void putSnapshotContent(SnapshotBusinessContent content) {
                throw new UnsupportedOperationException("a query only reads");
            }

            @Override
            public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
                active.set(published);
                return before.contentStore().findSnapshotContent(snapshotId);
            }

            @Override
            public NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId asked) {
                standingReads.add(snapshotId);
                assertEquals(changeId, asked);
                return snapshotId.equals(published.id()) ? NamedChangeStanding.UNARCHIVED : NamedChangeStanding.ARCHIVED;
            }
        };
        ConstraintEvaluationQueryService service =
                new ConstraintEvaluationQueryService(activeSnapshot(activeReads, active), publishing);

        ChangeConstraintEvaluations read = service.activeEvaluations(
                before.projectId(), changeId, ConstraintSnapshotFixture.TARGET, new PageRequest(0, 10)).orElseThrow();

        assertEquals(NamedChangeStanding.ARCHIVED, read.change());
        assertEquals(before.active(), read.page().snapshot());
        assertEquals(List.of(before.active().id()), standingReads);
        assertEquals(1, activeReads.get(), "one read of the ACTIVE snapshot serves the page and the standing");
    }

    @Test
    void anArchivedOrAbsentChangeCannotCarryConstraintEvaluations() {
        SnapshotPage<ConstraintEvaluation> page = new SnapshotPage<>(
                new PublishedSnapshotWorld().active(), List.of(), new PageRequest(9, 1), 3, false);

        assertEquals(page, new ChangeConstraintEvaluations(NamedChangeStanding.UNARCHIVED, 0, page).page());
        for (NamedChangeStanding standing : List.of(NamedChangeStanding.ARCHIVED, NamedChangeStanding.ABSENT)) {
            IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                    () -> new ChangeConstraintEvaluations(standing, 0, page));
            assertEquals("only an unarchived change has constraint evaluations, not one that is " + standing,
                    refusal.getMessage());
        }
    }

    /** A snapshot retired while a caller walks its pages keeps answering; one that was never published answers nothing. */
    @Test
    void onlyAPublishedSnapshotAnswersARetiredOneIncluded() {
        ConstraintSnapshotFixture fixture = ConstraintSnapshotFixture.nonBlocking(3);
        ConstraintEvaluationQueryService service =
                new ConstraintEvaluationQueryService(fixture.snapshots(), fixture.content());
        KnowledgeSnapshotMetadata active = fixture.snapshots().activeSnapshot(fixture.projectId()).orElseThrow();
        PageRequest page = new PageRequest(0, 10);

        KnowledgeSnapshotMetadata ready = in(KnowledgeSnapshotState.READY, active);
        var changeId = fixture.changeId();
        KnowledgeStoreException refusal = assertThrows(KnowledgeStoreException.class,
                () -> service.evaluations(ready, changeId, ConstraintSnapshotFixture.TARGET, page));
        assertEquals("constraint evaluation requires an ACTIVE or RETIRED snapshot: " + active.id() + " is READY",
                refusal.getMessage());
        assertEquals(3, service.evaluations(in(KnowledgeSnapshotState.RETIRED, active), fixture.changeId(),
                ConstraintSnapshotFixture.TARGET, page).page().totalMatches());
    }

    private static KnowledgeSnapshotMetadata in(KnowledgeSnapshotState state, KnowledgeSnapshotMetadata snapshot) {
        return new KnowledgeSnapshotMetadata(snapshot.id(), snapshot.projectId(), snapshot.predecessorId(),
                state, snapshot.sourceRevision(), snapshot.createdAt());
    }

    private static SpecificationKnowledgeStore activeSnapshot(
            AtomicInteger reads, AtomicReference<KnowledgeSnapshotMetadata> active) {
        return (SpecificationKnowledgeStore) Proxy.newProxyInstance(
                ConstraintEvaluationPageTest.class.getClassLoader(), new Class<?>[]{SpecificationKnowledgeStore.class},
                (proxy, method, args) -> {
                    assertEquals("activeSnapshot", method.getName());
                    reads.incrementAndGet();
                    return Optional.of(active.get());
                });
    }
}
