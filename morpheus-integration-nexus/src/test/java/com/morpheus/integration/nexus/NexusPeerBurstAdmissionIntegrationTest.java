package com.morpheus.integration.nexus;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.transport.mcp.McpPeerAdmission;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A burst of readers towards a slow NEXUS peer: no more sessions than the admission allows are ever open, and the
 * readers beyond it give their worker back at once instead of waiting for the deadline of the peer.
 */
class NexusPeerBurstAdmissionIntegrationTest {
    private static final int READERS = 8;
    private static final int SESSIONS = 2;
    private static final Duration PEER_DELAY = Duration.ofSeconds(6);
    private static final Duration REFUSAL_BOUND = Duration.ofSeconds(3);

    @Test
    void aBurstOfReadersHoldsNoMoreSessionsThanTheBoundAndTheOthersAreRefusedAtOnce() throws Exception {
        McpPeerAdmission admission = new McpPeerAdmission(SESSIONS);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger mostOpen = new AtomicInteger();
        AtomicInteger served = new AtomicInteger();
        List<Duration> refusals = new ArrayList<>();
        ExecutorService readers = Executors.newFixedThreadPool(READERS);
        try {
            List<Future<?>> done = new ArrayList<>();
            for (int reader = 0; reader < READERS; reader++) {
                done.add(readers.submit(() -> {
                    go.await();
                    long started = System.nanoTime();
                    try (NexusMcpContextGateway gateway = new NexusMcpContextGateway(
                            javaExecutable(), serverArguments("-Dfixture.toolDelayMillis=" + PEER_DELAY.toMillis()),
                            Map.of(), Duration.ofSeconds(30), Duration.ofSeconds(60), OperationalRecorder.noop(),
                            admission)) {
                        mostOpen.accumulateAndGet(admission.openSessions(), Math::max);
                        gateway.listProjects();
                        served.incrementAndGet();
                    } catch (NexusIntegrationException refused) {
                        assertTrue(refused.getMessage().startsWith("NEXUS MCP peer is saturated"), refused.getMessage());
                        synchronized (refusals) {
                            refusals.add(Duration.ofNanos(System.nanoTime() - started));
                        }
                    }
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> reader : done) {
                reader.get(120, TimeUnit.SECONDS);
            }
        } finally {
            readers.shutdownNow();
        }

        assertTrue(mostOpen.get() <= SESSIONS, "at most " + SESSIONS + " sessions open, saw " + mostOpen.get());
        assertEquals(READERS, served.get() + refusals.size(), "every reader was served or refused by name");
        assertTrue(served.get() >= 1, "the places that exist are used");
        assertTrue(refusals.size() >= READERS - SESSIONS - 1,
                "the readers beyond the bound are refused, not queued: " + refusals.size());
        assertTrue(refusals.stream().allMatch(waited -> waited.compareTo(REFUSAL_BOUND) < 0),
                "a refused reader gives its worker back well before the peer answers: " + refusals);
        assertEquals(0, admission.openSessions(), "every place came back");
    }

    private String javaExecutable() {
        return Path.of(
                System.getProperty("java.home"),
                "bin",
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java")
                .toString();
    }

    private List<String> serverArguments(String property) {
        String testClasspath = System.getProperty(
                "surefire.test.class.path",
                System.getProperty("java.class.path"));
        return List.of(property, "-cp", testClasspath, FixtureNexusMcpServer.class.getName());
    }
}
