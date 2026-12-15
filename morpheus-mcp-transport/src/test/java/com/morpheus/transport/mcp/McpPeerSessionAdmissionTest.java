package com.morpheus.transport.mcp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The sessions one peer may have open at once: the bound, the place a session returns, and the refusal that names it. */
class McpPeerSessionAdmissionTest {
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration OPERATION_DEADLINE = Duration.ofSeconds(60);
    private static final Set<String> EVERY_TOOL = Set.of(
            FixtureSessionMcpPeer.TOOL_ECHO, FixtureSessionMcpPeer.TOOL_ERROR, FixtureSessionMcpPeer.TOOL_EMPTY,
            FixtureSessionMcpPeer.TOOL_PAIR, FixtureSessionMcpPeer.TOOL_SLOW);
    private static final McpPeerSession.Peer PEER = new McpPeerSession.Peer(
            "FIXTURE", EVERY_TOOL, 64 * 1024, PeerFailure::new);

    @TempDir
    Path temporaryDirectory;

    private final McpPeerSession.Observers observers = new McpPeerSession.Observers(
            failure -> { }, failure -> { }, failure -> { });

    @Test
    void anOpeningBeyondTheBoundLaunchesNothingAndNamesTheSaturation() {
        McpPeerAdmission admission = new McpPeerAdmission(2);

        try (McpPeerAdmission.Permit first = admission.admit(PEER);
             McpPeerAdmission.Permit second = admission.admit(PEER)) {
            PeerFailure refusal = assertThrows(PeerFailure.class, () -> admission.admit(PEER));

            assertEquals("FIXTURE MCP peer is saturated: 2 sessions are already open", refusal.getMessage());
            assertEquals(2, admission.openSessions(), "the refused opening took no place");
        }
        assertEquals(0, admission.openSessions());
    }

    @Test
    void aClosedSessionReturnsItsPlaceAndItsPermitIsReturnedOnce() {
        McpPeerAdmission admission = new McpPeerAdmission(1);

        McpPeerSession session = McpPeerSession.open(
                PEER, launch(Optional.empty()), observers, admission.admit(PEER));
        assertEquals(1, admission.openSessions());
        assertThrows(PeerFailure.class, () -> admission.admit(PEER));

        session.close();
        session.close();

        assertEquals(0, admission.openSessions());
        try (McpPeerAdmission.Permit again = admission.admit(PEER)) {
            assertEquals(1, admission.openSessions(), "closing twice returned one place, not two");
            assertThrows(PeerFailure.class, () -> admission.admit(PEER));
        }
    }

    @Test
    void aSessionThatFailsToOpenReturnsItsPlace() throws IOException {
        McpPeerAdmission admission = new McpPeerAdmission(1);
        Path copy = Files.writeString(temporaryDirectory.resolve("peer.jar"), "verified copy");
        McpPeerSession.Launch unstartable = new McpPeerSession.Launch(
                new McpPeerLaunch("morpheus-command-that-does-not-exist-20261215", List.of(), Map.of()),
                REQUEST_TIMEOUT, OPERATION_DEADLINE, Optional.of(copy));

        assertThrows(PeerFailure.class,
                () -> McpPeerSession.open(PEER, unstartable, observers, admission.admit(PEER)));
        assertEquals(0, admission.openSessions());
        assertFalse(Files.exists(copy));

        assertThrows(PeerFailure.class, () -> McpPeerSession.open(
                PEER, launch(Optional.empty(), "-Dfixture.echoOnly=true"), observers, admission.admit(PEER)));
        assertEquals(0, admission.openSessions(), "an incompatible peer returns its place too");
    }

    @Test
    void anErrorThatCrossesAnOpeningOrACallReturnsThePlace() {
        McpPeerAdmission admission = new McpPeerAdmission(1);
        McpPeerSession.Peer failingOnRefusal = new McpPeerSession.Peer("FIXTURE", EVERY_TOOL, 64 * 1024,
                (message, cause) -> {
                    throw new PeerTypeError("the peer's exception type cannot be built: " + message);
                });

        assertThrows(PeerTypeError.class, () -> McpPeerSession.open(
                failingOnRefusal, launch(Optional.empty(), "-Dfixture.echoOnly=true"), observers,
                admission.admit(failingOnRefusal)));
        assertEquals(0, admission.openSessions(), "an Error crossing the opening returned the place");

        McpPeerSession session = McpPeerSession.open(
                failingOnRefusal, launch(Optional.empty()), observers, admission.admit(failingOnRefusal));
        assertEquals(1, admission.openSessions());
        assertThrows(PeerTypeError.class, () -> session.call(FixtureSessionMcpPeer.TOOL_ERROR, Map.of()));
        assertEquals(0, admission.openSessions(), "an Error crossing a call ended the session and returned the place");
    }

    @Test
    void twoPeersHaveSeparateAdmissions() {
        McpPeerAdmission slow = new McpPeerAdmission(1);
        McpPeerAdmission other = new McpPeerAdmission(1);

        try (McpPeerAdmission.Permit taken = slow.admit(PEER)) {
            assertThrows(PeerFailure.class, () -> slow.admit(PEER));
            try (McpPeerAdmission.Permit served = other.admit(PEER)) {
                assertEquals(1, other.openSessions());
            }
        }
    }

    @Test
    void theBoundIsPositive() {
        assertEquals("a peer admits at least one session", assertThrows(IllegalArgumentException.class,
                () -> new McpPeerAdmission(0)).getMessage());
    }

    private McpPeerSession.Launch launch(Optional<Path> copy, String... properties) {
        String testClasspath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        List<String> arguments = new ArrayList<>(List.of(properties));
        arguments.addAll(List.of("-cp", testClasspath, FixtureSessionMcpPeer.class.getName()));
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java")
                .toString();
        return new McpPeerSession.Launch(
                new McpPeerLaunch(java, arguments, Map.of()), REQUEST_TIMEOUT, OPERATION_DEADLINE, copy);
    }

    private static final class PeerTypeError extends Error {
        PeerTypeError(String message) {
            super(message);
        }
    }

    private static final class PeerFailure extends RuntimeException {
        PeerFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
