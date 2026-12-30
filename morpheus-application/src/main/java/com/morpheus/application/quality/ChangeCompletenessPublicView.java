package com.morpheus.application.quality;

import com.morpheus.application.foundation.PayloadMap;

import java.util.Map;

/**
 * The completeness of a change as HTTP and MCP answer it: its status, and the conditions that may block it. The
 * lifecycle state is never deduced from the content, so it is written {@code UNAVAILABLE}; a finding without a confidence
 * has the empty string.
 */
public final class ChangeCompletenessPublicView {
    private ChangeCompletenessPublicView() {
    }

    public static Map<String, Object> status(ActiveChangeCompleteness completeness) {
        ChangeCompletenessAssessment assessment = completeness.assessment();
        return PayloadMap.of(
                "snapshotId", completeness.snapshotId().toString(),
                "changeId", assessment.change().id().toString(),
                "status", "UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT",
                "lifecycleState", "UNAVAILABLE",
                "observableFacts", facts(assessment.lifecycleFacts()),
                "reason", "Published snapshot content does not persist an explicit ChangeLifecycle state; MORPHEUS does not infer it.");
    }

    public static Map<String, Object> blockingConditions(ActiveChangeCompleteness completeness) {
        ChangeCompletenessAssessment assessment = completeness.assessment();
        return PayloadMap.of(
                "snapshotId", completeness.snapshotId().toString(),
                "changeId", assessment.change().id().toString(),
                "currentRequirementCount", assessment.currentRequirementCount(),
                "constraintCount", assessment.constraintCount(),
                "designDecisionCount", assessment.designDecisionCount(),
                "implementationTaskCount", assessment.implementationTaskCount(),
                "observableFacts", facts(assessment.lifecycleFacts()),
                "unavailableFacts", assessment.lifecycleFacts().unavailableFacts(),
                "findings", assessment.findings().stream().map(ChangeCompletenessPublicView::finding).toList());
    }

    private static Map<String, Object> facts(ChangeLifecycleFactAssessment facts) {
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

    private static Map<String, Object> finding(QualityFinding finding) {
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
