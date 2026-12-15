package com.morpheus.cli.launch;

import com.morpheus.api.remote.MorpheusRemoteHttpServer;

import java.util.List;
import java.util.Objects;
import java.util.Properties;

/**
 * The limits the JDK HTTP server applies to a connection before its request is read, put in place for the remote mode.
 *
 * <p>{@code jdk.httpserver} reads its system properties once, when its first server starts, so they are set here, ahead
 * of every server of the process, and read back: a launch whose limits are absent, or loosened by a
 * {@code -D} option, is refused by name instead of serving without them. Without them a connection that stops in the
 * middle of its TLS handshake or of its headers stays open for as long as its peer wants (ADR-0170).</p>
 */
public final class RemoteServerPreAuthenticationBounds {
    static final String MAX_CONNECTIONS = "jdk.httpserver.maxConnections";
    static final String MAX_REQUEST_SECONDS = "sun.net.httpserver.maxReqTime";
    static final String IDLE_INTERVAL_SECONDS = "sun.net.httpserver.idleInterval";
    static final String CLOCK_TICK_MILLISECONDS = "sun.net.httpserver.clockTick";
    static final long CLOCK_TICK_MILLISECONDS_VALUE = 1_000L;
    static final String NOT_IN_PLACE = "remote pre-authentication bound is not in place: ";

    private RemoteServerPreAuthenticationBounds() {
    }

    /**
     * Sets each limit that the launch left unset and refuses one it found looser than the product allows: a limit given
     * by the operator that is stricter than the product's is kept.
     *
     * @throws IllegalArgumentException naming the property when a limit is not a positive number, or exceeds the
     *                                  product's value
     */
    public static void putInPlace(Properties properties, int maxConcurrentRequests) {
        Objects.requireNonNull(properties, "properties");
        long seconds = MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT.toSeconds();
        long connections = MorpheusRemoteHttpServer.maxOpenConnections(maxConcurrentRequests);
        List<Limit> limits = List.of(
                new Limit(MAX_CONNECTIONS, connections),
                new Limit(MAX_REQUEST_SECONDS, seconds),
                new Limit(IDLE_INTERVAL_SECONDS, seconds),
                new Limit(CLOCK_TICK_MILLISECONDS, CLOCK_TICK_MILLISECONDS_VALUE));
        for (Limit limit : limits) {
            String given = properties.getProperty(limit.property());
            if (given == null || given.isBlank()) {
                properties.setProperty(limit.property(), Long.toString(limit.maximum()));
            }
        }
        for (Limit limit : limits) {
            requireWithinLimit(properties, limit);
        }
    }

    private static void requireWithinLimit(Properties properties, Limit limit) {
        String value = properties.getProperty(limit.property());
        long parsed;
        try {
            parsed = Long.parseLong(value == null ? "" : value.trim());
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException(NOT_IN_PLACE + limit.property() + " is not a number", failure);
        }
        if (parsed < 1 || parsed > limit.maximum()) {
            throw new IllegalArgumentException(NOT_IN_PLACE + limit.property() + " must be between 1 and "
                    + limit.maximum());
        }
    }

    private record Limit(String property, long maximum) {
    }
}
