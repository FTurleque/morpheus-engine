package com.morpheus.api.routes.shareddecoder;

import com.morpheus.api.AugmentedContextRequest;
import com.morpheus.api.LifecycleMutationRequest;
import com.morpheus.api.MorpheusApiService;
import com.morpheus.api.MorpheusAugmentedContextApiService;
import com.morpheus.api.MorpheusChangeAnalysisApiService;
import com.morpheus.api.MorpheusChangeQueryApiService;
import com.morpheus.api.MorpheusControlledLifecycleApiService;
import com.morpheus.api.MorpheusDiagnosticsApiService;
import com.morpheus.api.MorpheusJarvisOrchestrationApiService;
import com.morpheus.api.TransitionCheckRequest;
import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.MorpheusHttpQuery;
import com.morpheus.api.transport.MorpheusHttpRequestDecoder;
import com.morpheus.api.transport.MorpheusHttpRouteGuards;
import com.morpheus.api.transport.MorpheusHttpRouteResponse;
import com.morpheus.application.query.PageRequest;
import com.sun.net.httpserver.HttpExchange;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Owns local HTTP dispatch for project change reads, context and controlled mutations. */
public final class MorpheusChangesHttpRoutes {
    private static final String ARCHIVED = "archived";
    private static final String OFFSET = "offset";
    private static final String LIMIT = "limit";

    private final MorpheusChangeQueryApiService service;
    private final MorpheusChangeAnalysisApiService analysisService;
    private final MorpheusDiagnosticsApiService diagnosticsService;
    private final MorpheusAugmentedContextApiService augmentedContextService;
    private final MorpheusJarvisOrchestrationApiService jarvisOrchestrationService;
    private final MorpheusControlledLifecycleApiService controlledLifecycleService;
    private final MorpheusHttpRequestDecoder requestDecoder;

    public MorpheusChangesHttpRoutes(
            MorpheusApiService facade,
            MorpheusAugmentedContextApiService augmentedContextService,
            MorpheusJarvisOrchestrationApiService jarvisOrchestrationService,
            MorpheusControlledLifecycleApiService controlledLifecycleService,
            MorpheusHttpRequestDecoder requestDecoder) {
        this(
                Objects.requireNonNull(facade, "facade").changeQueryService(),
                facade.changeAnalysisService(),
                facade.diagnosticsService(),
                augmentedContextService,
                jarvisOrchestrationService,
                controlledLifecycleService,
                requestDecoder);
    }

    MorpheusChangesHttpRoutes(
            MorpheusChangeQueryApiService service,
            MorpheusChangeAnalysisApiService analysisService,
            MorpheusDiagnosticsApiService diagnosticsService,
            MorpheusAugmentedContextApiService augmentedContextService,
            MorpheusJarvisOrchestrationApiService jarvisOrchestrationService,
            MorpheusControlledLifecycleApiService controlledLifecycleService,
            MorpheusHttpRequestDecoder requestDecoder) {
        this.service = Objects.requireNonNull(service, "service");
        this.analysisService = Objects.requireNonNull(analysisService, "analysisService");
        this.diagnosticsService = Objects.requireNonNull(diagnosticsService, "diagnosticsService");
        this.augmentedContextService = Objects.requireNonNull(augmentedContextService, "augmentedContextService");
        this.jarvisOrchestrationService = Objects.requireNonNull(jarvisOrchestrationService, "jarvisOrchestrationService");
        this.controlledLifecycleService = Objects.requireNonNull(controlledLifecycleService, "controlledLifecycleService");
        this.requestDecoder = Objects.requireNonNull(requestDecoder, "requestDecoder");
    }

