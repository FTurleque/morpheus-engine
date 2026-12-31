package com.morpheus.api.transport;

import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.morpheus.application.query.dsl.QueryDiagnostic;
import com.morpheus.application.query.dsl.QueryValidationException;
import com.morpheus.application.query.export.QueryExportBudgetException;
import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.change.ChangeId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one place that decides which failure becomes which status and code, exercised branch by branch: the common
 * family, then the correspondences a router names for itself and the order between the two.
 *
 * <p>The 409 and 500 branches of the routers cannot be reached by a request: every exception their services raise on a
 * reachable path is caught by name before them. They are exercised here, once, on the table all the handlers share.</p>
 */
class MorpheusHttpFailureResponsesTest {
    private static final String ROUTABLE_PATH = "/api/v1/saved-views";

    private final OperationalRecorder recorder = OperationalRecorder.noop();
    private final MorpheusHttpAllowedMethods allowedMethods = new MorpheusHttpAllowedMethods(MorpheusHttpPathParser.api());
    private final MorpheusHttpFailureResponses common = new MorpheusHttpFailureResponses(recorder, allowedMethods, List.of());

    @Test
    void aNamedRefusalKeepsItsOwnStatusCodeTextAndDetails() {
        MorpheusHttpFailureResponses.Answer answer = common.answer(ApiFailure.notFound("unknown API route"), ROUTABLE_PATH);

        assertEquals(404, answer.status());
        assertEquals(new ApiErrorEnvelope("v1", new ApiError("NOT_FOUND", "unknown API route", Map.of())), answer.body());
        assertEquals(Optional.empty(), answer.allow());
    }

    @Test
    void aRefusedMethodAnnouncesTheMethodsOfTheRoute() {
        MorpheusHttpFailureResponses.Answer answer =
                common.answer(ApiFailure.methodNotAllowed("saved-views supports GET and POST"), ROUTABLE_PATH);

        assertEquals(405, answer.status());
        assertEquals("METHOD_NOT_ALLOWED", answer.body().error().code());
        assertEquals(Optional.of("GET, POST"), answer.allow());
    }

    @Test
    void aRefusedMethodOnAPathNoRouteMatchesAnnouncesNoMethod() {
        MorpheusHttpFailureResponses.Answer answer =
                common.answer(ApiFailure.methodNotAllowed("no such route"), "/api/v1/unknown");

        assertEquals(Optional.of(""), answer.allow());
    }

    @Test
    void aMalformedInputIsABadRequestWithTheFilteredText() {
        MorpheusHttpFailureResponses.Answer answer = common.answer(new IllegalArgumentException("name must not be blank"), ROUTABLE_PATH);

        assertEquals(400, answer.status());
        assertEquals(new ApiErrorEnvelope("v1", new ApiError("BAD_REQUEST", "name must not be blank", Map.of())), answer.body());
        assertEquals(Optional.empty(), answer.allow());
    }

    @Test
    void anAbsentEntityOfAProjectIsNotFoundWithItsIdentifier() {
        ChangeId absent = ChangeId.generate();

        MorpheusHttpFailureResponses.Answer answer =
                common.answer(ProjectEntityNotFoundException.change(absent, 0), ROUTABLE_PATH);

        assertEquals(404, answer.status());
        assertEquals(new ApiErrorEnvelope("v1", new ApiError("NOT_FOUND", "change not found: " + absent, Map.of())),
                answer.body());
        assertEquals(Optional.empty(), answer.allow());
    }

    @Test
    void anAbsentPolicyPackKeepsItsBadRequest() {
        MorpheusHttpFailureResponses.Answer answer =
                common.answer(new EntityNotFoundException("policy pack not found: p"), ROUTABLE_PATH);

        assertEquals(400, answer.status());
        assertEquals("BAD_REQUEST", answer.body().error().code());
    }

    @Test
    void aStorageFailureIsAStateConflict() {
        assertStateConflict(common.answer(new KnowledgeStoreException("store is busy"), ROUTABLE_PATH), "store is busy");
    }

