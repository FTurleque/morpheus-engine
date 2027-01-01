package com.morpheus.application.query;

import com.morpheus.application.orchestration.ChangeTransitionEvaluationService;
import com.morpheus.application.quality.AcceptanceQualityService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.QualityReport;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.change.ChangeSourceFiling;
import com.morpheus.domain.change.lifecycle.ChangeLifecycle;
import com.morpheus.domain.change.lifecycle.ChangeLifecyclePolicy;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.version.SpecificationVersionId;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A read that designates no change starts from the content without the archived ones; a filter asks for them. */
class ArchivedChangesStayOutOfCurrentWorkTest {
    private static final PageRequest PAGE = PageRequest.first(10);

    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();
    private final Evidence archivedProposal = world.evidence("openspec/changes/archive/2026-03-01-old/proposal.md");
    private final BusinessContentQueryService service =
            new BusinessContentQueryService(world.snapshots(), world.contentStore());

    @Test
    void theListOfChangesLeavesTheArchivedOnesOutUnlessTheFilterAsksForThem() {
        ChangeProposal active = populated(world.change("new"));
        ChangeProposal old = populated(archived("old", Optional.of(LocalDate.of(2026, 3, 1))));
        ChangeProposal undated = populated(archived("older", Optional.empty()));

        assertEquals(List.of(active), listed(false));
        assertEquals(List.of(old, undated), listed(true));
    }

    @Test
    void aPageOfArchivedChangesCountsThemAlone() {
        world.change("new");
        archived("old", Optional.empty());
        ChangeProposal second = archived("older", Optional.empty());

        SnapshotPage<ChangeProposal> page = service
                .listActiveChanges(world.projectId(), true, new PageRequest(1, 1)).orElseThrow();

        assertEquals(List.of(second), page.items());
        assertEquals(2, page.totalMatches());
        assertFalse(page.hasMore());
    }

    @Test
    void theContentWithoutArchivedChangesHoldsNothingTheyOwnNorTheEvidenceOnlyTheyCite() {
        ChangeProposal active = populated(world.change("new"));
        populated(archived("old", Optional.empty()));

        SnapshotBusinessContent current = world.content().withoutArchivedChanges();

        assertEquals(List.of(active), current.changes());
        assertEquals(List.of(active.id()), current.constraints().stream().map(item -> item.changeId()).toList());
        assertEquals(List.of(active.id()), current.designDecisions().stream().map(item -> item.changeId()).toList());
        assertEquals(List.of(active.id()), current.tasks().stream().map(item -> item.changeId()).toList());
        assertEquals(List.of(Optional.of(active.id())),
                current.acceptanceCriteria().stream().map(item -> item.changeId()).toList());
        assertEquals(List.of(world.definition()), current.evidence(),
                "an evidence a current item cites stays, even when an archived change cites it too");
    }

    /** The current work of a snapshot says that the history beside it is truncated. */
    @Test
    void theContentWithoutArchivedChangesKeepsTheCountOfThoseTheSnapshotLacks() {
        populated(archived("old", Optional.empty()));
        SnapshotBusinessContent held = world.content();
        SnapshotBusinessContent truncated = new SnapshotBusinessContent(
                held.snapshotId(), held.specificationVersionId(), held.specifications(), held.scenarios(), held.changes(),
                held.constraints(), held.designDecisions(), held.tasks(), held.acceptanceCriteria(), held.evidence(), 4, RequirementHistory.none());

        SnapshotBusinessContent current = truncated.withoutArchivedChanges();

        assertEquals(List.of(), current.changes());
        assertEquals(4, current.archivedChangesLeftOut());
    }

