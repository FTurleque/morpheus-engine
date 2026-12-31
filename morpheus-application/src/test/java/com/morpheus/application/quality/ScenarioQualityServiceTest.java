package com.morpheus.application.quality;

import com.morpheus.application.quality.compact.CompactQualityReportService;
import com.morpheus.application.query.PublishedSnapshotWorld;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.temporal.TemporalState;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.morpheus.application.query.PublishedSnapshotWorld.ref;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a quality report says of the link between requirements and scenarios: which CURRENT requirement no scenario of
 * the same snapshot references, which share is referenced, and when that share is not a measurement.
 */
class ScenarioQualityServiceTest {
    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();
    private final SpecificationId specification = world.specification("auth").id();

    @Test
    void theOneRequirementOfThreeWithoutAScenarioIsTheOneFindingAndItIsNamed() {
        scenarioOf(requirement("R1"));
        Requirement bare = requirement("R2");
        scenarioOf(requirement("R3"));

        QualityReport report = report();

        List<QualityFinding> findings = scenarioFindings(report);
        assertEquals(1, findings.size());
        QualityFinding finding = findings.getFirst();
        assertEquals(ref(TraceabilityEntityKind.REQUIREMENT, bare.id().value()), finding.subject());
        assertEquals(DiagnosticSeverity.INFO, finding.severity());
        assertEquals(QualityEvidenceKind.DETERMINISTIC, finding.evidenceKind());
        assertEquals(Map.of(
                "requirementId", bare.id().toString(),
                "requirementTitle", "Requirement R2",
                "specificationId", specification.toString(),
                "snapshotId", world.active().id().toString()), finding.details());
        assertEquals(List.of(bare.provenance().evidenceId()), finding.evidenceIds());
        assertEquals(1, report.metrics().findingsByCode().get(QualityFindingCode.REQUIREMENT_WITHOUT_SCENARIO));
    }

    @Test
    void theFindingsFollowTheIdentityOfTheirRequirement() {
        scenarioOf(requirement("R1"));
        Requirement second = requirement("R2");
        Requirement third = requirement("R3");

        assertEquals(List.of(second.id().value(), third.id().value()),
                scenarioFindings(report()).stream().map(finding -> finding.subject().identity()).toList());
    }

    @Test
    void aSnapshotWhoseRequirementsAllHaveAScenarioHasNoFindingAndAFullCoverage() {
        Requirement twice = requirement("R1");
        scenarioOf(twice);
        scenarioOf(twice);
        scenarioOf(requirement("R2"));

        QualityReport report = report();

        assertEquals(List.of(), scenarioFindings(report));
        assertCoverage(report, CoverageRatioStatus.MEASURED, Optional.of(1.0));
        assertEquals(3, report.metrics().totalScenarios());
        assertEquals(2, report.metrics().requirementsWithScenario());
    }

    @Test
    void threeRequirementsOfFourWithAScenarioAreThreeQuarters() {
        scenarioOf(requirement("R1"));
        scenarioOf(requirement("R2"));
        scenarioOf(requirement("R3"));
        requirement("R4");

        assertCoverage(report(), CoverageRatioStatus.MEASURED, Optional.of(0.75));
    }

    @Test
    void aScenarioThatReferencesNoCurrentRequirementCoversNone() {
        requirement("R1");
        Requirement proposed = world.requirementIn(
                        world.active().id(), specification, "R2", "shall change", TemporalState.PROPOSED)
                .entityVersion().content();
        scenarioOf(proposed);
        world.scenario(Optional.empty());

        QualityReport report = report();

        assertEquals(1, scenarioFindings(report).size());
        assertCoverage(report, CoverageRatioStatus.MEASURED, Optional.of(0.0));
    }

    @Test
    void aScenarioOfARetiredSnapshotDoesNotCoverTheRequirementInTheActiveOne() {
        Requirement covered = requirement("R1");
        Requirement onceCovered = requirement("R2");
        KnowledgeSnapshotId retired = world.snapshot(KnowledgeSnapshotState.RETIRED).id();
        scenarioOf(onceCovered);
        world.withContentOf(retired);
        SnapshotBusinessContent retiredContent = world.content();
        world.withContentOf(world.active().id());
        SnapshotBusinessContent seen = world.content();
        SnapshotBusinessContent activeContent = new SnapshotBusinessContent(
                seen.snapshotId(), seen.specificationVersionId(), seen.specifications(),
                List.of(world.scenario(Optional.of(covered.id()))), List.of(), List.of(), List.of(), List.of(),
                List.of(), seen.evidence(), 0, RequirementHistory.none());

        QualityReport report = report(contents(retiredContent, activeContent));

        assertEquals(List.of(onceCovered.id().value()),
                scenarioFindings(report).stream().map(finding -> finding.subject().identity()).toList());
    }