    @Test
    void aPublishedHistoryFailureIsAStateConflict() {
        assertStateConflict(common.answer(new PublishedHistoryException("cycle detected"), ROUTABLE_PATH), "cycle detected");
    }

    @Test
    void anIllegalStateIsAStateConflict() {
        assertStateConflict(common.answer(new IllegalStateException("saved view is archived"), ROUTABLE_PATH),
                "saved view is archived");
    }

    /** A refusal of state no branch of the table names is answered by its family. */
    @Test
    void aRefusalTheTableDoesNotKnowIsAnsweredByItsFamilyAndNotCounted() {
        final class RefusalNoTransportKnows extends IllegalStateException {
            RefusalNoTransportKnows() {
                super("a refusal added to the application");
            }
        }

        assertStateConflict(common.answer(new RefusalNoTransportKnows(), ROUTABLE_PATH), "a refusal added to the application");
        assertEquals(0L, counter());
    }

    @Test
    void anUnforeseenFailureIsAnInternalErrorWithoutItsTextOrItsType() {
        MorpheusHttpFailureResponses.Answer answer =
                common.answer(new UnsupportedOperationException("source at /srv/morpheus/minos is gone"), ROUTABLE_PATH);

        assertEquals(500, answer.status());
        assertEquals(new ApiErrorEnvelope("v1",
                new ApiError("INTERNAL_ERROR", "internal MORPHEUS API error", Map.of())), answer.body());
        assertFalse(answer.body().toString().contains("/srv/"), answer.body()::toString);
        assertFalse(answer.body().toString().contains("UnsupportedOperationException"), answer.body()::toString);
    }

    @Test
    void anUnforeseenFailureIsCountedOnceAndNothingElseIs() {
        MorpheusHttpFailureResponses table = new MorpheusHttpFailureResponses(recorder, allowedMethods, List.of());

        table.answer(ApiFailure.notFound("unknown"), ROUTABLE_PATH);
        table.answer(new IllegalArgumentException("bad"), ROUTABLE_PATH);
        table.answer(new IllegalStateException("conflict"), ROUTABLE_PATH);
        assertEquals(0L, counter(), "a failure the table names is not an unforeseen failure");

        table.answer(new ArithmeticException("nobody foresaw this"), ROUTABLE_PATH);
        assertEquals(1L, counter());
    }

    @Test
    void aCorrespondenceOfTheRouterIsExaminedBeforeTheCommonFamily() {
        MorpheusHttpFailureResponses router = new MorpheusHttpFailureResponses(recorder, allowedMethods, List.of(
                new MorpheusHttpFailureResponses.Mapping(QueryExportBudgetException.class, 400, "QUERY_BUDGET_EXCEEDED"),
                new MorpheusHttpFailureResponses.Mapping(QueryValidationException.class, 400, "QUERY_VALIDATION")));

        MorpheusHttpFailureResponses.Answer budget = router.answer(new QueryExportBudgetException("export too large"), ROUTABLE_PATH);
        assertEquals(400, budget.status());
        assertEquals(new ApiErrorEnvelope("v1", new ApiError("QUERY_BUDGET_EXCEEDED", "export too large", Map.of())), budget.body());

        MorpheusHttpFailureResponses.Answer validation =
                router.answer(unknownField(), ROUTABLE_PATH);
        assertEquals(400, validation.status());
        assertEquals("QUERY_VALIDATION", validation.body().error().code());
    }

    @Test
    void theSameSubTypeIsAnsweredByTheCommonFamilyWhenTheRouterDoesNotNameIt() {
        MorpheusHttpFailureResponses.Answer budget =
                common.answer(new QueryExportBudgetException("export too large"), ROUTABLE_PATH);
        assertStateConflict(budget, "export too large");

        MorpheusHttpFailureResponses.Answer validation =
                common.answer(unknownField(), ROUTABLE_PATH);
        assertEquals(400, validation.status());
        assertEquals("BAD_REQUEST", validation.body().error().code());
    }

