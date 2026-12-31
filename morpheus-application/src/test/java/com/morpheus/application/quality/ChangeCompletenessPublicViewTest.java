package com.morpheus.application.quality;

import com.morpheus.application.query.PublishedSnapshotWorld;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.traceability.TraceabilityEntityKind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.morpheus.application.query.PublishedSnapshotWorld.ref;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ChangeCompletenessPublicViewTest {
    private static final ChangeLifecycleFactAssessment FACTS = new ChangeLifecycleFactAssessment(
            QualityFactValue.TRUE, QualityFactValue.FALSE, QualityFactValue.UNAVAILABLE, QualityFactValue.UNAVAILABLE,
            QualityFactValue.TRUE, QualityFactValue.FALSE, QualityFactValue.TRUE, QualityFactValue.FALSE,
            QualityFactValue.TRUE);

    private final PublishedSnapshotWorld world = new PublishedSnapshotWorld();
    private final ChangeProposal change = world.change("payment");

    @Test
    void theStatusSaysThatTheLifecycleStateIsUnavailableAndGivesTheObservableFacts() {
        Map<String, Object> view = ChangeCompletenessPublicView.status(completeness(List.of()));

        assertEquals(List.of("snapshotId", "changeId", "status", "lifecycleState", "observableFacts", "reason"),
                List.copyOf(view.keySet()));
        assertEquals(world.active().id().toString(), view.get("snapshotId"));
        assertEquals(change.id().toString(), view.get("changeId"));
        assertEquals("UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT", view.get("status"));
        assertEquals("UNAVAILABLE", view.get("lifecycleState"));
        assertEquals(
                "Published snapshot content does not persist an explicit ChangeLifecycle state; MORPHEUS does not infer it.",
                view.get("reason"));
        Map<?, ?> facts = (Map<?, ?>) view.get("observableFacts");
        assertEquals(List.of("requirementsIdentified", "criticalConstraintsKnown", "acceptanceCriteriaDefined",
                "designRequired", "designDecisionsAvailable", "planPresent", "knownBlocker",
                "blockingAcceptanceCriterionFailed", "blockingAcceptanceCriterionUnverified"), List.copyOf(facts.keySet()));
        assertEquals(List.of("TRUE", "FALSE", "UNAVAILABLE", "UNAVAILABLE", "TRUE", "FALSE", "TRUE", "FALSE", "TRUE"),
                List.copyOf(facts.values()));
    }

    @Test
    void theBlockingConditionsGiveTheCountsTheFactsAndTheFindings() {
        QualityFinding deterministic = finding(QualityEvidenceKind.DETERMINISTIC, Optional.empty());

        Map<String, Object> view = ChangeCompletenessPublicView.blockingConditions(completeness(List.of(deterministic)));

        assertEquals(List.of("snapshotId", "changeId", "currentRequirementCount", "constraintCount", "designDecisionCount",
                "implementationTaskCount", "observableFacts", "unavailableFacts", "findings"), List.copyOf(view.keySet()));
        assertEquals(world.active().id().toString(), view.get("snapshotId"));
        assertEquals(change.id().toString(), view.get("changeId"));
        assertEquals(List.of(1, 2, 3, 4), List.of(view.get("currentRequirementCount"), view.get("constraintCount"),
                view.get("designDecisionCount"), view.get("implementationTaskCount")));
        assertEquals(List.of("acceptanceCriteriaDefined", "designRequired"), view.get("unavailableFacts"));
        assertEquals(ChangeCompletenessPublicView.status(completeness(List.of())).get("observableFacts"),
                view.get("observableFacts"));
        Map<?, ?> finding = (Map<?, ?>) ((List<?>) view.get("findings")).getFirst();
        assertEquals(List.of("code", "severity", "evidenceKind", "subjectKind", "subjectId", "message", "details",
                "confidence", "evidenceIds"), List.copyOf(finding.keySet()));
        assertEquals(List.of("CHANGE_WITHOUT_CURRENT_REQUIREMENT", "WARNING", "DETERMINISTIC", "CHANGE",
                change.id().toString(), "message", Map.of("key", "value"), "", List.of(world.definition().id().toString())),
                List.copyOf(finding.values()));
    }

    @Test
    void aChangeWithoutFindingHasAnEmptyListAndAHeuristicOneItsConfidence() {
        assertEquals(List.of(), ChangeCompletenessPublicView.blockingConditions(completeness(List.of())).get("findings"));

        List<?> findings = (List<?>) ChangeCompletenessPublicView.blockingConditions(
                completeness(List.of(finding(QualityEvidenceKind.HEURISTIC, Optional.of(0.5))))).get("findings");

        assertEquals("0.5", ((Map<?, ?>) findings.getFirst()).get("confidence"));
    }

    private ActiveChangeCompleteness completeness(List<QualityFinding> findings) {
        return new ActiveChangeCompleteness(world.active().id(),
                new ChangeCompletenessAssessment(change, FACTS, 1, 2, 3, 4, findings));
    }

    private QualityFinding finding(QualityEvidenceKind kind, Optional<Double> confidence) {
        return new QualityFinding(QualityFindingCode.CHANGE_WITHOUT_CURRENT_REQUIREMENT, DiagnosticSeverity.WARNING, kind,
                ref(TraceabilityEntityKind.CHANGE, change.id().value()), "message", Map.of("key", "value"), confidence,
                List.of(world.definition().id()));
    }
}