    public MorpheusHttpRouteResponse route(
            HttpExchange exchange,
            String method,
            List<String> segments,
            MorpheusHttpQuery query,
            String projectId) {
        if (segments.size() == 5 && segments.get(4).equals("augmented-context")) {
            MorpheusHttpRouteGuards.requireMethod(method, "POST");
            query.rejectUnknown(Set.of());
            return ok(augmentedContextService.change(
                    projectId,
                    segments.get(3),
                    requestDecoder.readRequiredJson(exchange, AugmentedContextRequest.class)));
        }
        if (segments.size() == 5 && segments.get(4).equals("transition-check")) {
            MorpheusHttpRouteGuards.requireMethod(method, "POST");
            query.rejectUnknown(Set.of());
            return ok(jarvisOrchestrationService.transition(
                    projectId,
                    segments.get(3),
                    requestDecoder.readRequiredJson(exchange, TransitionCheckRequest.class)));
        }
        if (segments.size() == 5 && segments.get(4).equals("lifecycle-transitions")) {
            MorpheusHttpRouteGuards.requireMethod(method, "POST");
            query.rejectUnknown(Set.of());
            return ok(controlledLifecycleService.apply(
                    projectId,
                    segments.get(3),
                    requestDecoder.readRequiredJson(exchange, LifecycleMutationRequest.class)));
        }
        MorpheusHttpRouteGuards.requireMethod(method, "GET");
        if (segments.size() == 3) {
            query.rejectUnknown(Set.of(ARCHIVED, OFFSET, LIMIT));
            return ok(service.listChanges(projectId, query.booleanValue(ARCHIVED, false), pageOf(query)));
        }
        if (segments.size() == 4) {
            query.rejectUnknown(Set.of());
            return ok(service.change(projectId, segments.get(3)));
        }
        if (segments.size() != 5) {
            throw ApiFailure.notFound("unknown changes route");
        }

        String changeId = segments.get(3);
        String child = segments.get(4);
        return switch (child) {
            case "constraints" -> ok(service.constraints(projectId, changeId, page(query)));
            case "acceptance-criteria" -> ok(service.acceptanceCriteria(projectId, changeId, page(query)));
            case "design-decisions" -> ok(service.designDecisions(projectId, changeId, page(query)));
            case "implementation-tasks" -> ok(service.implementationTasks(projectId, changeId, page(query)));
            case "context" -> {
                int depth = depthOf(query);
                yield ok(service.changeContext(projectId, changeId, depth));
            }
            case "analysis" -> ok(analysisService.analyze(projectId, changeId, depthOf(query)));
            case "status" -> {
                query.rejectUnknown(Set.of());
                yield ok(diagnosticsService.changeStatus(projectId, changeId));
            }
            case "blocking-conditions" -> {
                query.rejectUnknown(Set.of());
                yield ok(diagnosticsService.blockingConditions(projectId, changeId));
            }
            case "orchestration" -> {
                query.rejectUnknown(Set.of("lifecycleState", "abandonmentReason"));
                yield ok(jarvisOrchestrationService.state(
                        projectId,
                        changeId,
                        query.string("lifecycleState").map(String::trim).filter(value -> !value.isEmpty()),
                        query.string("abandonmentReason").map(String::trim).filter(value -> !value.isEmpty())));
            }
            default -> throw ApiFailure.notFound("unknown change subresource: " + child);
        };
    }

    private static int depthOf(MorpheusHttpQuery query) {
        query.rejectUnknown(Set.of("depth"));
        return query.intValue("depth", MorpheusApiService.DEFAULT_DEPTH, 1, MorpheusApiService.MAX_DEPTH);
    }

    private PageRequest page(MorpheusHttpQuery query) {
        query.rejectUnknown(Set.of(OFFSET, LIMIT));
        return pageOf(query);
    }

    private static PageRequest pageOf(MorpheusHttpQuery query) {
        return new PageRequest(
                query.intValue(OFFSET, 0, 0, Integer.MAX_VALUE),
                query.intValue(LIMIT, MorpheusApiService.DEFAULT_LIMIT, 1, MorpheusApiService.MAX_LIMIT));
    }

    private MorpheusHttpRouteResponse ok(Object data) {
        return new MorpheusHttpRouteResponse(200, data);
    }
}
