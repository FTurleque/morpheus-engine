package com.morpheus.api.remote;

import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.api.local.DatabaseCallWorkers;
import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.api.local.MorpheusInternalCapability;
import com.morpheus.api.transport.BoundaryFailureMessage;
import com.morpheus.api.transport.MorpheusHttpRouteTable;
import com.morpheus.api.transport.TimedBoundedInputReader;
import com.morpheus.api.transport.TimedBoundedResponseWriter;
import com.morpheus.api.transport.UnforeseenFailureTrace;
import com.morpheus.application.context.TechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityResolver;
import com.morpheus.application.operability.ExhaustiveShutdown;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.reference.ExternalIntegrationStatusProvider;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.store.sqlite.runtime.SqliteServerMaintenance;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsServer;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * M26 opt-in HTTPS facade for team/remote use.
 *
 * <p>The existing local API remains an internal loopback server. Authentication headers are consumed by this
 * facade and are never forwarded to that internal HTTP hop. The private hop is independently protected by a
 * per-process capability that is never exposed through the remote API.</p>
 */
public final class MorpheusRemoteHttpServer implements AutoCloseable {
    public static final int DEFAULT_MAX_CONCURRENT_REQUESTS = 64;
    public static final int MAX_CONCURRENT_REQUESTS = 512;
    /**
     * The time a connection has, counted from its acceptance, to finish its TLS handshake and send the headers of its
     * request, and to stay idle between two requests. The launch of the remote mode hands it to {@code jdk.httpserver}.
     */
    public static final Duration PRE_REQUEST_TIMEOUT = Duration.ofSeconds(20);
    /** Open connections allowed per concurrent request, those still holding no request included. */
    public static final int OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST = 4;
    static final int MAX_PROXY_RESPONSE_BYTES = 16 * 1024 * 1024;
    static final int MAX_PROXY_IN_FLIGHT_BYTES = 128 * 1024 * 1024;
    static final int MAX_KEYSTORE_BYTES = 4 * 1024 * 1024;
    static final Duration REQUEST_BODY_READ_TIMEOUT = Duration.ofSeconds(15);
    static final Duration IN_FLIGHT_GRACE = Duration.ofSeconds(5);
    /**
     * How long the facade waits for a backup once a database worker holds it: the deadline of a relayed write or
     * administration call ({@link MorpheusRemoteProxyTransport.UpstreamDeadline#WRITE}), so that the facade's own
     * administration work is bounded like the work it relays.
     */
    static final Duration BACKUP_DEADLINE = MorpheusRemoteProxyTransport.UpstreamDeadline.WRITE.timeout();
    static final String DATABASE_WORKERS_BUSY = "DATABASE_WORKERS_BUSY";
    static final String BACKUP_TIMEOUT = "BACKUP_TIMEOUT";
    private static final int MAX_PROXY_RESPONSE_SLOTS = MAX_PROXY_IN_FLIGHT_BYTES / MAX_PROXY_RESPONSE_BYTES;
    private static final int MAX_REQUEST_BYTES = MorpheusHttpServer.MAX_REQUEST_BODY_BYTES;
    private static final int MAX_PRESENTED_BEARER_CHARS = 1024;

    private final HttpsServer server;
    private final ExecutorService executor;
    private final MorpheusHttpServer localServer;
    private final SqliteServerMaintenance.ServerLease lease;
    private final SqliteServerMaintenance maintenance;
    private final Path databasePath;
    private final Path backupDirectory;
    private final Path authFile;
    private final MorpheusRemoteIdentitySnapshotCache identityCache;
    private final Semaphore authenticationConcurrency;
    private final Semaphore concurrency;
    private final Semaphore privilegedConcurrency;
    private final Semaphore observabilityConcurrency;
    private final MorpheusRemoteRuntimeState runtime;
    private final OperationalRuntime operational;
    private final TimedBoundedResponseWriter boundedResponses = new TimedBoundedResponseWriter();
    private final MorpheusRemoteResponseWriter responses = new MorpheusRemoteResponseWriter(boundedResponses);
    private final MorpheusRemoteProxyTargetResolver proxyTargets;
    private final MorpheusRemoteProxyTransport proxyTransport;
    private final RemoteAccessJournal accessJournal;
    private final DatabaseCallWorkers databaseWorkers = new DatabaseCallWorkers(
            "morpheus-remote-database-worker-", DatabaseCallWorkers.DATABASE_WORKERS, DatabaseCallWorkers.ADMISSION_WAIT);

