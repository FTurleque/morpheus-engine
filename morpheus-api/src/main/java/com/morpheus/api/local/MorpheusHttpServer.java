package com.morpheus.api.local;

import com.morpheus.api.AllowedWorkspaceRoots;
import com.morpheus.api.MorpheusApiService;
import com.morpheus.api.MorpheusAugmentedContextApiService;
import com.morpheus.api.MorpheusCompositionApiService;
import com.morpheus.api.MorpheusControlledLifecycleApiService;
import com.morpheus.api.MorpheusExternalReferenceApiService;
import com.morpheus.api.MorpheusJarvisOrchestrationApiService;
import com.morpheus.api.MorpheusOperabilityApiService;
import com.morpheus.api.MorpheusPortfolioApiService;
import com.morpheus.api.routes.bodiless.MorpheusCompositionHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusDiagnosticsHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusExternalReferenceHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusIntegrationStatusHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusProviderPluginHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusRootHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusSpecificationsHttpRoutes;
import com.morpheus.api.routes.bodiless.MorpheusVersionsHttpRoutes;
import com.morpheus.api.routes.shareddecoder.MorpheusChangesHttpRoutes;
import com.morpheus.api.routes.shareddecoder.MorpheusPortfolioHttpRoutes;
import com.morpheus.api.routes.shareddecoder.MorpheusProjectRootHttpRoutes;
import com.morpheus.api.routes.shareddecoder.MorpheusProjectSyncHttpRoutes;
import com.morpheus.api.routes.shareddecoder.MorpheusRequirementsHttpRoutes;
import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.ApiSuccess;
import com.morpheus.api.transport.MorpheusHttpAllowedMethods;
import com.morpheus.api.transport.MorpheusHttpFailureResponses;
import com.morpheus.api.transport.MorpheusHttpPathParser;
import com.morpheus.api.transport.MorpheusHttpQuery;
import com.morpheus.api.transport.MorpheusHttpRequestDecoder;
import com.morpheus.api.transport.MorpheusHttpResponseWriter;
import com.morpheus.api.transport.MorpheusHttpRouteResponse;
import com.morpheus.api.transport.MorpheusHttpRouteTable;
import com.morpheus.application.context.TechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityResolver;
import com.morpheus.application.operability.ExhaustiveShutdown;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.reference.ExternalIntegrationStatusProvider;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;

/** Local HTTP server. Routing and HTTP translation only; business behavior stays in application services. */
public final class MorpheusHttpServer implements AutoCloseable {
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 8765;
    public static final int MAX_REQUEST_BODY_BYTES = 65_536;
    /** Name, in the data directory, of the file that holds the capability of a running local server. */
    public static final String LOCAL_CAPABILITY_FILE_NAME = "local-api-capability";
    /** Request header that carries the capability of a local server. */
    public static final String LOCAL_CAPABILITY_HEADER = "X-Morpheus-Local-Capability";
    static final Duration REQUEST_BODY_READ_TIMEOUT = Duration.ofSeconds(15);

