package com.morpheus.api.local;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.MorpheusHttpPathParser;
import com.morpheus.api.transport.MorpheusHttpResponseWriter;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Per-process capability: the proof, carried by a request, that its sender holds what only the account running MORPHEUS
 * can read. It guards the private loopback hop of the remote server, and the local API against the other accounts of the
 * host; each purpose has its own header and its own refusal code, so that the two refusals read apart.
 */
public final class MorpheusInternalCapability {
    static final String HEADER = "X-Morpheus-Internal-Capability";
    static final String LOCAL_HEADER = "X-Morpheus-Local-Capability";
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> LOCAL_PROBES = Set.of("health", "readiness");

    private enum Purpose {
        INTERNAL_HOP(HEADER, "INTERNAL_AUTH_REQUIRED", "internal capability is required", false),
        LOCAL_CLIENTS(LOCAL_HEADER, "LOCAL_CAPABILITY_REQUIRED", "local API capability is required", true);

        private final String header;
        private final byte[] refusalBody;
        private final boolean probesStayOpen;

        Purpose(String header, String code, String message, boolean probesStayOpen) {
            this.header = header;
            this.refusalBody = ("{\"apiVersion\":\"v1\",\"error\":{\"code\":\"" + code + "\","
                    + "\"message\":\"" + message + "\",\"details\":{}}}").getBytes(StandardCharsets.UTF_8);
            this.probesStayOpen = probesStayOpen;
        }
    }

    private final Purpose purpose;
    private final String token;
    private final byte[] tokenUtf8;

    private MorpheusInternalCapability(Purpose purpose, String token) {
        this.purpose = Objects.requireNonNull(purpose, "purpose");
        this.token = Objects.requireNonNull(token, "token");
        this.tokenUtf8 = token.getBytes(StandardCharsets.UTF_8);
    }

    public static MorpheusInternalCapability generate() {
        return generate(Purpose.INTERNAL_HOP);
    }

    /** The capability of the local API: published to the clients of the account, and answering its probes without it. */
    static MorpheusInternalCapability generateForLocalClients() {
        return generate(Purpose.LOCAL_CLIENTS);
    }

    private static MorpheusInternalCapability generate(Purpose purpose) {
        byte[] random = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(random);
        try {
            return new MorpheusInternalCapability(
                    purpose, Base64.getUrlEncoder().withoutPadding().encodeToString(random));
        } finally {
            java.util.Arrays.fill(random, (byte) 0);
        }
    }

    String token() {
        return token;
    }

    HttpHandler protect(HttpHandler downstream) {
        Objects.requireNonNull(downstream, "downstream");
        return exchange -> {
            if (!isAuthorized(exchange.getRequestHeaders()) && !isOpenProbe(exchange)) {
                reject(exchange);
                return;
            }
            downstream.handle(exchange);
        };
    }

    public void authorize(java.net.http.HttpRequest.Builder request) {
        Objects.requireNonNull(request, "request").header(purpose.header, token);
    }

    boolean isAuthorized(Headers headers) {
        Objects.requireNonNull(headers, "headers");
        List<String> values = headers.get(purpose.header);
        if (values == null || values.size() != 1) return false;
        String supplied = values.getFirst();
        if (supplied == null) return false;
        return MessageDigest.isEqual(tokenUtf8, supplied.getBytes(StandardCharsets.UTF_8));
    }

    /** A probe answers without the capability so that a supervisor can ask whether the server lives. */
    private boolean isOpenProbe(HttpExchange exchange) {
        if (!purpose.probesStayOpen || !"GET".equalsIgnoreCase(exchange.getRequestMethod())) return false;
        try {
            List<String> segments = MorpheusHttpPathParser.api().segments(exchange.getRequestURI().getRawPath());
            return segments.size() == 1 && LOCAL_PROBES.contains(segments.getFirst());
        } catch (ApiFailure unroutablePath) {
            return false;
        }
    }

    private void reject(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        MorpheusHttpResponseWriter.applySecurityHeaders(exchange.getResponseHeaders());
        try {
            exchange.sendResponseHeaders(401, purpose.refusalBody.length);
            exchange.getResponseBody().write(purpose.refusalBody);
        } finally {
            exchange.close();
        }
    }
}