    // Wires together every transport, persistence, and access-control collaborator of the remote HTTPS facade
    // explicitly, per MorpheusMain's explicit-wiring convention (see .claude/rules/architecture.md, "Pas de
    // framework, pas de magie"); grouping these into holder records would blur which parameter carries a
    // security-sensitive capability (internalCapability, authFile) for this security-critical class.
    @SuppressWarnings("java:S107")
    MorpheusRemoteHttpServer(
            HttpsServer server,
            ExecutorService executor,
            MorpheusHttpServer localServer,
            MorpheusInternalCapability internalCapability,
            SqliteServerMaintenance.ServerLease lease,
            SqliteServerMaintenance maintenance,
            Path databasePath,
            Path backupDirectory,
            Path providerPluginDirectory,
            AllowedWorkspaceRoots allowedWorkspaceRoots,
            Path authFile,
            int maxConcurrentRequests,
            OperationalRuntime operational) {
        this.server = server;
        this.operational = Objects.requireNonNull(operational, "operational");
        this.executor = executor;
        this.localServer = localServer;
        this.lease = lease;
        this.maintenance = maintenance;
        this.databasePath = databasePath.toAbsolutePath().normalize();
        this.backupDirectory = backupDirectory.toAbsolutePath().normalize();
        this.authFile = Objects.requireNonNull(authFile, "authFile").toAbsolutePath().normalize();
        this.identityCache = new MorpheusRemoteIdentitySnapshotCache(this.authFile);
        this.accessJournal = RemoteAccessJournal.beside(this.authFile, operational.metrics());
        this.authenticationConcurrency = new Semaphore(authenticationConcurrencyLimit(maxConcurrentRequests), true);
        this.concurrency = new Semaphore(maxConcurrentRequests, true);
        this.privilegedConcurrency = new Semaphore(privilegedConcurrencyLimit(maxConcurrentRequests), true);
        this.observabilityConcurrency = new Semaphore(observabilityConcurrencyLimit(maxConcurrentRequests), true);
        this.runtime = new MorpheusRemoteRuntimeState(
                maxConcurrentRequests,
                privilegedConcurrencyLimit(maxConcurrentRequests),
                REQUEST_BODY_READ_TIMEOUT,
                MAX_PROXY_RESPONSE_BYTES,
                MAX_PROXY_IN_FLIGHT_BYTES,
                MAX_PROXY_RESPONSE_SLOTS);
        this.proxyTargets = new MorpheusRemoteProxyTargetResolver(
                localServer.port(), providerPluginDirectory, allowedWorkspaceRoots);
        this.proxyTransport = new MorpheusRemoteProxyTransport(
                internalCapability, runtime, MAX_PROXY_RESPONSE_BYTES, MAX_PROXY_RESPONSE_SLOTS, boundedResponses);
    }

    /** The number of connections the server holds open at once, authenticated or not, for a concurrent-request cap. */
    public static int maxOpenConnections(int maxConcurrentRequests) {
        if (maxConcurrentRequests < 1 || maxConcurrentRequests > MAX_CONCURRENT_REQUESTS) {
            throw new IllegalArgumentException(
                    "maxConcurrentRequests must be between 1 and " + MAX_CONCURRENT_REQUESTS);
        }
        return maxConcurrentRequests * OPEN_CONNECTIONS_PER_CONCURRENT_REQUEST;
    }

    public static MorpheusRemoteHttpServer start(
            Path databasePath,
            Path backupDirectory,
            Path providerPluginDirectory,
            AllowedWorkspaceRoots allowedWorkspaceRoots,
            String host,
            int port,
            Path authFile,
            Path keyStorePath,
            char[] keyStorePassword,
            int maxConcurrentRequests,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            PublishableProviderCatalog providers,
            OperationalRuntime operational) {
        return MorpheusRemoteHttpServerBootstrap.start(
                databasePath,
                backupDirectory,
                providerPluginDirectory,
                allowedWorkspaceRoots,
                host,
                port,
                authFile,
                keyStorePath,
                keyStorePassword,
                maxConcurrentRequests,
                resolverRegistry,
                minosStatus,
                technicalContextProvider,
                writeCapabilityResolver,
                providers,
                operational);
    }

    static void validateStartupIdentities(
            List<MorpheusRemoteIdentityFile.Identity> identities,
            Instant now) {
        Objects.requireNonNull(identities, "identities");
        Objects.requireNonNull(now, "now");
        if (identities.isEmpty()) {
            throw new IllegalArgumentException("remote auth file contains no identities");
        }
        if (identities.stream().noneMatch(identity ->
                identity.role() == MorpheusRemoteRole.ADMIN && identity.isActiveAt(now))) {
            throw new IllegalArgumentException("remote auth file must contain at least one active ADMIN identity");
        }
    }

