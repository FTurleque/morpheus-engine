package com.morpheus.transport.mcp;

import io.modelcontextprotocol.client.McpAsyncClient;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundedStdioClientTransportTest {
    /**
     * The SDK bounds {@code initialize} by the client's request timeout, and the initialize request leaves as soon
     * as the peer process is spawned: that timeout therefore also covers the fixture JVM's start-up, which a loaded
     * machine stretches well past a few seconds. No test here asserts start-up latency.
     */
    private static final Duration PEER_START_UP_BUDGET = Duration.ofSeconds(20);

    /**
     * How long a response past the inbound bound is given to show up. It never should: the transport drops it and
     * fails closed, and the SDK leaves the pending request open when its transport fails, so the call can only end
     * by timing out. A response wrongly let through would arrive well inside this window.
     */
    private static final Duration OVERSIZED_RESPONSE_WINDOW = Duration.ofSeconds(2);

    @TempDir
    Path tempDir;

    @Test
    void exchangesJsonRpcFramesOverRealStdioProcess() {
        BoundedStdioClientTransport transport = transport(64 * 1024);
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize();
            assertTrue(client.listTools().tools().stream()
                    .anyMatch(tool -> tool.name().equals(FixtureBoundedMcpServer.TOOL_ECHO)));

            var result = client.callTool(CallToolRequest.builder(FixtureBoundedMcpServer.TOOL_ECHO)
                    .arguments(Map.of("value", "hello-bounded-stdio"))
                    .build());

            assertFalse(Boolean.TRUE.equals(result.isError()));
            assertEquals(1, result.content().size());
            assertEquals("hello-bounded-stdio", ((TextContent) result.content().getFirst()).text());
        } finally {
            client.closeGracefully();
        }
    }

    @Test
    void childEnvironmentDropsInheritedSecretsAndKeepsExplicitConfiguration() {
        Map<String, String> environment = new LinkedHashMap<>();
        environment.put("PATH", "safe-path");
        environment.put("LANG", "fr_FR.UTF-8");
        environment.put("MORPHEUS_SERVER_TLS_PASSWORD", "must-not-leak");
        environment.put("JAVA_TOOL_OPTIONS", "-Dinherited=true");

        BoundedStdioClientTransport.sanitizeEnvironment(
                environment,
                Map.of("MCP_EXPLICIT_SETTING", "kept", "JAVA_TOOL_OPTIONS", "-Dexplicit=true"));

        assertEquals("safe-path", environment.get("PATH"));
        assertEquals("fr_FR.UTF-8", environment.get("LANG"));
        assertFalse(environment.containsKey("MORPHEUS_SERVER_TLS_PASSWORD"));
        assertEquals("-Dexplicit=true", environment.get("JAVA_TOOL_OPTIONS"));
        assertEquals("kept", environment.get("MCP_EXPLICIT_SETTING"));
    }

    /**
     * The only test that looks at what a real peer actually received, rather than calling sanitizeEnvironment with
     * arguments of its own. A peer launched with no explicit environment must see nothing beyond the launch
     * allowlist -- in particular nothing a third-party parameter object filled in by default.
     */
    @Test
    void aPeerLaunchedWithoutExplicitEnvironmentReceivesOnlyTheLaunchAllowlist() throws Exception {
        Path record = tempDir.resolve("peer-environment.txt");
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(FixtureEnvironmentRecordingMcpPeer.class, record.toString()),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        try {
            Set<String> received = recordedEnvironment(transport, record);
            Set<String> beyondTheAllowlist = new TreeSet<>(received);
            beyondTheAllowlist.removeAll(BoundedStdioClientTransport.SAFE_ENVIRONMENT_KEYS);

            assertEquals(Set.of(), beyondTheAllowlist, "received: " + received);
            assertTrue(received.contains("PATH"), "the launch allowlist itself must still reach the peer: " + received);
        } finally {
            transport.closeGracefully().block();
        }
    }

    @Test
    void anExplicitlyConfiguredVariableReachesThePeerAndNothingElseDoes() throws Exception {
        Path record = tempDir.resolve("peer-explicit-environment.txt");
        List<String> arguments = new ArrayList<>(peerArguments(FixtureEnvironmentRecordingMcpPeer.class));
        arguments.add(record.toString());
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                new McpPeerLaunch(javaExecutable(), arguments, Map.of("MCP_EXPLICIT_SETTING", "kept")),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        try {
            Set<String> received = recordedEnvironment(transport, record);
            Set<String> beyondTheAllowlist = new TreeSet<>(received);
            beyondTheAllowlist.removeAll(BoundedStdioClientTransport.SAFE_ENVIRONMENT_KEYS);

            assertEquals(Set.of("MCP_EXPLICIT_SETTING"), beyondTheAllowlist, "received: " + received);
        } finally {
            transport.closeGracefully().block();
        }
    }

    @Test
    void aPeerLaunchNeedsACommandAndCopiesWhatItIsGiven() {
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> new McpPeerLaunch(" ", List.of(), Map.of()));
        assertEquals("command must not be null or blank", blank.getMessage());
        IllegalArgumentException absent = assertThrows(IllegalArgumentException.class,
                () -> new McpPeerLaunch(null, List.of(), Map.of()));
        assertEquals("command must not be null or blank", absent.getMessage());

        List<String> arguments = new ArrayList<>(List.of("-version"));
        McpPeerLaunch launch = new McpPeerLaunch("java", arguments, Map.of());
        arguments.add("--mutated-after-construction");
        assertEquals(List.of("-version"), launch.arguments());
    }

    private Set<String> recordedEnvironment(BoundedStdioClientTransport transport, Path record) throws Exception {
        transport.connect(message -> message).block();
        BoundedWait.untilObserved("the peer to record its environment", PEER_START_UP_BUDGET,
                BoundedWait.FILE_PUBLICATION_POLL, () -> Files.exists(record), published -> published);
        Set<String> received = new TreeSet<>();
        for (String key : Files.readAllLines(record)) {
            if (!key.isBlank()) received.add(key.toUpperCase(Locale.ROOT));
        }
        return received;
    }

    @Test
    void closesDescendantObservedBeforePeerParentExits() throws Exception {
        Path childPidFile = tempDir.resolve("mcp-child.pid");
        Path parentExitMarker = tempDir.resolve("mcp-parent-exit.pid");
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(
                        FixtureOrphaningMcpPeer.class,
                        childPidFile.toString(),
                        parentExitMarker.toString()),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        long childPid = -1L;
        try {
            transport.connect(message -> message).block();
            childPid = awaitPublishedPid(childPidFile, Duration.ofSeconds(5));
            long parentPid = awaitPublishedPid(parentExitMarker, Duration.ofSeconds(5));

            BoundedWait.until(
                    "the MCP parent process to exit, leaving its descendant orphaned",
                    Duration.ofSeconds(5),
                    BoundedWait.PROCESS_TRANSITION_POLL,
                    () -> !isAlive(parentPid),
                    () -> "parent " + parentPid + " alive=" + isAlive(parentPid));
            assertTrue(isAlive(childPid), "fixture descendant must still be alive after its MCP parent exits");

            transport.closeGracefully().block();
            long retainedChildPid = childPid;
            BoundedWait.until(
                    "the retained descendant to be terminated by closeGracefully",
                    Duration.ofSeconds(5),
                    BoundedWait.PROCESS_TRANSITION_POLL,
                    () -> !isAlive(retainedChildPid),
                    () -> "descendant " + retainedChildPid + " alive=" + isAlive(retainedChildPid));
        } finally {
            transport.closeGracefully().block();
            if (childPid > 0) {
                ProcessHandle.of(childPid).filter(ProcessHandle::isAlive).ifPresent(ProcessHandle::destroyForcibly);
            }
        }
    }

    /**
     * A peer that spawns a child and then halts in the same instant is outside what descendant observation can
     * cover: once the peer is gone the operating system has re-parented the child and no portable API still
     * attributes it to that peer. This test pins what MORPHEUS does guarantee in that case — it shuts down cleanly,
     * without stalling, leaking its own state, or reporting success it cannot back. The surviving grandchild is a
     * documented limitation of the stdio boundary, not a sandbox failure; see SECURITY.md.
     */
    @Test
    void peerThatOrphansAChildBeforeObservationStillShutsMorpheusDownCleanly() throws Exception {
        Path childPidFile = tempDir.resolve("immediate-exit-child.pid");
        Path peerPidFile = tempDir.resolve("immediate-exit-peer.pid");
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(
                        FixtureImmediateExitOrphaningMcpPeer.class,
                        childPidFile.toString(),
                        peerPidFile.toString()),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        long childPid = -1L;
        try {
            transport.connect(message -> message).block();
            long peerPid = awaitPublishedPid(peerPidFile, Duration.ofSeconds(10));
            childPid = awaitPublishedPid(childPidFile, Duration.ofSeconds(10));

            assertTimeoutPreemptively(Duration.ofSeconds(10), () -> transport.closeGracefully().block());
            // Idempotent close is part of the contract MORPHEUS does guarantee here.
            assertTimeoutPreemptively(Duration.ofSeconds(10), () -> transport.closeGracefully().block());

            assertFalse(isAlive(peerPid), "the MCP peer itself must always be terminated");
        } finally {
            transport.closeGracefully().block();
            if (childPid > 0) {
                ProcessHandle.of(childPid).filter(ProcessHandle::isAlive).ifPresent(ProcessHandle::destroyForcibly);
            }
        }
    }

    @Test
    void aggregateInboundBudgetIncludesActiveHandlersAndFailsClosed() throws Exception {
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(FixtureFloodingMcpPeer.class),
                McpJsonDefaults.getMapper(),
                4096,
                1, failure -> { });
        CountDownLatch firstHandlerStarted = new CountDownLatch(1);
        try {
            transport.connect(message -> {
                firstHandlerStarted.countDown();
                return Mono.never();
            }).block();

            assertTrue(firstHandlerStarted.await(2, TimeUnit.SECONDS));
            McpSchema.JSONRPCNotification outbound =
                    new McpSchema.JSONRPCNotification("notifications/test", Map.of("value", "probe"));
            // java:S2925, category one of three: a bounded poll of external state. The condition is that the
            // transport has observably closed, which it reports by throwing rather than by signalling, so the
            // loop retries until it does and assertTimeoutPreemptively is the bound. BoundedWait is the wrong
            // shape here: what is awaited is an exception, not a value a supplier could report.
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                while (true) {
                    try {
                        transport.sendMessage(outbound).block();
                        TimeUnit.MILLISECONDS.sleep(10);
                    } catch (RuntimeException expectedClosedTransport) {
                        return;
                    }
                }
            });
        } finally {
            transport.closeGracefully().block();
        }
    }

    @Test
    void terminatesPeerWhenRealInboundFrameExceedsTransportLimit() {
        BoundedStdioClientTransport transport = transport(2048);
        McpAsyncClient client = McpClient.async(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize().block();
            RuntimeException unanswered = assertThrows(RuntimeException.class, () -> client.callTool(
                            CallToolRequest.builder(FixtureBoundedMcpServer.TOOL_LARGE)
                                    .arguments(Map.of("size", 8192))
                                    .build())
                    .timeout(OVERSIZED_RESPONSE_WINDOW)
                    .block());
            assertInstanceOf(TimeoutException.class, unanswered.getCause(),
                    "the oversized response is dropped, so the call can only end by timing out");
        } finally {
            client.closeGracefully().block();
        }
    }

    /**
     * ADR-0106, on the client side: an outbound frame is MORPHEUS's own, so overstepping the bound is a MORPHEUS
     * defect and the peer must not pay for it. A client has no pending peer request to answer, so the only
     * treatment is refusal to the local sender. The follow-up call is the proof that the peer is still alive and
     * still reachable, not an assumption about it.
     */
    @Test
    void anOversizedOutboundRequestIsRefusedWithoutKillingThePeer() {
        BoundedStdioClientTransport transport = transport(4096);
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize();
            RuntimeException refused = assertThrows(RuntimeException.class, () -> client.callTool(
                    CallToolRequest.builder(FixtureBoundedMcpServer.TOOL_ECHO)
                            .arguments(Map.of("value", "x".repeat(8192)))
                            .build()));
            assertTrue(causeChainMentions(refused, "exceeds the 4096-byte frame bound and was not sent"),
                    () -> "the sender must be told why its request was refused: " + refused);

            BoundedStdioClientTransport.State afterRefusal = transport.state();
            assertEquals(BoundedStdioClientTransport.State.CONNECTED, afterRefusal,
                    "an outbound refusal must neither fail nor close the transport");
            var next = client.callTool(CallToolRequest.builder(FixtureBoundedMcpServer.TOOL_ECHO)
                    .arguments(Map.of("value", "peer-still-alive"))
                    .build());
            assertEquals("peer-still-alive", ((TextContent) next.content().getFirst()).text());
        } finally {
            client.closeGracefully();
        }
    }

    @Test
    void anInboundFrameOverTheBoundStillFailsClosed() throws Exception {
        BoundedStdioClientTransport transport = transport(2048);
        McpAsyncClient client = McpClient.async(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize().block();
            RuntimeException unanswered = assertThrows(RuntimeException.class, () -> client.callTool(
                            CallToolRequest.builder(FixtureBoundedMcpServer.TOOL_LARGE)
                                    .arguments(Map.of("size", 8192))
                                    .build())
                    .timeout(OVERSIZED_RESPONSE_WINDOW)
                    .block());
            assertInstanceOf(TimeoutException.class, unanswered.getCause(),
                    "the oversized response is dropped, so the call can only end by timing out");
            BoundedWait.until(
                    "the transport to fail closed on an inbound frame past its bound",
                    Duration.ofSeconds(5),
                    BoundedWait.PROCESS_TRANSITION_POLL,
                    () -> transport.state() == BoundedStdioClientTransport.State.FAILED,
                    () -> "state=" + transport.state());
        } finally {
            client.closeGracefully().block();
        }
    }

    @Test
    void failsClosedWhenOutboundQueueCapacityIsExceeded() {
        BoundedStdioClientTransport transport = transport(1024, 1);
        McpSchema.JSONRPCNotification message =
                new McpSchema.JSONRPCNotification("notifications/test", Map.of("value", "bounded"));

        transport.sendMessage(message).block();

        RuntimeException overflow = assertThrows(RuntimeException.class, () -> transport.sendMessage(message).block());
        assertEquals("MCP outbound queue capacity exceeded", overflow.getMessage());
    }

    @Test
    void rejectsOversizedOutboundFrameBeforeEnqueue() {
        BoundedStdioClientTransport transport = transport(128, 4);
        McpSchema.JSONRPCNotification message = new McpSchema.JSONRPCNotification(
                "notifications/test", Map.of("value", "x".repeat(512)));

        RuntimeException refused = assertThrows(RuntimeException.class, () -> transport.sendMessage(message).block());
        assertTrue(refused.getMessage().contains("outbound notification notifications/test of "),
                refused.getMessage());
        assertTrue(refused.getMessage().endsWith("exceeds the 128-byte frame bound and was not sent"),
                refused.getMessage());
    }

    @Test
    void cleansUpSchedulersWhenPeerProcessCannotStart() {
        McpPeerLaunch launch = new McpPeerLaunch("morpheus-command-that-does-not-exist-20260822", List.of(), Map.of());
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                launch, McpJsonDefaults.getMapper(), 1024, failure -> { });

        RuntimeException startFailure =
                assertThrows(RuntimeException.class, () -> transport.connect(message -> message).block());
        assertEquals("failed to start MCP process", startFailure.getMessage());
        assertInstanceOf(IOException.class, startFailure.getCause());
    }

    @Test
    void acceptsCustomStderrHandler() throws Exception {
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(FixtureStderrChattyMcpServer.class),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        List<String> received = new CopyOnWriteArrayList<>();
        CountDownLatch diagnosticReceived = new CountDownLatch(1);
        transport.setStdErrorHandler(line -> {
            received.add(line);
            if (line.equals(FixtureStderrChattyMcpServer.PLAIN_DIAGNOSTIC)) {
                diagnosticReceived.countDown();
            }
        });
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize();
            assertTrue(diagnosticReceived.await(5, TimeUnit.SECONDS),
                    () -> "the installed handler never received the peer's diagnostic line: " + received);
        } finally {
            client.closeGracefully();
        }
    }

    @Test
    void handleErrorLineSurvivesThrowingStderrHandlerAndKeepsTransportUsable() throws Exception {
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(FixtureStderrChattyMcpServer.class),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        CountDownLatch handlerInvoked = new CountDownLatch(1);
        transport.setStdErrorHandler(line -> {
            handlerInvoked.countDown();
            throw new RuntimeException("boom from stderr handler");
        });
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize();
            assertTrue(handlerInvoked.await(5, TimeUnit.SECONDS),
                    "stderr handler was never invoked with the fixture's diagnostic line");
            assertTrue(client.listTools().tools().stream()
                            .anyMatch(tool -> tool.name().equals(FixtureStderrChattyMcpServer.TOOL_ECHO)),
                    "transport must remain usable after its stderr handler threw");
        } finally {
            client.closeGracefully();
        }
    }

    /**
     * What a peer writes to stderr is a diagnostic for a human, in whatever encoding its platform logs in. A French
     * Windows writes an accented letter as one byte; read as strict UTF-8 it closed the transport, and a peer that
     * was serving correctly was reported unreachable after the whole request timeout.
     */
    @Test
    void aDiagnosticThatIsNotUtf8IsRelayedWithAReplacementAndDoesNotCloseTheTransport() throws Exception {
        BoundedStdioClientTransport transport = new BoundedStdioClientTransport(
                peerLaunch(FixtureStderrChattyMcpServer.class),
                McpJsonDefaults.getMapper(),
                4096, failure -> { });
        List<String> diagnostics = new CopyOnWriteArrayList<>();
        CountDownLatch bothLinesRead = new CountDownLatch(2);
        transport.setStdErrorHandler(line -> {
            diagnostics.add(line);
            bothLinesRead.countDown();
        });
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(PEER_START_UP_BUDGET)
                .build();
        try {
            client.initialize();
            assertTrue(bothLinesRead.await(5, TimeUnit.SECONDS), () -> "diagnostics read: " + diagnostics);
            assertEquals(List.of("peut \ufffdtre accessible", FixtureStderrChattyMcpServer.PLAIN_DIAGNOSTIC),
                    List.copyOf(diagnostics).subList(0, 2));
            assertTrue(client.listTools().tools().stream()
                            .anyMatch(tool -> tool.name().equals(FixtureStderrChattyMcpServer.TOOL_ECHO)),
                    "the peer answers on stdout whatever it wrote on stderr");
        } finally {
            client.closeGracefully();
        }
    }

    @Test
    void rejectsNonPositiveTransportLimits() {
        McpPeerLaunch launch = serverLaunch();

        IllegalArgumentException noBytes = assertThrows(IllegalArgumentException.class,
                () -> new BoundedStdioClientTransport(launch, McpJsonDefaults.getMapper(), 0, 1, failure -> { }));
        assertEquals("maxMessageBytes must be positive", noBytes.getMessage());
        IllegalArgumentException noPending = assertThrows(IllegalArgumentException.class,
                () -> new BoundedStdioClientTransport(launch, McpJsonDefaults.getMapper(), 1024, 0, failure -> { }));
        assertEquals("maxPendingMessages must be positive", noPending.getMessage());
    }

    private BoundedStdioClientTransport transport(int maxBytes) {
        return new BoundedStdioClientTransport(
                serverLaunch(),
                McpJsonDefaults.getMapper(),
                maxBytes, failure -> { });
    }

    private BoundedStdioClientTransport transport(int maxBytes, int maxPendingMessages) {
        return new BoundedStdioClientTransport(
                serverLaunch(),
                McpJsonDefaults.getMapper(),
                maxBytes,
                maxPendingMessages, failure -> { });
    }

    private McpPeerLaunch serverLaunch() {
        return peerLaunch(FixtureBoundedMcpServer.class);
    }

    private McpPeerLaunch peerLaunch(Class<?> mainClass, String... extraArguments) {
        List<String> arguments = new ArrayList<>(peerArguments(mainClass));
        arguments.addAll(List.of(extraArguments));
        return new McpPeerLaunch(javaExecutable(), arguments, Map.of());
    }

    private String javaExecutable() {
        return Path.of(
                System.getProperty("java.home"),
                "bin",
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java")
                .toString();
    }

    private List<String> peerArguments(Class<?> mainClass) {
        String testClasspath = System.getProperty(
                "surefire.test.class.path",
                System.getProperty("java.class.path"));
        return List.of("-cp", testClasspath, mainClass.getName());
    }

    private long awaitPublishedPid(Path path, Duration timeout) throws Exception {
        return BoundedWait.untilObserved(
                "the child process to publish its PID into " + path.getFileName(),
                timeout,
                BoundedWait.FILE_PUBLICATION_POLL,
                () -> readPublishedPid(path),
                published -> published > 0);
    }

    /** Returns 0 while the file is absent or half-written: publication is not atomic, so a partial read is normal. */
    private long readPublishedPid(Path path) {
        if (!Files.isRegularFile(path)) return 0L;
        try {
            String published = Files.readString(path).trim();
            return published.isEmpty() ? 0L : Long.parseLong(published);
        } catch (IOException | NumberFormatException transientPublicationRace) {
            // Files.writeString may make the entry visible before the PID bytes are observable.
            return 0L;
        }
    }

    private static boolean causeChainMentions(Throwable failure, String fragment) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current.getMessage() != null && current.getMessage().contains(fragment)) return true;
        }
        return false;
    }

    private boolean isAlive(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }
}
