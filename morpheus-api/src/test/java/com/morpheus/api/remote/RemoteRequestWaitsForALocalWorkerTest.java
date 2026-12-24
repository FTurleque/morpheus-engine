package com.morpheus.api.remote;

import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.api.BoundedWait;
import com.morpheus.api.local.DatabaseCallWorkers;
import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.provider.SpecificationProvider;
import com.morpheus.application.reference.ExternalIntegrationStatus;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A request the remote facade has admitted waits for a local worker like any other: the workers follow the database,
 * not the facade's own ceiling (ADR-0159).
 *
 * <p>Every worker of the local server is held by a registration whose provider does not answer, asked through the
 * facade. A registration is a write, and a write takes no response slot of the facade before it is answered
 * ({@code MorpheusRemoteProxyTransport}): the facade has request places and response slots left, so what the next
 * reads meet is the admission of the local server and nothing else.</p>
 */
class RemoteRequestWaitsForALocalWorkerTest {
    private static final Duration ANSWER_BOUND = Duration.ofSeconds(60);
    /** Far more than a free worker needs to answer, far less than {@link DatabaseCallWorkers#ADMISSION_WAIT}. */
    private static final Duration STILL_WAITING = Duration.ofSeconds(1);

    @TempDir
    Path temp;

    private final AtomicInteger holding = new AtomicInteger();
    private final Semaphore release = new Semaphore(0);

    @Test
    void anAdmittedRemoteRequestWaitsForAWorkerThenIsServedOrRefusedByName() throws Exception {
        int workers = DatabaseCallWorkers.DATABASE_WORKERS;
        assertTrue(MorpheusRemoteHttpServer.DEFAULT_MAX_CONCURRENT_REQUESTS > workers + 2,
                "the facade admits the requests this test sends beyond the workers");
        Path auth = temp.resolve("remote-auth.txt");
        String token = MorpheusRemoteIdentityFile.create(auth, "admin", MorpheusRemoteRole.ADMIN).token();
        Path keyStore = RemoteHttpTestSupport.createKeyStore(temp.resolve("server.p12"));

        try (HttpClient client = RemoteHttpTestSupport.trustedClient(keyStore);
             MorpheusRemoteHttpServer server = start(auth, keyStore)) {
            String base = "https://127.0.0.1:" + server.port() + "/api/v1";
            List<CompletableFuture<HttpResponse<String>>> held = new ArrayList<>();
            try {
                for (int number = 0; number < workers; number++) {
                    held.add(register(client, base, token));
                }
                BoundedWait.until("every local worker to be held", Duration.ofSeconds(30),
                        BoundedWait.LOCAL_COUNTER_POLL, () -> holding.get() == workers, () -> "held=" + holding.get());

                CompletableFuture<HttpResponse<String>> served = send(client, base + "/projects", token);
                assertEquals(200, answer(send(client, base + "/health", token)).statusCode(),
                        "health needs no worker");
                assertNull(served.copy().completeOnTimeout(null, STILL_WAITING.toMillis(), TimeUnit.MILLISECONDS).get(),
                        "an admitted request waits while every worker is taken");
                release.release();
                assertEquals(200, answer(served).statusCode(), "the worker given back serves the request that waited");

                held.add(register(client, base, token));
                BoundedWait.until("the freed worker to be held again", Duration.ofSeconds(30),
                        BoundedWait.LOCAL_COUNTER_POLL, () -> holding.get() == workers + 1,
                        () -> "held=" + holding.get());
                List<CompletableFuture<HttpResponse<String>>> refused = List.of(
                        send(client, base + "/projects", token), send(client, base + "/readiness", token));
                for (CompletableFuture<HttpResponse<String>> request : refused) {
                    HttpResponse<String> response = answer(request);
                    assertEquals(429, response.statusCode(), response.body());
                    assertTrue(response.body().contains("\"code\":\"LOCAL_SERVER_BUSY\""), response.body());
                    assertEquals("1", response.headers().firstValue("Retry-After").orElse(""),
                            "the refusal keeps the delay the local server gave");
                }
            } finally {
                release.release(held.size());
            }
            for (CompletableFuture<HttpResponse<String>> request : held) {
                assertEquals(400, answer(request).statusCode(), "the registration ran to its end: no provider supports it");
            }
            assertEquals(200, answer(send(client, base + "/readiness", token)).statusCode(),
                    "readiness answers again once a worker is free");
        }
    }

    /** Supports no workspace, and says so only once released: a registration that holds its worker. */
    private final class ProviderThatHoldsItsWorker implements SpecificationProvider {
        private final SpecificationProvider delegate = new OpenSpecSpecificationProvider();

        @Override
        public ProviderId id() {
            return delegate.id();
        }

        @Override
        public String version() {
            return delegate.version();
        }

        @Override
        public boolean remote() {
            return delegate.remote();
        }

        @Override
        public ProviderProbeResult probe(Path workspaceRoot) {
            holding.incrementAndGet();
            release.acquireUninterruptibly();
            return delegate.probe(workspaceRoot);
        }
    }

    private CompletableFuture<HttpResponse<String>> register(HttpClient client, String base, String token) {
        String body = "{\"workspace\":\"" + workspaces().toString().replace("\\", "\\\\") + "\"}";
        return client.sendAsync(
                request(base + "/projects", token).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static CompletableFuture<HttpResponse<String>> send(HttpClient client, String uri, String token) {
        return client.sendAsync(request(uri, token).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpRequest.Builder request(String uri, String token) {
        return HttpRequest.newBuilder(URI.create(uri)).timeout(ANSWER_BOUND).header("Authorization", "Bearer " + token);
    }

    private Path workspaces() {
        return temp.resolve("allowed-workspaces");
    }

    private static HttpResponse<String> answer(CompletableFuture<HttpResponse<String>> request) throws Exception {
        return request.get(ANSWER_BOUND.toSeconds(), TimeUnit.SECONDS);
    }

    private MorpheusRemoteHttpServer start(Path auth, Path keyStore) throws Exception {
        return MorpheusRemoteHttpServer.start(
                temp.resolve("morpheus.db"),
                temp.resolve("backups"),
                temp.resolve("provider-plugins"),
                AllowedWorkspaceRoots.of(List.of(Files.createDirectories(workspaces()))),
                "127.0.0.1",
                0,
                auth,
                keyStore,
                RemoteHttpTestSupport.KEYSTORE_PASSWORD.toCharArray(),
                MorpheusRemoteHttpServer.DEFAULT_MAX_CONCURRENT_REQUESTS,
                new ExternalReferenceResolverRegistry(List.of()),
                () -> new ExternalIntegrationStatus("MINOS", "DISABLED", false, "admission", Map.of()),
                new DisabledTechnicalContextProvider("NEXUS", "admission"),
                project -> ChangeWriteCapabilityObservation.denied("admission"),
                new PublishableProviderCatalog(List.of(new PublishableProvider(
                        new ProviderThatHoldsItsWorker(),
                        new OpenSpecSpecificationContentReader(),
                        OpenSpecSpecificationProvider.SOURCE_DIRECTORIES,
                        100))),
                OperationalRuntime.of(OperationalLogMode.OFF));
    }
}