    private final HttpServer server;
    private final ExecutorService executor;
    private final MorpheusApiService service;
    private final MorpheusExternalReferenceApiService externalReferenceService;
    private final MorpheusAugmentedContextApiService augmentedContextService;
    private final MorpheusJarvisOrchestrationApiService jarvisOrchestrationService;
    private final MorpheusControlledLifecycleApiService controlledLifecycleService;
    private final MorpheusCompositionApiService compositionService;
    private final MorpheusPortfolioApiService portfolioService;
    private final MorpheusHttpRequestDecoder requestDecoder;
    private final MorpheusHttpFailureResponses failureResponses;
    private final MorpheusRootHttpRoutes rootRoutes;
    private final MorpheusProjectRootHttpRoutes projectRootRoutes;
    private final MorpheusProjectSyncHttpRoutes projectSyncRoutes;
    private final MorpheusPortfolioHttpRoutes portfolioRoutes;
    private final MorpheusProviderPluginHttpRoutes providerPluginRoutes;
    private final MorpheusIntegrationStatusHttpRoutes integrationStatusRoutes;
    private final MorpheusCompositionHttpRoutes compositionRoutes;
    private final MorpheusSpecificationsHttpRoutes specificationsRoutes;
    private final MorpheusDiagnosticsHttpRoutes diagnosticsRoutes;
    private final MorpheusExternalReferenceHttpRoutes externalReferenceRoutes;
    private final MorpheusVersionsHttpRoutes versionsRoutes;
    private final MorpheusRequirementsHttpRoutes requirementsRoutes;
    private final MorpheusChangesHttpRoutes changesRoutes;
    private final MorpheusHttpResponseWriter responseWriter = new MorpheusHttpResponseWriter();
    private final MorpheusHttpPathParser pathParser = MorpheusHttpPathParser.api();
    private final MorpheusHttpAllowedMethods allowedMethods = new MorpheusHttpAllowedMethods(pathParser);

    MorpheusHttpServer(
            HttpServer server,
            ExecutorService executor,
            MorpheusApiService service,
            MorpheusExternalReferenceApiService externalReferenceService,
            MorpheusAugmentedContextApiService augmentedContextService,
            MorpheusJarvisOrchestrationApiService jarvisOrchestrationService,
            MorpheusControlledLifecycleApiService controlledLifecycleService,
            MorpheusCompositionApiService compositionService,
            MorpheusPortfolioApiService portfolioService,
            MorpheusOperabilityApiService operabilityService,
            boolean providerPluginProbeEnabled) {
        this.server = Objects.requireNonNull(server, "server");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.service = Objects.requireNonNull(service, "service");
        this.externalReferenceService = Objects.requireNonNull(externalReferenceService, "externalReferenceService");
        this.augmentedContextService = Objects.requireNonNull(augmentedContextService, "augmentedContextService");
        this.jarvisOrchestrationService = Objects.requireNonNull(jarvisOrchestrationService, "jarvisOrchestrationService");
        this.controlledLifecycleService = Objects.requireNonNull(controlledLifecycleService, "controlledLifecycleService");
        this.compositionService = Objects.requireNonNull(compositionService, "compositionService");
        this.portfolioService = Objects.requireNonNull(portfolioService, "portfolioService");
        this.requestDecoder = new MorpheusHttpRequestDecoder(
                MAX_REQUEST_BODY_BYTES, REQUEST_BODY_READ_TIMEOUT, this.executor);
        Objects.requireNonNull(operabilityService, "operabilityService");
        this.failureResponses = new MorpheusHttpFailureResponses(operabilityService.recorder(), allowedMethods, List.of());
        this.rootRoutes = new MorpheusRootHttpRoutes(this.service, operabilityService);
        this.projectRootRoutes = new MorpheusProjectRootHttpRoutes(this.service, this.requestDecoder);
        this.projectSyncRoutes = new MorpheusProjectSyncHttpRoutes(this.service, this.requestDecoder);
        this.portfolioRoutes = new MorpheusPortfolioHttpRoutes(this.portfolioService, this.requestDecoder);
        this.providerPluginRoutes = new MorpheusProviderPluginHttpRoutes(
                providerPluginProbeEnabled, operabilityService.recorder());
        this.integrationStatusRoutes = new MorpheusIntegrationStatusHttpRoutes(
                this.externalReferenceService, this.augmentedContextService);
        this.compositionRoutes = new MorpheusCompositionHttpRoutes(this.compositionService);
        this.specificationsRoutes = new MorpheusSpecificationsHttpRoutes(this.service);
        this.diagnosticsRoutes = new MorpheusDiagnosticsHttpRoutes(this.service);
        this.externalReferenceRoutes = new MorpheusExternalReferenceHttpRoutes(this.externalReferenceService);
        this.versionsRoutes = new MorpheusVersionsHttpRoutes(this.service);
        this.requirementsRoutes = new MorpheusRequirementsHttpRoutes(
                this.service, this.augmentedContextService, this.requestDecoder);
        this.changesRoutes = new MorpheusChangesHttpRoutes(
                this.service,
                this.augmentedContextService,
                this.jarvisOrchestrationService,
                this.controlledLifecycleService,
                this.requestDecoder);
    }

