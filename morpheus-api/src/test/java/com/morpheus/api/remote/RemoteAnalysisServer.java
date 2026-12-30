package com.morpheus.api.remote;

import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.api.ApiTestProviders;
import com.morpheus.api.local.DatabaseCallWorkers;
import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

/**
 * A remote server with one identity per role, confined to one root, whose OpenSpec provider hands the test each
 * workspace before it reads it: a test sees that nothing was read, or holds an analysis for as long as it needs.
 */
public final class RemoteAnalysisServer implements AutoCloseable {
    /** The privileged ceiling of this many requests is one. */
    private static final int MAX_CONCURRENT = 4;

    private final Path database;
    private final Path writesJournal;
    private final String reader;
    private final String writer;
    private final String admin;
    private final HttpClient client;
    private final MorpheusRemoteHttpServer server;

    private RemoteAnalysisServer(Path directory, Path allowedRoot, Consumer<Path> beforeRead) throws Exception {
        database = directory.resolve("remote.db");
        writesJournal = directory.resolve(RemoteAccessJournal.WRITES_FILE_NAME);
        Path auth = directory.resolve("remote-auth.txt");
        reader = MorpheusRemoteIdentityFile.create(auth, "reader", MorpheusRemoteRole.READ).token();
        writer = MorpheusRemoteIdentityFile.create(auth, "writer", MorpheusRemoteRole.WRITE).token();
        admin = MorpheusRemoteIdentityFile.create(auth, "admin", MorpheusRemoteRole.ADMIN).token();
        Path keyStore = RemoteHttpTestSupport.createKeyStore(directory.resolve("server.p12"));
        client = RemoteHttpTestSupport.trustedClient(keyStore);
        server = MorpheusRemoteHttpServer.start(
                database,
                directory.resolve("backups"),
                directory.resolve("provider-plugins"),
                AllowedWorkspaceRoots.of(List.of(allowedRoot)),
                "127.0.0.1",
                0,
                auth,
                keyStore,
                RemoteHttpTestSupport.KEYSTORE_PASSWORD.toCharArray(),
                MAX_CONCURRENT,
                new ExternalReferenceResolverRegistry(List.of()),
                () -> new ExternalIntegrationStatus("MINOS", "DISABLED", false, "test", Map.of()),
                new DisabledTechnicalContextProvider("NEXUS", "test"),
                project -> ChangeWriteCapabilityObservation.denied("test"),
                ApiTestProviders.openSpecCalling(beforeRead),
                OperationalRuntime.of(OperationalLogMode.OFF));
    }

    public static RemoteAnalysisServer start(Path directory, Path allowedRoot, Consumer<Path> beforeRead)
            throws Exception {
        return new RemoteAnalysisServer(directory, allowedRoot, beforeRead);
    }

    public Path database() {
        return database;
    }

    public HttpResponse<String> asReader(String method, String path) throws Exception {
        return send(reader, method, path, null);
    }

    public HttpResponse<String> asWriter(String method, String path) throws Exception {
        return send(writer, method, path, null);
    }

    public HttpResponse<String> asWriter(String method, String path, String body) throws Exception {
        return send(writer, method, path, body);
    }

    public HttpResponse<String> asAdmin(String method, String path) throws Exception {
        return send(admin, method, path, null);
    }

    /** Puts a directory where the journal of the writes is expected, so that no record can be written there. */
    void makeTheJournalOfWritesUnusable() throws IOException {
        Files.delete(writesJournal);
        Files.createDirectory(writesJournal);
    }

    /** From now on the facade gives up a call to the local server after {@code deadline}, whatever its role. */
    void shortenTheUpstreamDeadline(Duration deadline) throws ReflectiveOperationException {
        Object transport = proxyTransport();
        Field upstream = field(transport, "client");
        upstream.set(transport, new HurriedClient((HttpClient) upstream.get(transport), deadline));
    }

    /** From now on the facade refuses a response of the local server of more than {@code bytes}. */
    void boundResponsesTo(int bytes) throws ReflectiveOperationException {
        Object transport = proxyTransport();
        field(transport, "maxResponseBytes").setInt(transport, bytes);
    }

    /**
     * Whether every database worker of the local server comes free within {@code wait}: a worker is given back once its
     * request has ended, the one the facade no longer waits for included. Closing the server would interrupt it instead.
     */
    boolean everyWorkerIsFreeWithin(Duration wait) throws ReflectiveOperationException, InterruptedException {
        Object local = field(server, "localServer").get(server);
        Object offloading = field(local, "server").get(local);
        Object workers = field(offloading, "workers").get(offloading);
        Semaphore admission = (Semaphore) field(workers, "admission").get(workers);
        boolean free = admission.tryAcquire(
                DatabaseCallWorkers.DATABASE_WORKERS, wait.toMillis(), TimeUnit.MILLISECONDS);
        if (free) {
            admission.release(DatabaseCallWorkers.DATABASE_WORKERS);
        }
        return free;
    }

    @Override
    public void close() {
        server.close();
    }

    private HttpResponse<String> send(String token, String method, String path, String body) throws Exception {
        URI uri = URI.create("https://127.0.0.1:" + server.port() + "/api/v1" + path);
        return RemoteHttpTestSupport.send(client, uri, method, token, body);
    }

    private Object proxyTransport() throws ReflectiveOperationException {
        return field(server, "proxyTransport").get(server);
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** The client of the facade, with a timeout of its own in place of the one each request carries. */
    private static final class HurriedClient extends HttpClient {
        private final HttpClient delegate;
        private final Duration timeout;

        private HurriedClient(HttpClient delegate, Duration timeout) {
            this.delegate = delegate;
            this.timeout = timeout;
        }

        private HttpRequest hurried(HttpRequest request) {
            return HttpRequest.newBuilder(request, (name, value) -> true).timeout(timeout).build();
        }

        @Override
        public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler)
                throws IOException, InterruptedException {
            return delegate.send(hurried(request), handler);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> handler) {
            return delegate.sendAsync(hurried(request), handler);
        }

        @Override
        public <T> CompletableFuture<HttpResponse<T>> sendAsync(
                HttpRequest request, HttpResponse.BodyHandler<T> handler, HttpResponse.PushPromiseHandler<T> push) {
            return delegate.sendAsync(hurried(request), handler, push);
        }

        @Override
        public Optional<CookieHandler> cookieHandler() {
            return delegate.cookieHandler();
        }

        @Override
        public Optional<Duration> connectTimeout() {
            return delegate.connectTimeout();
        }

        @Override
        public Redirect followRedirects() {
            return delegate.followRedirects();
        }

        @Override
        public Optional<ProxySelector> proxy() {
            return delegate.proxy();
        }

        @Override
        public SSLContext sslContext() {
            return delegate.sslContext();
        }

        @Override
        public SSLParameters sslParameters() {
            return delegate.sslParameters();
        }

        @Override
        public Optional<Authenticator> authenticator() {
            return delegate.authenticator();
        }

        @Override
        public Version version() {
            return delegate.version();
        }

        @Override
        public Optional<Executor> executor() {
            return delegate.executor();
        }
    }
}
