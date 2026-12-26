package com.morpheus.application.quality;

import com.morpheus.domain.diagnostic.DiagnosticSeverity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Stable aggregate metrics over one published quality report. */
public record QualityReportMetrics(
        int totalFindings,
        int totalRequirements,
        int linkedRequirements,
        int orphanRequirements,
        double requirementCoverageRatio,
        int totalScenarios,
        int requirementsWithScenario,
        int totalTasks,
        int coveredTasks,
        int uncoveredTasks,
        double taskCoverageRatio,
        AcceptanceCoverageStatus acceptanceCoverageStatus,
        int totalChanges,
        int totalDesignDecisions,
        int totalExternalReferences,
        Map<QualityFindingCode, Integer> findingsByCode,
        Map<DiagnosticSeverity, Integer> findingsBySeverity,
        Map<QualityEvidenceKind, Integer> findingsByEvidenceKind) {

    public QualityReportMetrics {
        requireNonNegative(totalFindings, "totalFindings");
        requireNonNegative(totalRequirements, "totalRequirements");
        requireNonNegative(linkedRequirements, "linkedRequirements");
        requireNonNegative(orphanRequirements, "orphanRequirements");
        requireNonNegative(totalScenarios, "totalScenarios");
        requireNonNegative(requirementsWithScenario, "requirementsWithScenario");
        requireNonNegative(totalTasks, "totalTasks");
        requireNonNegative(coveredTasks, "coveredTasks");
        requireNonNegative(uncoveredTasks, "uncoveredTasks");
        requireNonNegative(totalChanges, "totalChanges");
        requireNonNegative(totalDesignDecisions, "totalDesignDecisions");
        requireNonNegative(totalExternalReferences, "totalExternalReferences");
        requireRatio(requirementCoverageRatio, "requirementCoverageRatio");
        requireRatio(taskCoverageRatio, "taskCoverageRatio");
        Objects.requireNonNull(acceptanceCoverageStatus, "acceptanceCoverageStatus");

        if (linkedRequirements + orphanRequirements != totalRequirements) {
            throw new IllegalArgumentException("linked + orphan must equal total requirements");
        }
        if (coveredTasks + uncoveredTasks != totalTasks) {
            throw new IllegalArgumentException("covered + uncovered must equal total tasks");
        }
        // Both ratios are 1.0 over an empty population. That is a validation filler, not a measurement: see
        // requirementCoverageStatus() and taskCoverageStatus(), which every surface reads before the ratio.
        double expectedRequirementRatio = totalRequirements == 0
                ? 1.0
                : (double) linkedRequirements / totalRequirements;
        if (Double.compare(expectedRequirementRatio, requirementCoverageRatio) != 0) {
            throw new IllegalArgumentException("requirementCoverageRatio does not match requirement counts");
        }
        double expectedTaskRatio = totalTasks == 0 ? 1.0 : (double) coveredTasks / totalTasks;
        if (Double.compare(expectedTaskRatio, taskCoverageRatio) != 0) {
            throw new IllegalArgumentException("taskCoverageRatio does not match task counts");
        }

        findingsByCode = immutableCodeCounts(findingsByCode);
        findingsBySeverity = immutableSeverityCounts(findingsBySeverity);
        findingsByEvidenceKind = immutableEvidenceKindCounts(findingsByEvidenceKind);

        if (sum(findingsByCode) != totalFindings
                || sum(findingsBySeverity) != totalFindings
                || sum(findingsByEvidenceKind) != totalFindings) {
            throw new IllegalArgumentException("finding count maps must each sum to totalFindings");
        }
    }

    /**
     * Whether {@link #requirementCoverageRatio()} measures anything. Over zero CURRENT requirements the ratio is 1.0
     * by convention; read as a coverage it would pass any threshold for a project that ingested nothing. This is the
     * single test of that condition: the policy frontier, the compact view and the CLI read it here, because a second
     * copy would drift, and the weaker copy is the one that publishes 1.0.
     */
    public CoverageRatioStatus requirementCoverageStatus() {
        return totalRequirements == 0 ? CoverageRatioStatus.UNDEFINED_EMPTY_POPULATION : CoverageRatioStatus.MEASURED;
    }

    /** Whether {@link #taskCoverageRatio()} measures anything; see {@link #requirementCoverageStatus()}. */
    public CoverageRatioStatus taskCoverageStatus() {
        return totalTasks == 0 ? CoverageRatioStatus.UNDEFINED_EMPTY_POPULATION : CoverageRatioStatus.MEASURED;
    }

    /**
     * The findings of severity WARNING and above, the ones a policy counts. An INFO finding says what the snapshot does
     * not let anyone observe, or what an author may want to know: it is reported, and it blocks nobody.
     */
    public int findingsAboveInformation() {
        return totalFindings - findingsBySeverity.getOrDefault(DiagnosticSeverity.INFO, 0);
    }

    /** Whether the share of CURRENT requirements that a scenario references is a measurement. */
    public CoverageRatioStatus scenarioCoverageStatus() {
        CoverageRatioStatus population = requirementCoverageStatus();
        return population == CoverageRatioStatus.MEASURED && totalScenarios == 0
                ? CoverageRatioStatus.NO_SCENARIO_OBSERVED
                : population;
    }

    /** The share of CURRENT requirements that a scenario references, absent when it is not a measurement. */
    public Optional<Double> scenarioCoverageRatio() {
        return scenarioCoverageStatus() == CoverageRatioStatus.MEASURED
                ? Optional.of((double) requirementsWithScenario / totalRequirements)
                : Optional.empty();
    }

    private static Map<QualityFindingCode, Integer> immutableCodeCounts(
            Map<QualityFindingCode, Integer> values) {
        Objects.requireNonNull(values, "findingsByCode");
        EnumMap<QualityFindingCode, Integer> copy = new EnumMap<>(QualityFindingCode.class);
        values.forEach((key, value) -> copy.put(
                Objects.requireNonNull(key, "findingsByCode key"),
                requirePositive(value, "findingsByCode value")));
        return Collections.unmodifiableMap(copy);
    }

    private static Map<DiagnosticSeverity, Integer> immutableSeverityCounts(
            Map<DiagnosticSeverity, Integer> values) {
        Objects.requireNonNull(values, "findingsBySeverity");
        EnumMap<DiagnosticSeverity, Integer> copy = new EnumMap<>(DiagnosticSeverity.class);
        values.forEach((key, value) -> copy.put(
                Objects.requireNonNull(key, "findingsBySeverity key"),
                requirePositive(value, "findingsBySeverity value")));
        return Collections.unmodifiableMap(copy);
    }

    private static Map<QualityEvidenceKind, Integer> immutableEvidenceKindCounts(
            Map<QualityEvidenceKind, Integer> values) {
        Objects.requireNonNull(values, "findingsByEvidenceKind");
        EnumMap<QualityEvidenceKind, Integer> copy = new EnumMap<>(QualityEvidenceKind.class);
        values.forEach((key, value) -> copy.put(
                Objects.requireNonNull(key, "findingsByEvidenceKind key"),
                requirePositive(value, "findingsByEvidenceKind value")));
        return Collections.unmodifiableMap(copy);
    }

    private static int sum(Map<?, Integer> values) {
        return values.values().stream().mapToInt(Integer::intValue).sum();
    }

    private static int requirePositive(Integer value, String name) {
        Objects.requireNonNull(value, name);
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be > 0");
        }
        return value;
    }

    private static void requireNonNegative(int value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be >= 0");
        }
    }

    private static void requireRatio(double value, String name) {
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(name + " must be finite and between 0.0 and 1.0");
        }
    }
}