    @Test
    void aCorrespondenceOfTheRouterDoesNotChangeTheAnswerOfAFailureItDoesNotName() {
        MorpheusHttpFailureResponses router = new MorpheusHttpFailureResponses(recorder, allowedMethods, List.of(
                new MorpheusHttpFailureResponses.Mapping(QueryExportBudgetException.class, 400, "QUERY_BUDGET_EXCEEDED")));

        assertEquals(common.answer(new IllegalStateException("conflict"), ROUTABLE_PATH),
                router.answer(new IllegalStateException("conflict"), ROUTABLE_PATH));
        assertEquals(common.answer(new PublishedHistoryException("cycle"), ROUTABLE_PATH),
                router.answer(new PublishedHistoryException("cycle"), ROUTABLE_PATH));
        assertEquals(common.answer(ApiFailure.conflict("named"), ROUTABLE_PATH),
                router.answer(ApiFailure.conflict("named"), ROUTABLE_PATH));
    }

    @Test
    void aCorrespondenceOfTheRouterSpeaksTheFilteredTextOfTheFailure() {
        MorpheusHttpFailureResponses router = new MorpheusHttpFailureResponses(recorder, allowedMethods, List.of(
                new MorpheusHttpFailureResponses.Mapping(KnowledgeStoreException.class, 409, "REVISION_CONFLICT")));

        MorpheusHttpFailureResponses.Answer answer = router.answer(
                new KnowledgeStoreException("cannot open /srv/morpheus/data/knowledge.db"), ROUTABLE_PATH);

        assertEquals(409, answer.status());
        assertEquals("REVISION_CONFLICT", answer.body().error().code());
        assertFalse(answer.body().error().message().contains("/srv/"), answer.body().error()::message);
    }

    @Test
    void theTableRefusesWhatItCannotDecideWith() {
        assertEquals("recorder", assertThrows(NullPointerException.class,
                () -> new MorpheusHttpFailureResponses(null, allowedMethods, List.of())).getMessage());
        assertEquals("allowedMethods", assertThrows(NullPointerException.class,
                () -> new MorpheusHttpFailureResponses(recorder, null, List.of())).getMessage());
        assertEquals("own", assertThrows(NullPointerException.class,
                () -> new MorpheusHttpFailureResponses(recorder, allowedMethods, null)).getMessage());
        assertEquals("failure", assertThrows(NullPointerException.class,
                () -> common.answer(null, ROUTABLE_PATH)).getMessage());
        assertEquals("rawPath", assertThrows(NullPointerException.class,
                () -> common.answer(new IllegalStateException("x"), null)).getMessage());
    }

    @Test
    void aCorrespondenceRefusesAStatusThatIsNotAnError() {
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> new MorpheusHttpFailureResponses.Mapping(IllegalStateException.class, 200, "OK"))
                .getMessage().contains("status"));
        assertEquals("type", assertThrows(NullPointerException.class,
                () -> new MorpheusHttpFailureResponses.Mapping(null, 409, "X")).getMessage());
        assertEquals("code", assertThrows(NullPointerException.class,
                () -> new MorpheusHttpFailureResponses.Mapping(IllegalStateException.class, 409, null)).getMessage());
    }

    private static QueryValidationException unknownField() {
        return new QueryValidationException(
                List.of(new QueryDiagnostic("QUERY_FIELD_UNKNOWN", "$.projection[0]", "unknown field: nope")),
                "unknown field");
    }

    private void assertStateConflict(MorpheusHttpFailureResponses.Answer answer, String text) {
        assertEquals(409, answer.status());
        assertEquals(new ApiErrorEnvelope("v1", new ApiError("STATE_CONFLICT", text, Map.of())), answer.body());
        assertEquals(Optional.empty(), answer.allow());
    }

    private long counter() {
        return recorder.metrics().snapshot().counters()
                .getOrDefault(SuppressedFailureFamily.HTTP_INTERNAL_ERROR.counter(), 0L);
    }
}
