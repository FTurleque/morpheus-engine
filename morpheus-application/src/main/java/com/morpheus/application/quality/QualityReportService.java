package com.morpheus.application.quality;

import com.morpheus.application.store.ExternalReferenceStore;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Aggregates validated M6 snapshot analyses without reimplementing their rules. */
public final class QualityReportService {
    private final SpecificationKnowledgeStore snapshotStore;
    private final RequirementQualityService requirementQuality;
    private final TaskQualityService taskQuality;
    private final AcceptanceQualityService acceptanceQuality;
    private final ChangeCompletenessService changeCompleteness;
    private final DecisionReferenceQualityService decisionReferenceQuality;
    private final ScenarioQualityService scenarioQuality = new ScenarioQualityService();

    public QualityReportService(
            SpecificationKnowledgeStore snapshotStore,
            RequirementQualityService requirementQuality,
            TaskQualityService taskQuality,
            AcceptanceQualityService acceptanceQuality,
            ChangeCompletenessService changeCompleteness,
            DecisionReferenceQualityService decisionReferenceQuality) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.requirementQuality = Objects.requireNonNull(requirementQuality, "requirementQuality");
        this.taskQuality = Objects.requireNonNull(taskQuality, "taskQuality");
        this.acceptanceQuality = Objects.requireNonNull(acceptanceQuality, "acceptanceQuality");
        this.changeCompleteness = Objects.requireNonNull(changeCompleteness, "changeCompleteness");
        this.decisionReferenceQuality = Objects.requireNonNull(decisionReferenceQuality, "decisionReferenceQuality");
    }

    /** The report over one set of stores: every analysis it aggregates reads the same ones. */
    public static QualityReportService fromStores(
            SpecificationKnowledgeStore snapshots,
            VersionedRequirementStore requirements,
            SnapshotBusinessContentStore content,
            TraceabilityStore traceability,
            ExternalReferenceStore externalReferences) {
        return new QualityReportService(
                snapshots,
                new RequirementQualityService(snapshots, requirements, traceability),
                new TaskQualityService(snapshots, content, requirements, traceability),
                new AcceptanceQualityService(snapshots, content),
                new ChangeCompletenessService(snapshots, content, requirements, traceability),
                new DecisionReferenceQualityService(
                        snapshots, content, requirements, traceability, externalReferences));
    }

    public Optional<QualityReport> assessActive(ProjectSpecificationId projectId) {
        Objects.requireNonNull(projectId, "projectId");
        return snapshotStore.activeSnapshot(projectId).map(this::assessPublished);
    }

    /**
     * Assesses a published snapshot the caller already holds, so that a caller which needs the report of the ACTIVE
     * snapshot beside other reads of it names that snapshot once.
     */
    public QualityReport assess(KnowledgeSnapshotMetadata snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        requirePublished(snapshot);
        return assessPublished(snapshot);
    }

    public QualityReport assessSnapshot(KnowledgeSnapshotId snapshotId) {
        Objects.requireNonNull(snapshotId, "snapshotId");
        KnowledgeSnapshotMetadata snapshot = snapshotStore.findSnapshot(snapshotId)
                .orElseThrow(() -> new KnowledgeStoreException("unknown knowledge snapshot: " + snapshotId));
        requirePublished(snapshot);
        return assessPublished(snapshot);
    }

    private QualityReport assessPublished(KnowledgeSnapshotMetadata snapshot) {
        PublishedSnapshotReadings readings = decisionReferenceQuality.read(snapshot);
        SnapshotBusinessContent content = readings.content();
        Set<DomainIdentity> currentRequirements = readings.currentRequirementIdentities();
        RequirementTraceabilityCoverage requirements =
                requirementQuality.assess(snapshot, readings.currentRequirements());
        RequirementScenarioCoverage scenarios = scenarioQuality.assess(readings);
        TaskRequirementCoverage tasks = taskQuality.assess(snapshot, content, currentRequirements);
        AcceptanceCoverageAssessment acceptance = acceptanceQuality.assess(snapshot, content);
        ChangeCompletenessReport changes = changeCompleteness.assess(snapshot, content, currentRequirements);
        DecisionReferenceQualityReport decisionsAndReferences = decisionReferenceQuality.assess(readings);

        List<QualityFinding> findings = QualityReport.expectedFindings(
                requirements,
                scenarios,
                tasks,
                acceptance,
                changes,
                decisionsAndReferences);

        QualityReportMetrics metrics = new QualityReportMetrics(
                findings.size(),
                requirements.totalRequirements(),
                requirements.linkedRequirements(),
                requirements.orphanRequirements(),
                requirements.coverageRatio(),
                scenarios.totalScenarios(),
                scenarios.requirementsWithScenario(),
                tasks.totalTasks(),
                tasks.coveredTasks(),
                tasks.uncoveredTasks(),
                tasks.coverageRatio(),
                acceptance.status(),
                changes.changes().size(),
                decisionsAndReferences.decisions().size(),
                decisionsAndReferences.externalReferences().size(),
                countByCode(findings),
                countBySeverity(findings),
                countByEvidenceKind(findings));

        return new QualityReport(
                snapshot,
                requirements,
                scenarios,
                tasks,
                acceptance,
                changes,
                decisionsAndReferences,
                LifecycleQualityAggregationStatus.REQUIRES_EXPLICIT_LIFECYCLE_INPUT,
                metrics,
                findings);
    }

    private Map<QualityFindingCode, Integer> countByCode(List<QualityFinding> findings) {
        EnumMap<QualityFindingCode, Integer> counts = new EnumMap<>(QualityFindingCode.class);
        findings.forEach(finding -> counts.merge(finding.code(), 1, Integer::sum));
        return counts;
    }

    private Map<DiagnosticSeverity, Integer> countBySeverity(List<QualityFinding> findings) {
        EnumMap<DiagnosticSeverity, Integer> counts = new EnumMap<>(DiagnosticSeverity.class);
        findings.forEach(finding -> counts.merge(finding.severity(), 1, Integer::sum));
        return counts;
    }

    private Map<QualityEvidenceKind, Integer> countByEvidenceKind(List<QualityFinding> findings) {
        EnumMap<QualityEvidenceKind, Integer> counts = new EnumMap<>(QualityEvidenceKind.class);
        findings.forEach(finding -> counts.merge(finding.evidenceKind(), 1, Integer::sum));
        return counts;
    }

    private void requirePublished(KnowledgeSnapshotMetadata snapshot) {
        if (snapshot.state() != KnowledgeSnapshotState.ACTIVE
                && snapshot.state() != KnowledgeSnapshotState.RETIRED) {
            throw new KnowledgeStoreException(
                    "quality report requires an ACTIVE or RETIRED snapshot: "
                            + snapshot.id() + " is " + snapshot.state());
        }
    }
}
