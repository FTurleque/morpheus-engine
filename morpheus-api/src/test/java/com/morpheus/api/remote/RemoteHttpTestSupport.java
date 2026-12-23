package com.morpheus.api.remote;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.time.Duration;
import java.util.Locale;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult.HandshakeStatus;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/** Ephemeral TLS material and a bearer-aware client, shared by the remote HTTPS facade tests. */
final class RemoteHttpTestSupport {
    static final String KEYSTORE_PASSWORD = "changeit";
    private static final String CERTIFICATE_ALIAS = "morpheus-test";
    static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    /** A handshake of two engines settles within a few dozen steps; the bound turns a stuck one into a failure. */
    private static final int MAX_HANDSHAKE_STEPS = 1_000;

    private RemoteHttpTestSupport() {
    }

    static HttpResponse<String> send(HttpClient client, URI uri, String method, String token, String body)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(REQUEST_TIMEOUT);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        builder.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    static Path createKeyStore(Path keyStore) throws Exception {
        Path javaHome = Path.of(System.getProperty("java.home"));
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        Path keytool = javaHome.resolve("bin").resolve(windows ? "keytool.exe" : "keytool");
        Process process = new ProcessBuilder(
                keytool.toString(),
                "-genkeypair",
                "-alias", CERTIFICATE_ALIAS,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "2",
                "-storetype", "PKCS12",
                "-keystore", keyStore.toString(),
                "-storepass", KEYSTORE_PASSWORD,
                "-keypass", KEYSTORE_PASSWORD,
                "-dname", "CN=localhost",
                "-ext", "SAN=DNS:localhost,IP:127.0.0.1",
                "-noprompt")
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        return keyStore;
    }

    /**
     * A client that trusts exactly the certificate the test server was given, and nothing else.
     *
     * <p>The obvious shortcut is a TrustManager that accepts every chain. It works, and it quietly removes the
     * only part of TLS these tests could still get wrong: a facade that served the wrong certificate, or none,
     * would pass. Trusting this one certificate keeps the handshake a real assertion -- and keeps a
     * trust-anything pattern out of a shared helper, where it would be copied into the next test that needs a
     * client.</p>
     *
     * <p>The connect timeout is the request's own budget: the JDK client stops its connect timer only once the TLS
     * handshake is over ({@code TrustedClientHandshakeBudgetTest}). What these tests prove is what the facade
     * answers, not how fast a JVM loads its TLS classes: {@link #trustedContext} has loaded them before the first
     * request starts its timer. A facade that never completes the handshake still fails at the request budget.</p>
     */
    static HttpClient trustedClient(Path keyStore) throws Exception {
        return HttpClient.newBuilder()
                .sslContext(trustedContext(keyStore))
                .connectTimeout(REQUEST_TIMEOUT)
                .build();
    }

    /**
     * The same pinned trust, for tests that need a raw {@code SSLSocket} rather than an {@code HttpClient}.
     *
     * <p>The context has already negotiated one handshake in memory when it is returned. The first handshake of a JVM
     * loads some five hundred JDK classes, and the module's parallel SQLite tests keep the system disk of a Windows
     * runner so busy that one read waits 50 to 100 milliseconds: the threads of that handshake use next to no processor
     * time and wait for the disk, for more than thirty seconds in the worst runs. That wait belongs to no request, so
     * it happens here, where nothing times it. Once the classes are loaded a handshake takes milliseconds.</p>
     */
    static SSLContext trustedContext(Path keyStore) throws Exception {
        KeyStore server = loadKeyStore(keyStore);
        Certificate certificate = server.getCertificate(CERTIFICATE_ALIAS);
        assertNotNull(certificate, "the generated test keystore must expose its certificate");

        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry(CERTIFICATE_ALIAS, certificate);

        TrustManagerFactory trustManagers =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trustManagers.init(trusted);

        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trustManagers.getTrustManagers(), null);
        negotiateInMemory(serverContext(keyStore), context);
        return context;
    }

    /** The context of a server that presents the certificate {@link #trustedContext} trusts. */
    static SSLContext serverContext(Path keyStore) throws Exception {
        KeyStore server = loadKeyStore(keyStore);
        KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(server, KEYSTORE_PASSWORD.toCharArray());
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagers.getKeyManagers(), null, null);
        return context;
    }

    private static KeyStore loadKeyStore(Path keyStore) throws Exception {
        KeyStore loaded = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(keyStore)) {
            loaded.load(input, KEYSTORE_PASSWORD.toCharArray());
        }
        return loaded;
    }

    private static void negotiateInMemory(SSLContext serverContext, SSLContext clientContext) throws IOException {
        SSLEngine server = serverContext.createSSLEngine();
        server.setUseClientMode(false);
        SSLEngine client = clientContext.createSSLEngine("127.0.0.1", 443);
        client.setUseClientMode(true);
        SSLParameters parameters = client.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        parameters.setApplicationProtocols(new String[] {"h2", "http/1.1"});
        client.setSSLParameters(parameters);

        ByteBuffer toServer = ByteBuffer.allocate(2 * client.getSession().getPacketBufferSize());
        ByteBuffer toClient = ByteBuffer.allocate(2 * server.getSession().getPacketBufferSize());
        client.beginHandshake();
        server.beginHandshake();
        for (int step = 0; step < MAX_HANDSHAKE_STEPS; step++) {
            advance(client, toClient, toServer);
            advance(server, toServer, toClient);
            if (client.getHandshakeStatus() == HandshakeStatus.NOT_HANDSHAKING
                    && server.getHandshakeStatus() == HandshakeStatus.NOT_HANDSHAKING) {
                return;
            }
        }
        fail("the in-memory handshake did not end: client " + client.getHandshakeStatus()
                + ", server " + server.getHandshakeStatus());
    }

    private static void advance(SSLEngine engine, ByteBuffer received, ByteBuffer sent) throws IOException {
        switch (engine.getHandshakeStatus()) {
            case NEED_TASK -> {
                for (Runnable task = engine.getDelegatedTask(); task != null; task = engine.getDelegatedTask()) {
                    task.run();
                }
            }
            case NEED_WRAP -> engine.wrap(ByteBuffer.allocate(0), sent);
            case NEED_UNWRAP -> {
                received.flip();
                engine.unwrap(received, ByteBuffer.allocate(engine.getSession().getApplicationBufferSize()));
                received.compact();
            }
            default -> { }
        }
    }
}
