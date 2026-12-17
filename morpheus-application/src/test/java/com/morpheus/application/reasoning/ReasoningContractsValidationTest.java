package com.morpheus.application.reasoning;

import com.morpheus.application.reasoning.ReasoningContracts.AdapterExecution;
import com.morpheus.application.reasoning.ReasoningContracts.AdapterRequest;
import com.morpheus.application.reasoning.ReasoningContracts.AdapterResult;
import com.morpheus.application.reasoning.ReasoningContracts.AdapterStatus;
import com.morpheus.application.reasoning.ReasoningContracts.Claim;
import com.morpheus.application.reasoning.ReasoningContracts.ClaimKind;
import com.morpheus.application.reasoning.ReasoningContracts.Confidence;
import com.morpheus.application.reasoning.ReasoningContracts.ConfidenceBand;
import com.morpheus.application.reasoning.ReasoningContracts.Evidence;
import com.morpheus.application.reasoning.ReasoningContracts.EvidenceKind;
import com.morpheus.application.reasoning.ReasoningContracts.Request;
import com.morpheus.application.reasoning.ReasoningContracts.Result;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReasoningContractsValidationTest {
    private static Evidence fact(String id) {
        return new Evidence(id, EvidenceKind.PUBLISHED_FACT, "subject", "statement", Map.of());
    }

    private static Claim claim(String id, ClaimKind kind, String evidenceId) {
        return new Claim(id, kind, "statement", Confidence.of(0.5d), List.of(evidenceId), "adapter", Map.of());
    }

    private static String message(Runnable construction) {
        return assertThrows(IllegalArgumentException.class, construction::run).getMessage();
    }

    @Test
    void aConfidenceScoreFixesItsBandAtEveryBoundary() {
        assertEquals(ConfidenceBand.VERY_LOW, Confidence.of(0.0d).band());
        assertEquals(ConfidenceBand.VERY_LOW, Confidence.of(0.19d).band());
        assertEquals(ConfidenceBand.LOW, Confidence.of(0.20d).band());
        assertEquals(ConfidenceBand.MEDIUM, Confidence.of(0.40d).band());
        assertEquals(ConfidenceBand.HIGH, Confidence.of(0.65d).band());
        assertEquals(ConfidenceBand.VERY_HIGH, Confidence.of(0.85d).band());
        assertEquals(ConfidenceBand.VERY_HIGH, Confidence.of(1.0d).band());
    }

    @Test
    void aConfidenceWhoseBandDisagreesWithItsScoreIsRefused() {
        assertEquals("confidence band does not match score",
                message(() -> new Confidence(0.9d, ConfidenceBand.LOW)));
    }

    @Test
    void aConfidenceScoreOutsideZeroToOneOrNotFiniteIsRefused() {
        String expected = "confidence score must be finite and between 0.0 and 1.0";
        assertEquals(expected, message(() -> Confidence.of(-0.01d)));
        assertEquals(expected, message(() -> Confidence.of(1.01d)));
        assertEquals(expected, message(() -> Confidence.of(Double.NaN)));
        assertEquals(expected, message(() -> Confidence.of(Double.POSITIVE_INFINITY)));
    }

    @Test
    void anEvidenceTrimsItsTextAndKeepsAnImmutableProvenance() {
        Map<String, String> provenance = new LinkedHashMap<>();
        provenance.put(" origin ", " file ");
        Evidence evidence = new Evidence(" e1 ", EvidenceKind.OBSERVATION, " s ", " text ", provenance);

        assertEquals("e1", evidence.id());
        assertEquals("s", evidence.subject());
        assertEquals("text", evidence.statement());
        assertEquals(Map.of("origin", "file"), evidence.provenance());
        provenance.put("later", "change");
        assertEquals(1, evidence.provenance().size());
    }

    @Test
    void anEvidenceWithABlankIdIsRefusedByName() {
        assertEquals("evidence id must not be blank",
                message(() -> new Evidence("  ", EvidenceKind.OBSERVATION, "s", "t", Map.of())));
    }

    @Test
    void anEvidenceStatementPastTheLimitIsRefusedByName() {
        String tooLong = "x".repeat(ReasoningContracts.MAX_STATEMENT_CHARS + 1);

        assertEquals("evidence statement exceeds " + ReasoningContracts.MAX_STATEMENT_CHARS + " characters",
                message(() -> new Evidence("e", EvidenceKind.OBSERVATION, "s", tooLong, Map.of())));
    }

    @Test
    void anEvidenceProvenanceWithABlankValueOrTooManyEntriesIsRefused() {
        assertEquals("evidence provenance value must not be blank",
                message(() -> new Evidence("e", EvidenceKind.OBSERVATION, "s", "t", Map.of("k", " "))));
        Map<String, String> many = new LinkedHashMap<>();
        for (int index = 0; index <= ReasoningContracts.MAX_PROVENANCE_ENTRIES; index++) {
            many.put("key" + index, "value");
        }
        assertEquals("evidence provenance exceeds " + ReasoningContracts.MAX_PROVENANCE_ENTRIES + " entries",
                message(() -> new Evidence("e", EvidenceKind.OBSERVATION, "s", "t", many)));
    }

    @Test
    void aProvenanceWithTwoKeysThatTrimToTheSameKeyIsRefused() {
        Map<String, String> clashing = new LinkedHashMap<>();
        clashing.put("origin", "a");
        clashing.put(" origin", "b");

        assertEquals("evidence provenance contains duplicate normalized key: origin",
                message(() -> new Evidence("e", EvidenceKind.OBSERVATION, "s", "t", clashing)));
    }

    @Test
    void aClaimNeedsAtLeastOneEvidenceReference() {
        assertEquals("claim evidence ids size must be between 1 and " + ReasoningContracts.MAX_EVIDENCE_REFERENCES,
                message(() -> new Claim("c", ClaimKind.INFERENCE, "s", Confidence.of(0.5d), List.of(), "a", Map.of())));
    }

    @Test
    void aClaimRefusesADuplicateEvidenceReference() {
        assertEquals("claim evidence ids contains duplicate value: e1",
                message(() -> new Claim("c", ClaimKind.HEURISTIC, "s", Confidence.of(0.5d),
                        List.of("e1", " e1"), "a", Map.of())));
    }

    @Test
    void aClaimWithoutAnAdapterIsRefusedByName() {
        assertEquals("adapter id must not be blank",
                message(() -> new Claim("c", ClaimKind.SUGGESTION, "s", Confidence.of(0.5d),
                        List.of("e1"), " ", Map.of())));
    }

    @Test
    void aRequestBoundsItsClaimBudgetOnBothSides() {
        String expected = "maxClaims must be between 1 and " + ReasoningContracts.MAX_CLAIMS;
        assertEquals(expected, message(() -> new Request("q", List.of(), List.of(), Map.of(), 0)));
        assertEquals(expected, message(() ->
                new Request("q", List.of(), List.of(), Map.of(), ReasoningContracts.MAX_CLAIMS + 1)));
        assertEquals(1, new Request("q", List.of(), List.of(), Map.of(), 1).maxClaims());
    }

    @Test
    void aRequestBoundsItsAdaptersAndRefusesADuplicateAdapter() {
        List<String> tooMany = new ArrayList<>();
        for (int index = 0; index <= ReasoningContracts.MAX_ADAPTERS; index++) {
            tooMany.add("adapter" + index);
        }
        assertEquals("adapter ids size must be between 0 and " + ReasoningContracts.MAX_ADAPTERS,
                message(() -> new Request("q", List.of(), tooMany, Map.of(), 1)));
        assertEquals("adapter ids contains duplicate value: a",
                message(() -> new Request("q", List.of(), List.of("a", "a"), Map.of(), 1)));
    }

    @Test
    void aRequestRefusesANullEvidenceItemAndABlankQuestion() {
        List<Evidence> withNull = new ArrayList<>();
        withNull.add(null);
        assertEquals("evidence item",
                assertThrows(NullPointerException.class, () -> new Request("q", withNull, List.of(), Map.of(), 1))
                        .getMessage());
        assertEquals("reasoning question must not be blank",
                message(() -> new Request(" ", List.of(), List.of(), Map.of(), 1)));
    }

    @Test
    void aFactsOnlyRequestNamesNoAdapterAndAsksForTheMaximumOfClaims() {
        Request request = new Request("  what holds?  ", List.of(fact("e1")), List.of(), Map.of(), ReasoningContracts.MAX_CLAIMS);

        assertEquals("what holds?", request.question());
        assertTrue(request.adapterIds().isEmpty());
        assertTrue(request.parameters().isEmpty());
        assertEquals(ReasoningContracts.MAX_CLAIMS, request.maxClaims());
    }

    @Test
    void anAdapterRequestBoundsItsClaimBudgetWithItsOwnMessage() {
        assertEquals("adapter maxClaims must be between 1 and " + ReasoningContracts.MAX_CLAIMS,
                message(() -> new AdapterRequest("q", List.of(), Map.of(), 0)));
    }

    @Test
    void anAdapterResultKeepsItsClaimsImmutableAndEmptyIsEmpty() {
        assertTrue(AdapterResult.empty().claims().isEmpty());
        assertTrue(AdapterResult.empty().metadata().isEmpty());
        List<Claim> claims = new ArrayList<>(List.of(claim("c1", ClaimKind.INFERENCE, "e1")));
        AdapterResult result = new AdapterResult(claims, null);
        claims.clear();

        assertEquals(1, result.claims().size());
    }

    @Test
    void aFailedExecutionCannotAcceptClaims() {
        assertEquals("failed adapter execution cannot accept claims",
                message(() -> new AdapterExecution("a", AdapterStatus.FAILED, 1, "boom", Map.of())));
        assertEquals("", new AdapterExecution("a", AdapterStatus.FAILED, 0, null, Map.of()).message());
    }

    @Test
    void anExecutionRefusesANegativeOrOversizedAcceptedCount() {
        assertEquals("acceptedClaims out of range",
                message(() -> new AdapterExecution("a", AdapterStatus.SUCCEEDED, -1, "", Map.of())));
        assertEquals("acceptedClaims out of range", message(() ->
                new AdapterExecution("a", AdapterStatus.SUCCEEDED, ReasoningContracts.MAX_CLAIMS + 1, "", Map.of())));
    }

    @Test
    void aResultIsNotAssistedWithoutClaimsAndAssistedWithOne() {
        Evidence fact = fact("e1");
        Result factsOnly = new Result("q", List.of(fact), List.of(fact), List.of(), List.of(), List.of(),
                List.of(), false, false);
        assertFalse(factsOnly.assisted());

        Claim inference = claim("c1", ClaimKind.INFERENCE, "e1");
        Result assisted = new Result("q", List.of(fact), List.of(fact), List.of(inference), List.of(), List.of(),
                List.of(), true, false);
        assertTrue(assisted.assisted());
        assertEquals(List.of(inference), assisted.inferences());
    }

    @Test
    void aResultThatIsAssistedWithoutClaimsOrClaimsWithoutTheFlagIsRefused() {
        Evidence fact = fact("e1");
        assertEquals("assisted must reflect the presence of accepted assisted claims", message(() ->
                new Result("q", List.of(fact), List.of(fact), List.of(), List.of(), List.of(), List.of(), true, false)));
        Claim heuristic = claim("c1", ClaimKind.HEURISTIC, "e1");
        assertEquals("assisted must reflect the presence of accepted assisted claims", message(() ->
                new Result("q", List.of(fact), List.of(fact), List.of(), List.of(heuristic), List.of(),
                        List.of(), false, false)));
    }

    @Test
    void aResultNeverReportsAMutation() {
        assertEquals("reasoning results are read-only and cannot report mutation", message(() ->
                new Result("q", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), false, true)));
    }

    @Test
    void aResultListsAsFactsExactlyTheEvidenceThatIsPublishedFact() {
        Evidence published = fact("e1");
        Evidence observation = new Evidence("e2", EvidenceKind.OBSERVATION, "s", "t", Map.of());

        assertEquals("facts must exactly match PUBLISHED_FACT evidence", message(() ->
                new Result("q", List.of(published, observation), List.of(published, observation), List.of(),
                        List.of(), List.of(), List.of(), false, false)));
        Result accepted = new Result("q", List.of(published, observation), List.of(published), List.of(),
                List.of(), List.of(), List.of(), false, false);
        assertEquals(List.of(published), accepted.facts());
    }

    @Test
    void aResultRefusesAClaimUnderTheWrongKindAndAClaimCitingUnknownEvidence() {
        Evidence fact = fact("e1");
        Claim suggestion = claim("c1", ClaimKind.SUGGESTION, "e1");
        assertEquals("inferences contains a claim with a different kind", message(() ->
                new Result("q", List.of(fact), List.of(fact), List.of(suggestion), List.of(), List.of(),
                        List.of(), true, false)));
        Claim dangling = claim("c2", ClaimKind.SUGGESTION, "missing");
        assertEquals("claim c2 cites unknown result evidence: missing", message(() ->
                new Result("q", List.of(fact), List.of(fact), List.of(), List.of(), List.of(dangling),
                        List.of(), true, false)));
    }

    @Test
    void aResultRefusesTwoEvidenceItemsWithTheSameId() {
        Evidence first = fact("e1");

        assertEquals("duplicate evidence id in result: e1", message(() ->
                new Result("q", List.of(first, first), List.of(first, first), List.of(), List.of(), List.of(),
                        List.of(), false, false)));
    }
}
