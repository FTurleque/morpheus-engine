package com.morpheus.application.quality;

import com.morpheus.application.query.PublishedSnapshotWorld;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityRelationType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.morpheus.application.query.PublishedSnapshotWorld.ref;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A quality report runs six analyses over one snapshot and reads its content and its current requirements once for all
 * of them, and what it reports is what each analysis says of that snapshot on its own.
 *
 * <p>Each analysis read both again: four reads of the whole content and four of every current requirement for one
 * report. The reads are counted at the ports, never by a timer.</p>
 */
class QualityReportReadCostTest {
    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();
    private final Map<String, Integer> reads = new TreeMap<>();
    private final SnapshotBusinessContentStore content =
            counting(SnapshotBusinessContentStore.class, world.contentStore());
    private final VersionedRequirementStore requirements =
            counting(VersionedRequirementStore.class, world.requirementStore());
    private final RequirementQualityService requirementQuality =
            new RequirementQualityService(world.snapshots(), requirements, world.traceabilityStore());
    private final TaskQualityService taskQuality =
            new TaskQualityService(world.snapshots(), content, requirements, world.traceabilityStore());
    private final AcceptanceQualityService acceptanceQuality =
            new AcceptanceQualityService(world.snapshots(), content);
    private final ChangeCompletenessService changeCompleteness =
            new ChangeCompletenessService(world.snapshots(), content, requirements, world.traceabilityStore());
    private final DecisionReferenceQualityService decisionQuality = new DecisionReferenceQualityService(
            world.snapshots(), content, requirements, world.traceabilityStore(), world.referenceStore());
    private final QualityReportService service = new QualityReportService(
            world.snapshots(), requirementQuality, taskQuality, acceptanceQuality, changeCompleteness, decisionQuality);

    @Test
    void aReportReadsTheContentAndTheCurrentRequirementsOfItsSnapshotOnce() {
        publishChangesOfEveryShape();

        service.assessActive(world.projectId()).orElseThrow();

        assertEquals(Map.of("findUnarchivedContent", 1, "listCurrentRequirementVersions", 1), reads);
    }

    @Test
    void theScenarioCoverageOfManyRequirementsAddsNoRead() {
        var specification = world.specification("auth");
        for (int index = 0; index < 20; index++) {
            RequirementId requirement = world.requirement(specification.id(), "R" + index, "shall " + index)
                    .entityVersion().content().id();
            if (index % 2 == 0) {
                world.scenario(Optional.of(requirement));
            }
        }

        QualityReport report = service.assessActive(world.projectId()).orElseThrow();

        assertEquals(10, report.scenarios().findings().size());
        assertEquals(Map.of("findUnarchivedContent", 1, "listCurrentRequirementVersions", 1), reads);
    }

    @Test
    void aReportHoldsWhatEachAnalysisSaysOfTheSnapshotOnItsOwn() {
        publishChangesOfEveryShape();
        KnowledgeSnapshotId snapshotId = world.active().id();

        QualityReport report = service.assessSnapshot(snapshotId);

        assertEquals(requirementQuality.assessSnapshot(snapshotId), report.requirements());
        assertEquals(taskQuality.assessSnapshot(snapshotId), report.tasks());
        assertEquals(acceptanceQuality.assessSnapshot(snapshotId), report.acceptance());
        assertEquals(changeCompleteness.assessSnapshot(snapshotId), report.changes());
        assertEquals(decisionQuality.assessSnapshot(snapshotId), report.decisionsAndReferences());
    }

    @Test
    void aChangeIsAssessedOnWhatItOwnsAndOnTheCriteriaOfTheRequirementsItAffects() {
        Changes changes = publishChangesOfEveryShape();

        Map<ChangeId, ChangeCompletenessAssessment> assessed = service.assessActive(world.projectId()).orElseThrow()
                .changes().changes().stream()
                .collect(Collectors.toMap(item -> item.change().id(), Function.identity()));

        ChangeCompletenessAssessment owning = assessed.get(changes.owning().id());
        assertEquals(2, owning.constraintCount());
        assertEquals(1, owning.designDecisionCount());
        assertEquals(3, owning.implementationTaskCount());
        assertEquals(QualityFactValue.TRUE, owning.lifecycleFacts().acceptanceCriteriaDefined());

        ChangeCompletenessAssessment throughRequirement = assessed.get(changes.throughRequirement().id());
        assertEquals(0, throughRequirement.constraintCount());
        assertEquals(0, throughRequirement.designDecisionCount());
        assertEquals(0, throughRequirement.implementationTaskCount());
        assertEquals(QualityFactValue.TRUE, throughRequirement.lifecycleFacts().acceptanceCriteriaDefined());

        assertEquals(QualityFactValue.FALSE,
                assessed.get(changes.withoutCriterion().id()).lifecycleFacts().acceptanceCriteriaDefined(),
                "the affected requirement is known and carries no criterion");
        assertEquals(QualityFactValue.UNAVAILABLE,
                assessed.get(changes.unlinked().id()).lifecycleFacts().acceptanceCriteriaDefined(),
                "without an affected requirement the absence of a criterion is not observed");
    }

    private record Changes(
            ChangeProposal owning,
            ChangeProposal throughRequirement,
            ChangeProposal withoutCriterion,
            ChangeProposal unlinked) {
    }

    private Changes publishChangesOfEveryShape() {
        var specification = world.specification("auth");
        RequirementId verified = world.requirement(specification.id(), "R1", "shall login")
                .entityVersion().content().id();
        RequirementId bare = world.requirement(specification.id(), "R2", "shall logout")
                .entityVersion().content().id();
        Changes changes = new Changes(
                world.change("owning"), world.change("through-requirement"),
                world.change("without-criterion"), world.change("unlinked"));
        ChangeId owning = changes.owning().id();
        world.constraint(owning);
        world.constraint(owning);
        world.decision(owning);
        world.task(owning);
        world.task(owning);
        world.task(owning);
        world.criterion(Optional.empty(), Optional.of(owning));
        world.criterion(Optional.of(verified), Optional.empty());
        affects(changes.throughRequirement(), verified);
        affects(changes.withoutCriterion(), bare);
        return changes;
    }

    private void affects(ChangeProposal change, RequirementId requirement) {
        world.link(ref(TraceabilityEntityKind.CHANGE, change.id().value()), TraceabilityRelationType.AFFECTS,
                ref(TraceabilityEntityKind.REQUIREMENT, requirement.value()));
    }

    private <T> T counting(Class<T> port, T delegate) {
        return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port},
                (proxy, method, arguments) -> {
                    reads.merge(method.getName(), 1, Integer::sum);
                    try {
                        return method.invoke(delegate, arguments);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                }));
    }
}
