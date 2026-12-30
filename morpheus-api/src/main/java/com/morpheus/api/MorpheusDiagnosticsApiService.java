package com.morpheus.api;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.quality.ChangeCompletenessAssessment;
import com.morpheus.application.quality.ChangeCompletenessReport;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.QualityFinding;
import com.morpheus.application.quality.QualityReport;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportView;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.lang.Object;
import java.lang.String;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/** Owns project quality diagnostics and change completeness API views. */
public final class MorpheusDiagnosticsApiService {
    private final Path databasePath;
    private final OperationalRecorder recorder;

    MorpheusDiagnosticsApiService(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public Map<String, Object> changeStatus(String projectIdValue, String changeIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        ChangeId changeId = ChangeId.parse(changeIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            ChangeCompletenessReport report = activeReport(runtime, projectId);
            ChangeCompletenessAssessment assessment = completeness(runtime, report, changeId);
            return PayloadMap.of(
                    "snapshotId", report.snapshot().id().toString(),
                    "changeId", changeId.toString(),
                    "status", "UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT",
                    "lifecycleState", "UNAVAILABLE",
                    "observableFacts", lifecycleFacts(assessment),
                    "reason", "Published snapshot content does not persist an explicit ChangeLifecycle state; MORPHEUS does not infer it.");
        }
    }

    public Map<String, Object> blockingConditions(String projectIdValue, String changeIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        ChangeId changeId = ChangeId.parse(changeIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            ChangeCompletenessReport report = activeReport(runtime, projectId);
            ChangeCompletenessAssessment assessment = completeness(runtime, report, changeId);
            return PayloadMap.of(
                    "snapshotId", report.snapshot().id().toString(),
                    "changeId", changeId.toString(),
                    "currentRequirementCount", assessment.currentRequirementCount(),
                    "constraintCount", assessment.constraintCount(),
                    "designDecisionCount", assessment.designDecisionCount(),
                    "implementationTaskCount", assessment.implementationTaskCount(),
                    "observableFacts", lifecycleFacts(assessment),
                    "unavailableFacts", assessment.lifecycleFacts().unavailableFacts(),
                    "findings", assessment.findings().stream().map(this::finding).toList());
        }
    }

    public CompactQualityReportView diagnostics(String projectIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            runtime.projects().requireActiveSnapshot(projectId);
            QualityReport report = QualityReportService.fromStores(
                    runtime.snapshots(), runtime.requirements(), runtime.content(), runtime.traceability(),
                    runtime.externalReferences())
                    .assessActive(projectId)
                    .orElseThrow();
            return new CompactQualityReportService().view(report);
        }
    }

    /** The changes assessed on the snapshot that is ACTIVE when they are read: the answer names that snapshot. */
    private ChangeCompletenessReport activeReport(ApiRuntime runtime, ProjectSpecificationId projectId) {
        runtime.projects().requireActiveSnapshot(projectId);
        return new ChangeCompletenessService(
                runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability())
                .assessActive(projectId)
                .orElseThrow();
    }

    private ChangeCompletenessAssessment completeness(
            ApiRuntime runtime, ChangeCompletenessReport report, ChangeId changeId) {
        return report.changes().stream()
                .filter(item -> item.change().id().equals(changeId))
                .findFirst()
                .orElseThrow(() -> ProjectEntityNotFoundException.change(changeId, runtime.content(), report.snapshot().id()));
    }

    private Object lifecycleFacts(ChangeCompletenessAssessment assessment) {
        var facts = assessment.lifecycleFacts();
        return PayloadMap.of(
                "requirementsIdentified", facts.requirementsIdentified().name(),
                "criticalConstraintsKnown", facts.criticalConstraintsKnown().name(),
                "acceptanceCriteriaDefined", facts.acceptanceCriteriaDefined().name(),
                "designRequired", facts.designRequired().name(),
                "designDecisionsAvailable", facts.designDecisionsAvailable().name(),
                "planPresent", facts.planPresent().name(),
                "knownBlocker", facts.knownBlocker().name(),
                "blockingAcceptanceCriterionFailed", facts.blockingAcceptanceCriterionFailed().name(),
                "blockingAcceptanceCriterionUnverified", facts.blockingAcceptanceCriterionUnverified().name());
    }

    private Object finding(QualityFinding finding) {
        return PayloadMap.of(
                "code", finding.code().name(),
                "severity", finding.severity().name(),
                "evidenceKind", finding.evidenceKind().name(),
                "subjectKind", finding.subject().kind().name(),
                "subjectId", finding.subject().identity().toString(),
                "message", finding.message(),
                "details", finding.details(),
                "confidence", finding.confidence().map(Object::toString).orElse(""),
                "evidenceIds", finding.evidenceIds().stream().map(Object::toString).toList());
    }
}
