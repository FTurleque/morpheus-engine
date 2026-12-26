package com.morpheus.application.quality;

import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import com.morpheus.domain.traceability.TraceabilityEntityRef;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deterministic coverage of the CURRENT requirements of a published snapshot by its scenarios.
 *
 * <p>It holds no store: it reads what the report has already read of the snapshot, so it adds no read.</p>
 */
final class ScenarioQualityService {

    RequirementScenarioCoverage assess(PublishedSnapshotReadings readings) {
        KnowledgeSnapshotMetadata snapshot = readings.snapshot();
        Set<RequirementId> referenced = readings.content().scenarios().stream()
                .flatMap(scenario -> scenario.requirementId().stream())
                .collect(Collectors.toUnmodifiableSet());
        List<Requirement> withoutScenario = readings.currentRequirements().stream()
                .map(RequirementVersionRecord::entityVersion)
                .map(version -> version.content())
                .filter(requirement -> !referenced.contains(requirement.id()))
                .toList();

        int totalRequirements = readings.currentRequirements().size();
        int totalScenarios = readings.content().scenarios().size();
        List<QualityFinding> findings = totalScenarios == 0
                ? List.of()
                : withoutScenario.stream().map(requirement -> finding(snapshot, requirement)).toList();
        return new RequirementScenarioCoverage(
                snapshot, totalRequirements, totalScenarios, totalRequirements - withoutScenario.size(), findings);
    }

    private static QualityFinding finding(KnowledgeSnapshotMetadata snapshot, Requirement requirement) {
        return new QualityFinding(
                QualityFindingCode.REQUIREMENT_WITHOUT_SCENARIO,
                DiagnosticSeverity.INFO,
                QualityEvidenceKind.DETERMINISTIC,
                new TraceabilityEntityRef(TraceabilityEntityKind.REQUIREMENT, requirement.id().value()),
                "No scenario of this published snapshot references this requirement",
                Map.of(
                        "requirementId", requirement.id().toString(),
                        "requirementTitle", requirement.title(),
                        "specificationId", requirement.specificationId().toString(),
                        "snapshotId", snapshot.id().toString()),
                Optional.empty(),
                List.of(requirement.provenance().evidenceId()));
    }
}
