package com.morpheus.application.quality;

import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.List;
import java.util.Objects;

/**
 * Snapshot-scoped coverage of the CURRENT requirements by the scenarios that reference them.
 *
 * <p>A scenario is not an acceptance criterion: this coverage says nothing of {@link AcceptanceCoverageAssessment}.
 * Without any scenario in the snapshot nothing tells a source without scenarios from a provider that does not read
 * them, so no requirement is reported. Whether the share is a measurement is said by
 * {@link QualityReportMetrics#scenarioCoverageStatus()}.</p>
 */
public record RequirementScenarioCoverage(
        KnowledgeSnapshotMetadata snapshot,
        int totalRequirements,
        int totalScenarios,
        int requirementsWithScenario,
        List<QualityFinding> findings) {

    public RequirementScenarioCoverage {
        Objects.requireNonNull(snapshot, "snapshot");
        findings = Objects.requireNonNull(findings, "findings").stream().sorted().toList();

        if (requirementsWithScenario < 0 || requirementsWithScenario > Math.min(totalRequirements, totalScenarios)) {
            throw new IllegalArgumentException(
                    "requirements with a scenario must be between 0 and the smaller of the two totals");
        }
        int expectedFindings = totalScenarios == 0 ? 0 : totalRequirements - requirementsWithScenario;
        if (findings.size() != expectedFindings || findings.stream()
                .anyMatch(finding -> finding.code() != QualityFindingCode.REQUIREMENT_WITHOUT_SCENARIO)) {
            throw new IllegalArgumentException(
                    "findings must be one REQUIREMENT_WITHOUT_SCENARIO per requirement without a scenario, "
                            + "and none when no scenario is observed");
        }
    }
}