    public String host() {
        return server.getAddress().getAddress().getHostAddress();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public URI baseUri() {
        return URI.create("https://" + hostForUri(host()) + ":" + port() + MorpheusHttpRouteTable.API_PREFIX);
    }

    // Every release runs even when an earlier one fails, and the first failure is the one the caller sees. The
    // exclusive server lease is released last and matters most: skipping it would keep the database reserved for
    // the rest of the process while the facade reports itself shut down.
    @Override
    public void close() {
        ExhaustiveShutdown.releaseAll(
                "cannot shut down the MORPHEUS remote HTTPS server",
                () -> server.stop(0),
                this::finishInFlightRequests,
                databaseWorkers::close,
                boundedResponses::close,
                localServer::close,
                lease::close);
    }

    /**
     * Lets the requests already being served write their access record before the facade reports itself shut down.
     *
     * <p>{@code server.stop(0)} closes the connections but returns while handlers still run, and a handler journals
     * its outcome after its exchange is closed. Interrupting them at once would lose that record, and the journal
     * could recreate its file after the caller has moved on. A handler whose connection is gone finishes quickly;
     * one that does not within {@link #IN_FLIGHT_GRACE} is interrupted.</p>
     */
    private void finishInFlightRequests() throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(IN_FLIGHT_GRACE.toMillis(), TimeUnit.MILLISECONDS)) {
            executor.shutdownNow();
        }
    }

    /**
     * Serves one exchange, and absorbs the one failure that has nowhere left to be reported.
     *
     * <p>When a client stops draining its response, the deadline in {@link TimedBoundedResponseWriter} reclaims
     * the connection -- which is also the only channel an error envelope could have travelled on. The abandoned
     * request is counted and the exchange ends; every slot it held is given back by the inner {@code finally}
     * either way.</p>
     */
    void handle(HttpExchange exchange) throws IOException {
        try {
            serve(exchange);
        } catch (TimedBoundedResponseWriter.ResponseWriteTimeoutException abandoned) {
            runtime.recordResponseWriteTimeout();
        }
    }

    private void serve(HttpExchange exchange) throws IOException {
        long t0 = System.nanoTime(); long t1 = 0, t2 = 0, t3 = 0;
        String requestId = UUID.randomUUID().toString();
        responses.applySecurityHeaders(exchange.getResponseHeaders(), requestId);
        runtime.recordRequest();
        boolean requestSlot = false;
        // Zero means no privileged slot is held: privilegedRequestStarted() never issues that ticket. One piece
        // of state instead of a flag beside it, because a flag and a ticket can disagree and a ticket cannot.
        long privilegedTicket = 0L;
        // Null until the request is attributed: a principal and a route it asked for. Nothing before that is recorded.
        RemoteAccessJournal.Request attributed = null;
        try {
            if (!authenticationConcurrency.tryAcquire()) {
                runtime.recordThrottledRequest();
                throw new RemoteFailure(
                        429,
                        "AUTHENTICATION_BUSY",
                        "remote authentication concurrency limit reached");
            }
            MorpheusRemoteIdentityFile.Identity identity;
            try {
                identity = authenticate(exchange);
            } finally {
                authenticationConcurrency.release();
            }

            t1 = System.nanoTime();
            MorpheusRemoteRoutePolicy.Authorization route =
                    authorize(exchange.getRequestMethod(), exchange.getRequestURI().getRawPath());
            attributed = new RemoteAccessJournal.Request(
                    requestId, identity.principal(), identity.role(), route.role(),
                    exchange.getRequestMethod(), route.template());
            if (!identity.role().allows(route.role())) {
                runtime.recordAuthorizationFailure();
                responses.sendError(
                        exchange,
                        403,
                        "FORBIDDEN",
                        "authenticated principal is not authorized for this operation");
                return;
            }

            if (!accessJournal.accepted(attributed)) {
                throw new RemoteFailure(
                        503,
                        RemoteAccessJournal.REFUSAL,
                        "the access journal cannot be written; a write or an administration request is not served "
                                + "without its record");
            }

            if (route.names("server/status")) {
                requireMethod(exchange, "GET");
                t2 = System.nanoTime();
                serveStatus(exchange);
                t3 = System.nanoTime();
                return;
            }

            privilegedTicket = acquirePrivilegedTicket(exchange.getRequestMethod(), route.role());

            if (!concurrency.tryAcquire()) {
                if (privilegedTicket != 0L) {
                    runtime.recordThrottledPrivilegedRequest();
                } else {
                    runtime.recordThrottledRequest();
                }
                throw new RemoteFailure(429, "TOO_MANY_REQUESTS", "remote request concurrency limit reached");
            }
            requestSlot = true;
            runtime.requestStarted();

            if (route.names("server/backups")) {
                requireMethod(exchange, "POST");
                requireEmptyBody(exchange);
                responses.sendSuccess(exchange, 201, backupView(backupOnADatabaseWorker()));
                return;
            }
            proxy(exchange, route);
        } catch (RemoteFailure failure) {
            renderFailure(exchange, failure);
        } catch (IllegalArgumentException failure) {
            responses.sendError(exchange, 400, "BAD_REQUEST", BoundaryFailureMessage.safe(failure));
        } catch (RuntimeException failure) {
            UnforeseenFailureTrace.record(operational.recorder(), failure);
            responses.sendError(exchange, 500, "INTERNAL_ERROR", "internal MORPHEUS remote server error");
        } finally {
            if (requestSlot) {
                runtime.requestFinished();
                concurrency.release();
            }
            if (privilegedTicket != 0L) {
                runtime.privilegedRequestFinished(privilegedTicket);
                privilegedConcurrency.release();
            }
            // The exchange is closed before the record is written, never after: once a response is sent, the server
            // drops a connection whose request body it finds unread, and close is what reads it. A file write between
            // the two let it win that race after a refusal sent without reading the body, and the client's next
            // request went to a connection being closed.
            int status = exchange.getResponseCode();
            exchange.close();
            long t4 = System.nanoTime();
            if (attributed != null) {
                accessJournal.completed(attributed, status);
            }
            long t5 = System.nanoTime();
            System.out.println("[DBG] served " + exchange.getRequestMethod() + " " + exchange.getRequestURI() + " in " + t0 / 1000 + " auth " + (t1 - t0) / 1000 + " route " + (t2 - t1) / 1000 + " send " + (t3 - t2) / 1000 + " close " + (t4 - t3) / 1000 + " journal " + (t5 - t4) / 1000 + " " + Thread.currentThread());
        }
    }

    /**
     * Takes the write/admin slot when the route needs one, and reports which slot is held.
     *
     * <p>Returns zero for a route that needs no privileged slot, which is also what the caller gives back: a
     * ticket is never zero once issued, so the ticket alone says whether a slot is held. A refusal throws before
     * any slot exists, so there is nothing to release on that path.</p>
     */
    private long acquirePrivilegedTicket(String method, MorpheusRemoteRole role) {
        if (!usesPrivilegedConcurrency(method, role)) return 0L;
        if (!privilegedConcurrency.tryAcquire()) {
            runtime.recordThrottledPrivilegedRequest();
            throw new RemoteFailure(
                    429,
                    "PRIVILEGED_CONCURRENCY_LIMIT",
                    "remote write/admin concurrency limit reached");
        }
        return runtime.privilegedRequestStarted();
    }

    /**
     * The one SQLite call the facade makes itself, on a database worker: its request's virtual thread parks instead of
     * holding a carrier while the driver waits on a busy database (ADR-0159).
     */
    private SqliteServerMaintenance.BackupVerification backupOnADatabaseWorker() throws IOException {
        try {
            return databaseWorkers.call(new BackupCall(maintenance, databasePath, backupDirectory), BACKUP_DEADLINE);
        } catch (DatabaseCallWorkers.RefusedCall refused) {
            if (refused.refusal() == DatabaseCallWorkers.Refusal.NO_WORKER_IN_TIME) {
                runtime.recordThrottledPrivilegedRequest();
                throw new RemoteFailure(429, DATABASE_WORKERS_BUSY,
                        "every database worker of the remote facade stayed taken; retry the backup later");
            }
            throw new RemoteFailure(504, BACKUP_TIMEOUT,
                    "the backup exceeded the remote facade's timeout; it may still complete: "
                            + "do not assume it failed before retrying");
        }
    }

    /**
     * Renders a decided failure, and records what kind it was.
     *
     * <p>The challenge header belongs with the authentication counter rather than in a second test of the same
     * status: they are one decision about one outcome, and splitting them is how one of them later moves.</p>
     */
    private void renderFailure(HttpExchange exchange, RemoteFailure failure) throws IOException {
        if (failure.status == 401) {
            runtime.recordAuthenticationFailure();
            exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer realm=\"morpheus\"");
        }
        if (failure.status == 403) runtime.recordAuthorizationFailure();
        if (failure.status == 405) {
            exchange.getResponseHeaders().set(
                    "Allow", MorpheusRemoteRoutePolicy.allowedMethods(exchange.getRequestURI().getRawPath()));
        }
        responses.sendError(exchange, failure.status, failure.code, failure.getMessage());
    }

    /**
     * Answers the runtime status outside the request budget it reports on.
     *
     * <p>Status is the one route an operator needs precisely when the facade is saturated. Admitted through the
     * same semaphore as the traffic it describes, a server at its request ceiling would answer 429 to the question
     * "why are you at your ceiling?". It reads process-local counters, touches no database
     * and makes no upstream call, so it does not belong in that budget -- but it is still authenticated,
     * authorized and separately bounded, so an authenticated reader cannot turn it into an unmetered lane.</p>
     */
    private void serveStatus(HttpExchange exchange) throws IOException {
        if (!observabilityConcurrency.tryAcquire()) {
            runtime.recordThrottledRequest();
            throw new RemoteFailure(429, "TOO_MANY_REQUESTS", "remote status concurrency limit reached");
        }
        try {
            responses.sendSuccess(exchange, 200, runtime.status(host(), port()));
        } finally {
            observabilityConcurrency.release();
        }
    }

    private MorpheusRemoteIdentityFile.Identity authenticate(HttpExchange exchange) {
        List<String> values = exchange.getRequestHeaders().get("Authorization");
        if (values == null || values.size() != 1) {
            throw new RemoteFailure(401, "UNAUTHENTICATED", "valid Bearer authentication is required");
        }
        String header = values.getFirst();
        if (header == null || header.length() < 8 || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new RemoteFailure(401, "UNAUTHENTICATED", "valid Bearer authentication is required");
        }
        String token = header.substring(7).trim();
        if (token.isBlank() || token.length() > MAX_PRESENTED_BEARER_CHARS) {
            throw new RemoteFailure(401, "UNAUTHENTICATED", "valid Bearer authentication is required");
        }
        final Optional<MorpheusRemoteIdentityFile.Identity> authenticated;
        try {
            authenticated = identityCache.authenticate(token);
        } catch (IllegalArgumentException failure) {
            throw new RemoteFailure(503, "AUTH_STORE_UNAVAILABLE", "remote authentication store is unavailable");
        }
        return authenticated.orElseThrow(() -> new RemoteFailure(
                401, "UNAUTHENTICATED", "valid Bearer authentication is required"));
    }

    static Optional<MorpheusRemoteIdentityFile.Identity> authenticateCurrent(Path authFile, String token) {
        return MorpheusRemoteIdentityFile.authenticate(MorpheusRemoteIdentityFile.load(authFile), token);
    }

    private MorpheusRemoteRoutePolicy.Authorization authorize(String rawMethod, String rawPath) {
        try {
            return MorpheusRemoteRoutePolicy.authorize(rawMethod, rawPath);
        } catch (MorpheusRemoteRoutePolicy.RoutePolicyException failure) {
            throw new RemoteFailure(failure.status(), failure.code(), failure.getMessage());
        }
    }

    static boolean usesPrivilegedConcurrency(String rawMethod, MorpheusRemoteRole role) {
        String method = Objects.requireNonNull(rawMethod, "rawMethod").toUpperCase(Locale.ROOT);
        return role == MorpheusRemoteRole.WRITE
                || role == MorpheusRemoteRole.ADMIN && !method.equals("GET") && !method.equals("HEAD");
    }

    static int authenticationConcurrencyLimit(int maxConcurrentRequests) {
        if (maxConcurrentRequests < 1) throw new IllegalArgumentException("maxConcurrentRequests must be positive");
        return Math.max(4, Math.min(64, maxConcurrentRequests));
    }

    static int privilegedConcurrencyLimit(int maxConcurrentRequests) {
        if (maxConcurrentRequests < 1) throw new IllegalArgumentException("maxConcurrentRequests must be positive");
        return Math.max(1, (maxConcurrentRequests + 3) / 4);
    }

    /**
     * Capacity of the status lane, which is deliberately independent of {@code maxConcurrentRequests}.
     *
     * <p>It does not scale with configured request capacity because it is not request work: an operator polling
     * a saturated server needs a handful of concurrent status reads, not a proportional share of a budget that
     * is by then fully committed.</p>
     */
    static int observabilityConcurrencyLimit(int maxConcurrentRequests) {
        if (maxConcurrentRequests < 1) throw new IllegalArgumentException("maxConcurrentRequests must be positive");
        return 8;
    }

    private void proxy(HttpExchange exchange, MorpheusRemoteRoutePolicy.Authorization route) throws IOException {
        byte[] requestBody = readBoundedBody(exchange);
        URI requestUri = exchange.getRequestURI();
        if (route.names("provider-plugins/probe") && requestBody.length != 0) {
            throw new RemoteFailure(400, "BAD_REQUEST", "provider-plugin probe request body must be empty");
        }
        final URI target;
        try {
            target = proxyTargets.resolve(requestUri);
        } catch (MorpheusRemoteProxyTargetResolver.ResolutionException failure) {
            throw new RemoteFailure(failure.status(), failure.code(), failure.getMessage());
        }
        try {
            proxyTransport.forward(
                    exchange,
                    target,
                    requestBody,
                    route.upstreamDeadline());
        } catch (MorpheusRemoteProxyTransport.TransportException failure) {
            throw new RemoteFailure(failure.status(), failure.code(), failure.getMessage());
        }
    }

    private byte[] readBoundedBody(HttpExchange exchange) throws IOException {
        try {
            return TimedBoundedInputReader.read(
                    exchange.getRequestBody(), MAX_REQUEST_BYTES, REQUEST_BODY_READ_TIMEOUT, executor);
        } catch (TimedBoundedInputReader.LimitExceededException tooLarge) {
            throw new RemoteFailure(413, "PAYLOAD_TOO_LARGE", "request body exceeds " + MAX_REQUEST_BYTES + " bytes");
        } catch (TimedBoundedInputReader.ReadTimeoutException timeout) {
            runtime.recordRequestTimeout();
            throw new RemoteFailure(408, "REQUEST_TIMEOUT", "request body exceeded its read deadline");
        }
    }

    private void requireEmptyBody(HttpExchange exchange) throws IOException {
        if (readBoundedBody(exchange).length != 0) {
            throw new RemoteFailure(400, "BAD_REQUEST", "request body must be empty");
        }
    }

    private void requireMethod(HttpExchange exchange, String expected) {
        if (!exchange.getRequestMethod().equalsIgnoreCase(expected)) {
            throw new RemoteFailure(405, "METHOD_NOT_ALLOWED", "expected " + expected);
        }
    }

    /**
     * Remote projection of a backup verification.
     *
     * <p>The backup directory is server-configured and restore is offline-only, so a remote ADMIN never needs the
     * absolute pathname; sending it would only describe where the server keeps its data. The file name identifies
     * the backup, and the SHA-256 identifies its content. The local CLI keeps the full pathname because an operator
     * passes it straight back to {@code server backup verify --file}.</p>
     */
    private Map<String, Object> backupView(SqliteServerMaintenance.BackupVerification backup) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("fileName", fileNameOf(backup.path()));
        view.put("bytes", backup.bytes());
        view.put("sha256", backup.sha256());
        view.put("schemaVersion", backup.schemaVersion());
        view.put("integrityOk", backup.integrityOk());
        return Map.copyOf(view);
    }

    /** A filesystem root has no file name; fall back to the SHA-256 rather than dereferencing null. */
    private String fileNameOf(Path path) {
        Path fileName = path.getFileName();
        return fileName == null ? "" : fileName.toString();
    }

    private static String hostForUri(String host) {
        return host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    }


    /**
     * The backup the facade makes itself, run by a database worker and never on the request's thread. A named class
     * rather than a lambda, so that the rule on the bytecode sees where the SQLite call runs.
     */
    private static final class BackupCall
            implements DatabaseCallWorkers.DatabaseCall<SqliteServerMaintenance.BackupVerification> {
        private final SqliteServerMaintenance maintenance;
        private final Path databasePath;
        private final Path backupDirectory;

        private BackupCall(SqliteServerMaintenance maintenance, Path databasePath, Path backupDirectory) {
            this.maintenance = maintenance;
            this.databasePath = databasePath;
            this.backupDirectory = backupDirectory;
        }

        @Override
        public SqliteServerMaintenance.BackupVerification run() {
            return maintenance.createBackup(databasePath, backupDirectory);
        }
    }

    private static final class RemoteFailure extends RuntimeException {
        private final int status;
        private final String code;

        private RemoteFailure(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }
}