    @Test
    void neitherContentAcceptsANegativeCount() {
        SnapshotBusinessContent held = world.content();
        ProjectSpecification project =
                new ProjectSpecification(world.projectId(), "workspace", SourceLocator.file("workspace"));

        KnowledgeSnapshotId heldSnapshot = held.snapshotId();
        SpecificationVersionId heldVersion = held.specificationVersionId();
        RequirementHistory noHistory = RequirementHistory.none();

        assertEquals("archivedChangesLeftOut must be >= 0", assertThrows(IllegalArgumentException.class,
                () -> new SnapshotBusinessContent(heldSnapshot, heldVersion, List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), -1, noHistory)).getMessage());
        assertEquals("archivedChangesLeftOut must be >= 0", assertThrows(IllegalArgumentException.class,
                () -> new NormalizedProjectContent(project, List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), -1, noHistory)).getMessage());
    }

    @Test
    void aCriterionOfARequirementAloneIsKept() {
        archived("old", Optional.empty());
        world.criterion(Optional.of(new RequirementId(world.next())), Optional.empty());

        assertEquals(1, world.content().withoutArchivedChanges().acceptanceCriteria().size());
        assertEquals(1, service.activeAcceptanceCriteria(world.projectId(), PAGE).orElseThrow().totalMatches());
    }

    @Test
    void aContentWithoutArchivedChangeIsReturnedAsItIs() {
        world.change("new");
        SnapshotBusinessContent content = world.content();

        assertSame(content, content.withoutArchivedChanges());
    }

    @Test
    void anArchivedChangeThatIsDesignatedIsReadWithWhatItOwns() {
        ChangeProposal old = populated(archived("old", Optional.empty()));

        assertEquals(Optional.of(old), service.activeChange(world.projectId(), old.id()).orElseThrow().item());
        assertEquals(1, service.activeConstraints(world.projectId(), old.id(), PAGE).orElseThrow().requirePage().totalMatches());
        assertEquals(1, service.activeDesignDecisions(world.projectId(), old.id(), PAGE).orElseThrow().requirePage().totalMatches());
        assertEquals(1, service.activeImplementationTasks(world.projectId(), old.id(), PAGE).orElseThrow().requirePage().totalMatches());
        assertEquals(1, service.activeAcceptanceCriteriaForChange(world.projectId(), old.id(), PAGE)
                .orElseThrow().requirePage().totalMatches());
        ChangeContextResult context = new ChangeContextQueryService(world.snapshots(), world.contentStore(),
                world.requirementStore(), world.traceabilityStore(), world.referenceStore())
                .active(world.projectId(), old.id(), 2, Set.of()).orElseThrow();
        assertEquals(Optional.of(old), context.change());
        assertEquals(1, context.implementationTasks().size());
    }

    @Test
    void theQualityReportOfASnapshotWhoseChangesAreAllArchivedIsThatOfAProjectWithoutChange() {
        PublishedSnapshotWorld empty = new PublishedSnapshotWorld();
        populated(archived("old", Optional.of(LocalDate.of(2026, 3, 1))));

        QualityReport withArchive = report(world);
        QualityReport withoutChange = report(empty);

        assertEquals(withoutChange.metrics(), withArchive.metrics());
        assertEquals(0, withArchive.metrics().totalChanges());
        assertEquals(0, withArchive.metrics().totalTasks());
        assertEquals(List.of(), withArchive.findings());
    }

    @Test
    void aTransitionOfAnArchivedChangeIsRefusedAsThatOfAnUnknownChange() {
        ChangeProposal old = archived("old", Optional.empty());
        var evaluation = new ChangeTransitionEvaluationService(
                world.snapshots(), world.contentStore(), world.requirementStore(), world.traceabilityStore());

        ProjectSpecificationId projectId = world.projectId();
        ChangeLifecycle lifecycle = ChangeLifecycle.of(old.id(), ChangeLifecycleState.DRAFT);
        ChangeLifecyclePolicy policy = ChangeLifecyclePolicy.forwardOnly();
        ProjectEntityNotFoundException refused = assertThrows(ProjectEntityNotFoundException.class,
                () -> evaluation.evaluateActive(
                        projectId, lifecycle, ChangeLifecycleState.PROPOSED, policy, Optional.empty()));

        assertEquals("change not found: " + old.id(),
                refused.getMessage());
    }

    private QualityReport report(PublishedSnapshotWorld of) {
        return new QualityReportService(
                of.snapshots(),
                new RequirementQualityService(of.snapshots(), of.requirementStore(), of.traceabilityStore()),
                new TaskQualityService(of.snapshots(), of.contentStore(), of.requirementStore(), of.traceabilityStore()),
                new AcceptanceQualityService(of.snapshots(), of.contentStore()),
                new ChangeCompletenessService(
                        of.snapshots(), of.contentStore(), of.requirementStore(), of.traceabilityStore()),
                new DecisionReferenceQualityService(of.snapshots(), of.contentStore(), of.requirementStore(),
                        of.traceabilityStore(), of.referenceStore()))
                .assessActive(of.projectId()).orElseThrow();
    }

    private List<ChangeProposal> listed(boolean archived) {
        return service.listActiveChanges(world.projectId(), archived, PAGE).orElseThrow().items();
    }

    private ChangeProposal archived(String key, Optional<LocalDate> on) {
        return world.change(key, ChangeSourceFiling.archived(on), archivedProposal);
    }

    private ChangeProposal populated(ChangeProposal change) {
        world.constraint(change.id());
        world.decision(change.id());
        world.task(change.id());
        world.criterion(Optional.empty(), Optional.of(change.id()));
        return change;
    }
}
