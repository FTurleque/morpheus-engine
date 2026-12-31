package com.morpheus.api.routes.owncontext;

import com.morpheus.api.transport.MorpheusHttpAllowedMethods;
import com.morpheus.api.transport.MorpheusHttpFailureResponses;
import com.morpheus.api.transport.MorpheusHttpPathParser;
import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.policy.PolicyConflictException;
import com.morpheus.application.store.KnowledgeStoreException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * What the four routers that register their own context name for themselves, and that everything they do not name is
 * answered by the family every handler shares.
 *
 * <p>A conflict of published history and a conflict of storage cannot be provoked below these routers by a request, so
 * {@link ExtensionRoutesResponseWritingParityTest} cannot pin them: they are asked here of the list each router hands
 * to the table, which is what decides their answer.</p>
 */
class OwnContextFailureMappingTest {
    private static final String PATH = "/api/v1/reasoning/analyze";

    private static final Map<String, List<MorpheusHttpFailureResponses.Mapping>> ROUTERS = Map.of(
            "policy", MorpheusPolicyHttpRoutes.OWN_FAILURES,
            "policy management", MorpheusPolicyManagementHttpRoutes.OWN_FAILURES,
            "query", MorpheusQueryHttpRoutes.OWN_FAILURES,
            "reasoning", MorpheusReasoningHttpRoutes.OWN_FAILURES);

    @Test
    void everyRouterAnswersAConflictOfPublishedHistoryAsAStateConflict() {
        ROUTERS.forEach((router, own) -> {
            MorpheusHttpFailureResponses.Answer answer =
                    table(own).answer(new PublishedHistoryException("cycle detected in published lineage"), PATH);

            assertEquals(409, answer.status(), router);
            assertEquals("STATE_CONFLICT", answer.body().error().code(), router);
            assertEquals("cycle detected in published lineage", answer.body().error().message(), router);
        });
    }

    @Test
    void everyRouterAnswersAConflictOfStorageAndOfStateAsAStateConflict() {
        ROUTERS.forEach((router, own) -> {
            MorpheusHttpFailureResponses.Answer storage = table(own).answer(new KnowledgeStoreException("store is busy"), PATH);
            MorpheusHttpFailureResponses.Answer state = table(own).answer(new IllegalStateException("state moved"), PATH);

            assertEquals(409, storage.status(), router);
            assertEquals("STATE_CONFLICT", storage.body().error().code(), router);
            assertEquals(409, state.status(), router);
            assertEquals("STATE_CONFLICT", state.body().error().code(), router);
        });
    }

    /** A policy conflict is also a refusal of state: the routers that name it answer their code, not the one of the family. */
    @Test
    void thePolicyRoutersKeepTheirOwnCodeForAStaleRevision() {
        for (String router : List.of("policy", "policy management")) {
            MorpheusHttpFailureResponses.Answer answer = table(ROUTERS.get(router))
                    .answer(new PolicyConflictException("stale policy pack revision: expected 1 but current is 2"), PATH);

            assertEquals(409, answer.status(), router);
            assertEquals("REVISION_CONFLICT", answer.body().error().code(), router);
        }
    }

    @Test
    void everyRouterAnswersAnUnforeseenFailureAsOneInternalError() {
        ROUTERS.forEach((router, own) -> {
            MorpheusHttpFailureResponses.Answer answer = table(own).answer(new ArithmeticException("boom"), PATH);

            assertEquals(500, answer.status(), router);
            assertEquals("INTERNAL_ERROR", answer.body().error().code(), router);
            assertEquals("internal MORPHEUS API error", answer.body().error().message(), router);
        });
    }

    @Test
    void theReasoningRouterNamesItsInvalidInputAndTheOthersAreAnsweredByTheFamily() {
        MorpheusHttpFailureResponses.Answer reasoning =
                table(MorpheusReasoningHttpRoutes.OWN_FAILURES).answer(new IllegalArgumentException("question is blank"), PATH);
        assertEquals(400, reasoning.status());
        assertEquals("REASONING_VALIDATION", reasoning.body().error().code());

        for (String router : List.of("policy", "policy management", "query")) {
            MorpheusHttpFailureResponses.Answer answer =
                    table(ROUTERS.get(router)).answer(new IllegalArgumentException("scopeKind must be PROJECT"), PATH);
            assertEquals("BAD_REQUEST", answer.body().error().code(), router);
        }
    }

    private static MorpheusHttpFailureResponses table(List<MorpheusHttpFailureResponses.Mapping> own) {
        return new MorpheusHttpFailureResponses(OperationalRecorder.noop(),
                new MorpheusHttpAllowedMethods(MorpheusHttpPathParser.api()), own);
    }
}