    @Test
    void withoutARequirementThePopulationIsEmptyAndNoRatioIsGiven() {
        world.scenario(Optional.empty());

        QualityReport report = report();

        assertEquals(List.of(), scenarioFindings(report));
        assertCoverage(report, CoverageRatioStatus.UNDEFINED_EMPTY_POPULATION, Optional.empty());
    }

    @Test
    void withoutAnObservedScenarioTheCoverageIsNotMeasuredAndNoRequirementIsBlamed() {
        requirement("R1");
        requirement("R2");

        QualityReport report = report();

        assertEquals(List.of(), scenarioFindings(report));
        assertCoverage(report, CoverageRatioStatus.NO_SCENARIO_OBSERVED, Optional.empty());
        String json = new CompactQualityReportService().toJson(report);
        assertTrue(json.contains("\"scenarioCoverageRatio\":null,\"scenarioCoverageStatus\":\"NO_SCENARIO_OBSERVED\""), json);
    }

    @Test
    void scenariosLeaveTheAcceptanceCoverageWithoutCriteria() {
        scenarioOf(requirement("R1"));

        QualityReport report = report();

        assertEquals(AcceptanceCoverageStatus.NO_CRITERIA, report.metrics().acceptanceCoverageStatus());
        assertEquals(List.of(), report.acceptance().findings());
        assertCoverage(report, CoverageRatioStatus.MEASURED, Optional.of(1.0));
    }

    @Test
    void aCriterionKeepsItsOwnFindingWhetherItsRequirementHasAScenarioOrNot() {
        Requirement requirement = requirement("R1");
        world.criterion(Optional.of(requirement.id()), Optional.empty());
        List<QualityFinding> before = report().acceptance().findings();

        scenarioOf(requirement);

        assertEquals(1, before.size());
        assertEquals(before, report().acceptance().findings());
        assertEquals(AcceptanceCoverageStatus.EVALUATED, report().metrics().acceptanceCoverageStatus());
    }

    @Test
    void aCoverageThatContradictsItsCountsIsRefused() {
        IllegalArgumentException tooMany = assertThrows(IllegalArgumentException.class,
                () -> new RequirementScenarioCoverage(world.active(), 1, 3, 2, List.of()));
        assertEquals("requirements with a scenario must be between 0 and the smaller of the two totals", tooMany.getMessage());

        IllegalArgumentException unnamed = assertThrows(IllegalArgumentException.class,
                () -> new RequirementScenarioCoverage(world.active(), 2, 1, 1, List.of()));
        assertEquals("findings must be one REQUIREMENT_WITHOUT_SCENARIO per requirement without a scenario, "
                + "and none when no scenario is observed", unnamed.getMessage());
    }

    private Requirement requirement(String key) {
        return world.requirement(specification, key, "shall " + key).entityVersion().content();
    }

    private void scenarioOf(Requirement requirement) {
        world.scenario(Optional.of(requirement.id()));
    }

    private QualityReport report() {
        return report(world.contentStore());
    }

    private QualityReport report(SnapshotBusinessContentStore content) {
        return QualityReportService.fromStores(world.snapshots(), world.requirementStore(), content,
                        world.traceabilityStore(), world.referenceStore())
                .assessActive(world.projectId()).orElseThrow();
    }

    private static List<QualityFinding> scenarioFindings(QualityReport report) {
        return report.findings().stream()
                .filter(finding -> finding.code() == QualityFindingCode.REQUIREMENT_WITHOUT_SCENARIO)
                .toList();
    }

    private static void assertCoverage(QualityReport report, CoverageRatioStatus status, Optional<Double> ratio) {
        assertEquals(status, report.metrics().scenarioCoverageStatus());
        assertEquals(ratio, report.metrics().scenarioCoverageRatio());
    }

    private static SnapshotBusinessContentStore contents(SnapshotBusinessContent... published) {
        return new SnapshotBusinessContentStore() {
            @Override
            public Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId) {
                return List.of(published).stream().filter(item -> item.snapshotId().equals(snapshotId)).findFirst();
            }

            @Override
            public void putSnapshotContent(SnapshotBusinessContent content) {
                throw new UnsupportedOperationException("not read by a report");
            }
        };
    }
}
