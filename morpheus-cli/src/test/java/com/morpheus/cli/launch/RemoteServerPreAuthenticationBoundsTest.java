package com.morpheus.cli.launch;

import com.morpheus.api.remote.MorpheusRemoteHttpServer;
import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RemoteServerPreAuthenticationBoundsTest {
    private static final int MAX_CONCURRENT_REQUESTS = 8;

    @Test
    void theLaunchPutsEveryLimitInPlaceFromTheProductValues() {
        Properties properties = new Properties();

        RemoteServerPreAuthenticationBounds.putInPlace(properties, MAX_CONCURRENT_REQUESTS);

        long seconds = MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT.toSeconds();
        assertEquals(Integer.toString(MorpheusRemoteHttpServer.maxOpenConnections(MAX_CONCURRENT_REQUESTS)),
                properties.getProperty(RemoteServerPreAuthenticationBounds.MAX_CONNECTIONS));
        assertEquals(Long.toString(seconds), properties.getProperty(RemoteServerPreAuthenticationBounds.MAX_REQUEST_SECONDS));
        assertEquals(Long.toString(seconds), properties.getProperty(RemoteServerPreAuthenticationBounds.IDLE_INTERVAL_SECONDS));
        assertEquals(
                Long.toString(RemoteServerPreAuthenticationBounds.CLOCK_TICK_MILLISECONDS_VALUE),
                properties.getProperty(RemoteServerPreAuthenticationBounds.CLOCK_TICK_MILLISECONDS));
    }

    @Test
    void theConnectionBoundIsNeverBelowWhatTheConcurrentRequestsNeed() {
        assertEquals(
                MAX_CONCURRENT_REQUESTS * MorpheusRemoteHttpServer.OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST,
                MorpheusRemoteHttpServer.maxOpenConnections(MAX_CONCURRENT_REQUESTS));
        assertEquals(
                MorpheusRemoteHttpServer.MAX_CONCURRENT_REQUESTS * MorpheusRemoteHttpServer.OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST,
                MorpheusRemoteHttpServer.maxOpenConnections(MorpheusRemoteHttpServer.MAX_CONCURRENT_REQUESTS));
    }

    @Test
    void aStricterLimitGivenByTheOperatorIsKept() {
        Properties properties = new Properties();
        properties.setProperty(RemoteServerPreAuthenticationBounds.MAX_REQUEST_SECONDS, "5");

        RemoteServerPreAuthenticationBounds.putInPlace(properties, MAX_CONCURRENT_REQUESTS);

        assertEquals("5", properties.getProperty(RemoteServerPreAuthenticationBounds.MAX_REQUEST_SECONDS));
    }

    @Test
    void anUnboundedConnectionLimitIsRefusedByItsName() {
        Properties properties = new Properties();
        properties.setProperty(RemoteServerPreAuthenticationBounds.MAX_CONNECTIONS, "-1");

        IllegalArgumentException refusal = assertThrows(
                IllegalArgumentException.class,
                () -> RemoteServerPreAuthenticationBounds.putInPlace(properties, MAX_CONCURRENT_REQUESTS));

        assertEquals(
                "remote pre-authentication bound is not in place: jdk.httpserver.maxConnections must be between 1 and "
                        + MorpheusRemoteHttpServer.maxOpenConnections(MAX_CONCURRENT_REQUESTS),
                refusal.getMessage());
    }

    @Test
    void aTimeLimitLooserThanTheProductValueIsRefusedByItsName() {
        Properties properties = new Properties();
        properties.setProperty(RemoteServerPreAuthenticationBounds.MAX_REQUEST_SECONDS, "3600");

        IllegalArgumentException refusal = assertThrows(
                IllegalArgumentException.class,
                () -> RemoteServerPreAuthenticationBounds.putInPlace(properties, MAX_CONCURRENT_REQUESTS));

        assertEquals(
                "remote pre-authentication bound is not in place: sun.net.httpserver.maxReqTime must be between 1 and "
                        + MorpheusRemoteHttpServer.PRE_REQUEST_TIMEOUT.toSeconds(),
                refusal.getMessage());
    }

    @Test
    void aLimitThatIsNotANumberIsRefusedByItsName() {
        Properties properties = new Properties();
        properties.setProperty(RemoteServerPreAuthenticationBounds.IDLE_INTERVAL_SECONDS, "soon");

        IllegalArgumentException refusal = assertThrows(
                IllegalArgumentException.class,
                () -> RemoteServerPreAuthenticationBounds.putInPlace(properties, MAX_CONCURRENT_REQUESTS));

        assertEquals(
                "remote pre-authentication bound is not in place: sun.net.httpserver.idleInterval is not a number",
                refusal.getMessage());
    }
}
