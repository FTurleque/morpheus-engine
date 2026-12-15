package com.morpheus.api.remote;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import javax.net.ssl.SSLSocket;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * What the remote server spends on a connection that never reaches authentication, measured against a real server in a
 * process of its own, started with the limits the product launch puts in place.
 *
 * <p>The limits are the system properties of {@code jdk.httpserver}, which it reads once when its first server starts.
 * The values here are small so that the test is short; the values of the product are held by
 * {@link MorpheusRemoteHttpServer} and put in place by the launch of the remote mode.</p>
 */
@Isolated
class MorpheusRemotePreAuthenticationBoundsIntegrationTest {
    private static final int BOUND_SECONDS = 3;
    private static final int MAX_CONNECTIONS = 6;
    private static final Duration CLOSE_MARGIN = Duration.ofSeconds(8);
    private static final byte[] CLIENT_HELLO_START = {0x16, 0x03, 0x01, 0x00, (byte) 0xa5, 0x01};

    @TempDir
    Path temp;

    private Process child;
    private int port;
    private Path keyStore;
    private MorpheusRemoteIdentityFile.GeneratedCredential admin;

    @AfterEach
    void stopChild() throws Exception {
        if (child != null) {
            child.destroyForcibly();
            child.waitFor(30, TimeUnit.SECONDS);
        }
    }

    @Test
    @Timeout(120)
    void aPartialTlsHandshakeIsClosedWithinTheBound() throws Exception {
        startServer();

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 5_000);
            socket.getOutputStream().write(CLIENT_HELLO_START);
            socket.getOutputStream().flush();

            assertClosedWithin(socket, Duration.ofSeconds(BOUND_SECONDS).plus(CLOSE_MARGIN));
        }
    }

    @Test
    @Timeout(120)
    void aConnectionThatSendsNothingIsClosedWithinTheBound() throws Exception {
        startServer();

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 5_000);

            assertClosedWithin(socket, Duration.ofSeconds(BOUND_SECONDS).plus(CLOSE_MARGIN));
        }
    }

    @Test
    @Timeout(120)
    void partialHeadersAreClosedWithinTheBound() throws Exception {
        startServer();

        try (SSLSocket socket = (SSLSocket) RemoteHttpTestSupport.trustedContext(keyStore).getSocketFactory()
                .createSocket("127.0.0.1", port)) {
            socket.startHandshake();
            OutputStream output = socket.getOutputStream();
            output.write("GET /api/v1/health HTTP/1.1\r\nHost: localhost\r\n".getBytes(StandardCharsets.US_ASCII));
            output.flush();

            assertClosedWithin(socket, Duration.ofSeconds(BOUND_SECONDS).plus(CLOSE_MARGIN));
        }
    }

    @Test
    @Timeout(120)
    void aConnectionBeyondTheBoundIsNotHeldAndTheServerServesAgainOnceTheStalledOnesAreClosed() throws Exception {
        startServer();
        List<Socket> stalled = new ArrayList<>();
        try {
            for (int index = 0; index < MAX_CONNECTIONS; index++) {
                Socket socket = new Socket();
                socket.connect(new InetSocketAddress("127.0.0.1", port), 5_000);
                socket.getOutputStream().write(CLIENT_HELLO_START);
                socket.getOutputStream().flush();
                stalled.add(socket);
            }

            try (Socket beyond = new Socket()) {
                beyond.connect(new InetSocketAddress("127.0.0.1", port), 5_000);
                beyond.getOutputStream().write(CLIENT_HELLO_START);
                assertClosedWithin(beyond, Duration.ofSeconds(BOUND_SECONDS));
            }

            for (Socket socket : stalled) {
                assertClosedWithin(socket, Duration.ofSeconds(BOUND_SECONDS).plus(CLOSE_MARGIN));
            }
            try (HttpClient client = RemoteHttpTestSupport.trustedClient(keyStore)) {
                HttpResponse<String> health = RemoteHttpTestSupport.send(
                        client, URI.create("https://127.0.0.1:" + port + "/api/v1/health"), "GET", admin.token(), null);
                assertEquals(200, health.statusCode(), health.body());
            }
        } finally {
            for (Socket socket : stalled) {
                socket.close();
            }
        }
    }

    @Test
    @Timeout(120)
    void aClientThatCompletesItsRequestInTimeIsServed() throws Exception {
        startServer();

        try (HttpClient client = RemoteHttpTestSupport.trustedClient(keyStore)) {
            HttpResponse<String> health = RemoteHttpTestSupport.send(
                    client, URI.create("https://127.0.0.1:" + port + "/api/v1/health"), "GET", admin.token(), null);

            assertEquals(200, health.statusCode(), health.body());
        }
    }

    private void startServer() throws Exception {
        keyStore = RemoteHttpTestSupport.createKeyStore(temp.resolve("server.p12"));
        Path auth = temp.resolve("remote-auth.txt");
        admin = MorpheusRemoteIdentityFile.create(auth, "admin", MorpheusRemoteRole.ADMIN);
        Path launcher = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                        ? "java.exe" : "java");
        List<String> command = new ArrayList<>(List.of(launcher.toString(), "-cp", System.getProperty("java.class.path")));
        command.addAll(List.of(
                "-Djdk.httpserver.maxConnections=" + MAX_CONNECTIONS,
                "-Dsun.net.httpserver.maxReqTime=" + BOUND_SECONDS,
                "-Dsun.net.httpserver.idleInterval=" + BOUND_SECONDS,
                "-Dsun.net.httpserver.clockTick=500"));
        command.addAll(List.of(
                PreAuthenticationBoundsChildServer.class.getName(),
                Files.createDirectories(temp.resolve("child")).toString(),
                keyStore.toString(),
                auth.toString(),
                "2"));
        child = new ProcessBuilder(command).redirectErrorStream(true).start();
        BufferedReader output = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8));
        Instant deadline = Instant.now().plusSeconds(60);
        StringBuilder seen = new StringBuilder();
        while (Instant.now().isBefore(deadline)) {
            String line = output.readLine();
            if (line == null) {
                break;
            }
            seen.append(line).append('\n');
            if (line.startsWith("PORT ")) {
                port = Integer.parseInt(line.substring("PORT ".length()).trim());
                Thread.ofVirtual().start(() -> drain(output));
                return;
            }
        }
        fail("the child server did not report its port: " + seen);
    }

    private static void drain(BufferedReader output) {
        try {
            while (output.readLine() != null) {
                continue;
            }
        } catch (IOException closed) {
            return;
        }
    }

    /** The peer ends the connection, by an end of stream or a reset, before {@code limit} has elapsed. */
    private static void assertClosedWithin(Socket socket, Duration limit) throws IOException {
        socket.setSoTimeout(500);
        InputStream input = socket.getInputStream();
        Instant deadline = Instant.now().plus(limit);
        byte[] buffer = new byte[1024];
        while (Instant.now().isBefore(deadline)) {
            try {
                if (input.read(buffer) == -1) {
                    return;
                }
            } catch (SocketTimeoutException stillOpen) {
                continue;
            } catch (IOException ended) {
                return;
            }
        }
        fail("the connection was still open after " + limit);
    }
}