    public static MorpheusHttpServer start(Path databasePath, String host, int port) {
        return MorpheusLocalHttpServerBootstrap.start(databasePath, host, port);
    }

    /** A local server whose registrations and syncs go through the providers of {@code providers}. */
    public static MorpheusHttpServer start(
            Path databasePath, String host, int port, PublishableProviderCatalog providers) {
        return MorpheusLocalHttpServerBootstrap.start(databasePath, host, port, providers);
    }

    /** A local server whose operations are counted on {@code runtime}, which its {@code metrics} route serves. */
    public static MorpheusHttpServer start(Path databasePath, String host, int port, OperationalRuntime runtime) {
        return MorpheusLocalHttpServerBootstrap.start(databasePath, host, port, runtime);
    }

    public static MorpheusHttpServer start(
            Path databasePath,
            String host,
            int port,
            OperationalRuntime runtime,
            PublishableProviderCatalog providers) {
        return MorpheusLocalHttpServerBootstrap.start(databasePath, host, port, runtime, providers);
    }

    public static MorpheusHttpServer start(
            Path databasePath,
            String host,
            int port,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus) {
        return MorpheusLocalHttpServerBootstrap.start(databasePath, host, port, resolverRegistry, minosStatus);
    }

    public static MorpheusHttpServer start(
            Path databasePath,
            String host,
            int port,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus,
            TechnicalContextProvider technicalContextProvider) {
        return MorpheusLocalHttpServerBootstrap.start(
                databasePath, host, port, resolverRegistry, minosStatus, technicalContextProvider);
    }

    public static MorpheusHttpServer start(
            Path databasePath,
            String host,
            int port,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus,
            TechnicalContextProvider technicalContextProvider,
            PublishableProviderCatalog providers) {
        return MorpheusLocalHttpServerBootstrap.start(
                databasePath, host, port, resolverRegistry, minosStatus, technicalContextProvider, providers);
    }

    public static MorpheusHttpServer start(
            Path databasePath,
            String host,
            int port,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            PublishableProviderCatalog providers,
            OperationalRuntime runtime) {
        return MorpheusLocalHttpServerBootstrap.start(
                databasePath,
                host,
                port,
                resolverRegistry,
                minosStatus,
                technicalContextProvider,
                writeCapabilityResolver,
                providers,
                runtime);
    }

    /**
     * A local server that serves only the requests carrying its capability, which it writes to {@code capabilityFile}
     * for the clients of the account running it. The overloads without a capability file serve every process that can
     * reach the loopback address: they belong to an embedder or a test that owns that decision, never to
     * {@code morpheus api}.
     */
    public static MorpheusHttpServer startForLocalClients(
            Path databasePath,
            String host,
            int port,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            PublishableProviderCatalog providers,
            Path capabilityFile,
            OperationalRuntime runtime) {
        return MorpheusLocalHttpServerBootstrap.startForLocalClients(
                databasePath,
                host,
                port,
                resolverRegistry,
                minosStatus,
                technicalContextProvider,
                writeCapabilityResolver,
                providers,
                capabilityFile,
                runtime);
    }

    public static MorpheusHttpServer startRemote(
            Path databasePath,
            String host,
            int port,
            ExternalReferenceResolverRegistry resolverRegistry,
            ExternalIntegrationStatusProvider minosStatus,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            PublishableProviderCatalog providers,
            AllowedWorkspaceRoots allowedWorkspaceRoots,
            MorpheusInternalCapability internalCapability,
            OperationalRuntime runtime) {
        return MorpheusLocalHttpServerBootstrap.startRemote(
                databasePath,
                host,
                port,
                resolverRegistry,
                minosStatus,
                technicalContextProvider,
                writeCapabilityResolver,
                providers,
                allowedWorkspaceRoots,
                internalCapability,
                runtime);
    }

