package com.morpheus.api.transport;

import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.sun.net.httpserver.Headers;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The one place that decides which failure the local HTTP adapter answers with which status, code and text.
 *
 * <p>The server and every router that registers its own context hand it the failure they caught and write what it
 * decides: it decides and never writes, so the server, which writes through its own method, and the routers, which
 * write through {@link MorpheusHttpResponseWriter}, use the same decision. A router names its own failures first
 * ({@link Mapping}); the family every handler shares comes after, so an own correspondence wins over a type it
 * specializes and never changes the answer of a failure it does not name.</p>
 *
 * <p>The family: a refusal MORPHEUS named ({@link ApiFailure}) keeps its status, code and details, and a 405 carries
 * {@code Allow}; an entity of a project that does not exist is a 404 {@code NOT_FOUND} that names the identifier the
 * caller gave; an invalid input is a 400 {@code BAD_REQUEST}; a storage, published-history or state conflict is a 409
 * {@code STATE_CONFLICT}; anything else is a 500 {@code INTERNAL_ERROR} that says nothing of the failure and is counted
 * once by {@link UnforeseenFailureTrace}. The text of a relayed failure is filtered by
 * {@link BoundaryFailureMessage}.</p>
 */
public final class MorpheusHttpFailureResponses {
    private static final String API_VERSION = "v1";
    private static final String INTERNAL_ERROR_TEXT = "internal MORPHEUS API error";

    private final OperationalRecorder recorder;
    private final MorpheusHttpAllowedMethods allowedMethods;
    private final List<Mapping> own;

    public MorpheusHttpFailureResponses(
            OperationalRecorder recorder, MorpheusHttpAllowedMethods allowedMethods, List<Mapping> own) {
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.allowedMethods = Objects.requireNonNull(allowedMethods, "allowedMethods");
        this.own = List.copyOf(Objects.requireNonNull(own, "own"));
    }

    /** What to write for a failure: the status, the error envelope and, for a 405, the {@code Allow} header. */
    public record Answer(int status, ApiErrorEnvelope body, Optional<String> allow) {
        public Answer {
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(allow, "allow");
        }

        /** Sets {@code Allow} on the response headers when the failure is a refused method; leaves them untouched otherwise. */
        public void applyAllow(Headers responseHeaders) {
            allow.ifPresent(methods -> responseHeaders.set("Allow", methods));
        }
    }

    /** A failure a router answers for itself, with the status and code it gives it. */
    public record Mapping(Class<? extends RuntimeException> type, int status, String code) {
        public Mapping {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(code, "code");
            if (status < 400 || status > 599) {
                throw new IllegalArgumentException("status must be an error status: " + status);
            }
        }
    }

    public Answer answer(RuntimeException failure, String rawPath) {
        Objects.requireNonNull(failure, "failure");
        Objects.requireNonNull(rawPath, "rawPath");
        for (Mapping mapping : own) {
            if (mapping.type().isInstance(failure)) {
                return answer(mapping.status(), mapping.code(), BoundaryFailureMessage.safe(failure));
            }
        }
        if (failure instanceof ApiFailure named) {
            return new Answer(named.status(), envelope(named.code(), named.getMessage(), named.details()),
                    named.status() == 405 ? Optional.of(allowedMethods.forPath(rawPath)) : Optional.empty());
        }
        if (failure instanceof ProjectEntityNotFoundException) {
            return answer(404, "NOT_FOUND", BoundaryFailureMessage.safe(failure));
        }
        if (failure instanceof IllegalArgumentException) {
            return answer(400, "BAD_REQUEST", BoundaryFailureMessage.safe(failure));
        }
        if (failure instanceof KnowledgeStoreException
                || failure instanceof PublishedHistoryException
                || failure instanceof IllegalStateException) {
            return answer(409, "STATE_CONFLICT", BoundaryFailureMessage.safe(failure));
        }
        UnforeseenFailureTrace.record(recorder, failure);
        return answer(500, "INTERNAL_ERROR", INTERNAL_ERROR_TEXT);
    }

    private static Answer answer(int status, String code, String text) {
        return new Answer(status, envelope(code, text, Map.of()), Optional.empty());
    }

    private static ApiErrorEnvelope envelope(String code, String text, Map<String, Object> details) {
        return new ApiErrorEnvelope(API_VERSION, new ApiError(code, text, details));
    }
}