    public String host() {
        return server.getAddress().getAddress().getHostAddress();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public URI baseUri() {
        return URI.create("http://" + hostForUri(host()) + ":" + port() + MorpheusHttpRouteTable.API_PREFIX);
    }

    /** The request boundary this server's routers read through, handed to the contexts registered beside it. */
    MorpheusHttpRequestDecoder requestDecoder() {
        return requestDecoder;
    }

    MorpheusHttpResponseWriter responseWriter() {
        return responseWriter;
    }

    MorpheusHttpAllowedMethods allowedMethods() {
        return allowedMethods;
    }

    @Override
    public void close() {
        ExhaustiveShutdown.releaseAll(
                "cannot shut down the MORPHEUS local HTTP server",
                () -> server.stop(0),
                executor::shutdownNow);
    }

    void handle(HttpExchange exchange) throws IOException {
        try {
            MorpheusHttpRouteResponse response = route(exchange);
            send(exchange, response.status(), success(response.data()));
        } catch (RuntimeException failure) {
            MorpheusHttpFailureResponses.Answer answer =
                    failureResponses.answer(failure, exchange.getRequestURI().getRawPath());
            answer.applyAllow(exchange.getResponseHeaders());
            send(exchange, answer.status(), answer.body());
        } finally {
            exchange.close();
        }
    }

    private MorpheusHttpRouteResponse route(HttpExchange exchange) {
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        List<String> segments = pathSegments(exchange.getRequestURI().getRawPath());
        MorpheusHttpQuery query = MorpheusHttpQuery.parse(exchange.getRequestURI().getRawQuery());

        if (rootRoutes.handles(segments)) {
            return rootRoutes.route(method, segments, query);
        }
        if (segments.size() == 2 && segments.getFirst().equals("provider-plugins")) {
            return providerPluginRoutes.route(method, segments, query);
        }
        if (segments.getFirst().equals("portfolios")) {
            return portfolioRoutes.route(exchange, method, segments, query);
        }
        if (segments.size() == 3
                && segments.getFirst().equals("integrations")
                && segments.get(2).equals("status")) {
            return integrationStatusRoutes.route(method, segments, query);
        }
        if (!segments.getFirst().equals("projects")) {
            throw ApiFailure.notFound("unknown API route: " + exchange.getRequestURI().getRawPath());
        }

        if (segments.size() <= 2) {
            return projectRootRoutes.route(exchange, method, segments, query);
        }

        String projectId = segments.get(1);
        String resource = segments.get(2);
        return switch (resource) {
            case "sync" -> projectSyncRoutes.routeSync(exchange, method, segments, query, projectId);
            case "sync-status" -> projectSyncRoutes.routeSyncStatus(method, segments, query, projectId);
            case "composition" -> compositionRoutes.route(method, segments, query, projectId);
            case "specifications" -> specificationsRoutes.route(method, segments, query, projectId);
            case "requirements" -> requirementsRoutes.route(exchange, method, segments, query, projectId);
            case "changes" -> changesRoutes.route(exchange, method, segments, query, projectId);
            case "versions" -> versionsRoutes.route(method, segments, query, projectId);
            case "diagnostics" -> diagnosticsRoutes.route(method, segments, query, projectId);
            case "external-references" -> externalReferenceRoutes.route(method, segments, query, projectId);
            default -> throw ApiFailure.notFound("unknown project API resource: " + resource);
        };
    }

    private void send(HttpExchange exchange, int status, Object body) throws IOException {
        responseWriter.send(exchange, status, body);
    }

    private ApiSuccess success(Object data) {
        return new ApiSuccess("v1", Objects.requireNonNull(data, "data"));
    }

    private List<String> pathSegments(String path) {
        return pathParser.segments(path);
    }

    private static String hostForUri(String host) {
        return host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
    }
}
