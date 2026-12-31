package com.morpheus.api.remote;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.MorpheusHttpPathParser;
import com.morpheus.api.transport.MorpheusHttpRouteTable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Exhaustive remote route policy.
 *
 * <p>Every remotely reachable API route is explicitly registered with the HTTP methods and minimum role it accepts.
 * Unknown paths fail closed with 404 and a known path invoked with an unregistered method fails with 405. In
 * particular, a future GET endpoint can never inherit READ authority merely because of its HTTP verb.</p>
 *
 * <p>Which routes exist and which methods they accept is {@link MorpheusHttpRouteTable}'s to say; this class assigns
 * the roles. It refuses to load unless its entries name exactly the table's routes and methods, so a route can never
 * be served locally without a remote role, nor carry a role for a method the local surface does not accept.</p>
 */
final class MorpheusRemoteRoutePolicy {
    private static final String GET = "GET";
    private static final String POST = "POST";
    private static final String PUT = "PUT";

    private static final List<RouteRule> ROUTES = List.of(
            route("", Map.of(GET, MorpheusRemoteRole.READ)),
            route("health", Map.of(GET, MorpheusRemoteRole.READ)),
            route("readiness", Map.of(GET, MorpheusRemoteRole.READ)),
            route("metrics", Map.of(GET, MorpheusRemoteRole.ADMIN)),
            route("version", Map.of(GET, MorpheusRemoteRole.READ)),
            route("server/status", Map.of(GET, MorpheusRemoteRole.READ)),
            route("server/backups", Map.of(POST, MorpheusRemoteRole.ADMIN)),
            route("provider-plugins/discover", Map.of(GET, MorpheusRemoteRole.READ)),
            route("provider-plugins/probe", Map.of(POST, MorpheusRemoteRole.ADMIN)),

            route("portfolios", Map.of(GET, MorpheusRemoteRole.READ, POST, MorpheusRemoteRole.WRITE)),
            route("portfolios/{portfolioId}", Map.of(GET, MorpheusRemoteRole.READ)),
            route("portfolios/{portfolioId}/members", Map.of(GET, MorpheusRemoteRole.READ)),
            route("portfolios/{portfolioId}/projects", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("portfolios/{portfolioId}/projects/{projectId}/missing", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("portfolios/{portfolioId}/projects/{projectId}/freshness", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("portfolios/{portfolioId}/references",
                    Map.of(GET, MorpheusRemoteRole.READ, POST, MorpheusRemoteRole.WRITE)),
            route("portfolios/{portfolioId}/conflicts", Map.of(GET, MorpheusRemoteRole.READ)),
            route("portfolios/{portfolioId}/traverse", Map.of(POST, MorpheusRemoteRole.WRITE)),

            route("integrations/minos/status", Map.of(GET, MorpheusRemoteRole.READ)),
            route("integrations/nexus/status", Map.of(GET, MorpheusRemoteRole.READ)),

            route("projects", Map.of(GET, MorpheusRemoteRole.READ, POST, MorpheusRemoteRole.WRITE)),
            route("projects/{projectId}", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/sync", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("projects/{projectId}/sync-status", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/composition", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/composition/conflicts", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/specifications", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/specifications/{specificationId}", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/specifications/{specificationId}/context", Map.of(GET, MorpheusRemoteRole.READ)),

            route("projects/{projectId}/requirements", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/requirements/{requirementId}", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/requirements/{requirementId}/trace", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/requirements/{requirementId}/history", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/requirements/{requirementId}/augmented-context",
                    Map.of(POST, MorpheusRemoteRole.READ)),

            route("projects/{projectId}/changes", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/augmented-context", Map.of(POST, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/transition-check", Map.of(POST, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/lifecycle-transitions", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("projects/{projectId}/changes/{changeId}/constraints", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/acceptance-criteria", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/design-decisions", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/implementation-tasks", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/context", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/analysis", Map.of(GET, MorpheusRemoteRole.WRITE)),
            route("projects/{projectId}/changes/{changeId}/status", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/blocking-conditions", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/changes/{changeId}/orchestration", Map.of(GET, MorpheusRemoteRole.READ)),

            route("projects/{projectId}/versions", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/versions/compare", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/versions/{snapshotId}/requirements", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/diagnostics", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/external-references", Map.of(GET, MorpheusRemoteRole.READ)),
            route("projects/{projectId}/external-references/{referenceId}/resolution", Map.of(GET, MorpheusRemoteRole.READ)),

            route("queries/execute", Map.of(POST, MorpheusRemoteRole.READ)),
            route("exports", Map.of(POST, MorpheusRemoteRole.READ)),
            route("saved-views", Map.of(GET, MorpheusRemoteRole.READ, POST, MorpheusRemoteRole.WRITE)),
            route("saved-views/{viewId}", Map.of(GET, MorpheusRemoteRole.READ, PUT, MorpheusRemoteRole.WRITE)),
            route("saved-views/{viewId}/versions", Map.of(GET, MorpheusRemoteRole.READ)),
            route("saved-views/{viewId}/execute", Map.of(POST, MorpheusRemoteRole.READ)),
            route("saved-views/{viewId}/archive", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("saved-views/{viewId}/export", Map.of(POST, MorpheusRemoteRole.READ)),

            route("policy-packs", Map.of(GET, MorpheusRemoteRole.READ, POST, MorpheusRemoteRole.WRITE)),
            route("policy-packs/{packId}", Map.of(GET, MorpheusRemoteRole.READ, PUT, MorpheusRemoteRole.WRITE)),
            route("policy-packs/{packId}/versions", Map.of(GET, MorpheusRemoteRole.READ)),
            route("policy-packs/{packId}/activate", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("policy-packs/{packId}/deactivate", Map.of(POST, MorpheusRemoteRole.WRITE)),
            route("policy-packs/{packId}/audit", Map.of(GET, MorpheusRemoteRole.READ)),
            route("policy-packs/{packId}/overrides/{ruleId}", Map.of(PUT, MorpheusRemoteRole.WRITE)),
            route("policies/evaluate", Map.of(POST, MorpheusRemoteRole.READ)),
            route("policies/dry-run", Map.of(POST, MorpheusRemoteRole.READ)),
            route("policy-overrides", Map.of(GET, MorpheusRemoteRole.READ)),
            route("policy-activations", Map.of(GET, MorpheusRemoteRole.READ)),
            route("policy-overrides/remove", Map.of(POST, MorpheusRemoteRole.WRITE)),

            route("reasoning/adapters", Map.of(GET, MorpheusRemoteRole.READ)),
            route("reasoning/analyze", Map.of(POST, MorpheusRemoteRole.READ)));

    private static final MorpheusHttpPathParser PATHS = MorpheusHttpPathParser.api();

    private static final Map<String, Map<String, MorpheusRemoteRole>> ROLES =
            requireExactCover(MorpheusHttpRouteTable.templates(), ROUTES);

    private MorpheusRemoteRoutePolicy() {
    }

    /**
     * Reads the path of a request once and decides it: the route it names and the role the method requires there.
     * What the remote server itself then decides for that request -- which route it serves on its own, which
     * concurrency slot and which upstream timeout apply -- is asked of the result, not of the path again. The proxy
     * target resolver reads the path once more, through the same parser, to build what it forwards: it knows no role
     * and is kept ignorant of this policy. The path is the one the request carried, never a decoded one.
     */
    static Authorization authorize(String rawMethod, String rawPath) {
        String method = normalizeMethod(rawMethod);
        String template = MorpheusHttpRouteTable.templateOf(apiSegments(rawPath))
                .orElseThrow(() -> new RoutePolicyException(404, "NOT_FOUND", "unknown remote API path"));
        MorpheusRemoteRole role = ROLES.get(template).get(method);
        if (role == null) {
            throw new RoutePolicyException(405, "METHOD_NOT_ALLOWED", "HTTP method is not allowed for remote API route");
        }
        return new Authorization(template, role);
    }

    /** The methods the route at {@code rawPath} accepts, as an {@code Allow} value; empty when no route matches. */
    static String allowedMethods(String rawPath) {
        try {
            return MorpheusHttpRouteTable.allowHeader(apiSegments(rawPath));
        } catch (RoutePolicyException unrouted) {
            return "";
        }
    }

    /**
     * The roles of {@code rules} by template, provided they name exactly the routes and methods of {@code surface}.
     *
     * @throws IllegalStateException naming every route that has no entry, a duplicate entry, an entry the surface does
     *         not declare, or a role for a method set other than the one the route accepts
     */
    static Map<String, Map<String, MorpheusRemoteRole>> requireExactCover(
            Map<String, Set<String>> surface, List<RouteRule> rules) {
        Map<String, Map<String, MorpheusRemoteRole>> roles = new LinkedHashMap<>();
        List<String> defects = new ArrayList<>();
        for (RouteRule rule : rules) {
            if (roles.putIfAbsent(rule.template(), rule.methods()) != null) {
                defects.add("duplicate entry for /" + rule.template());
            } else if (!surface.containsKey(rule.template())) {
                defects.add("entry for undeclared route /" + rule.template());
            }
        }
        surface.forEach((template, methods) -> {
            Map<String, MorpheusRemoteRole> assigned = roles.get(template);
            if (assigned == null) {
                defects.add("no entry for /" + template);
            } else if (!assigned.keySet().equals(methods)) {
                defects.add("/" + template + " assigns roles to " + new TreeSet<>(assigned.keySet())
                        + " but accepts " + new TreeSet<>(methods));
            }
        });
        if (!defects.isEmpty()) {
            throw new IllegalStateException("remote route policy must cover the HTTP route table exactly: " + defects);
        }
        return Collections.unmodifiableMap(roles);
    }

    static RouteRule route(String template, Map<String, MorpheusRemoteRole> methods) {
        return new RouteRule(template, Map.copyOf(methods));
    }

    private static List<String> apiSegments(String rawPath) {
        Objects.requireNonNull(rawPath, "rawPath");
        try {
            return PATHS.segments(rawPath);
        } catch (ApiFailure refused) {
            throw new RoutePolicyException(404, "NOT_FOUND", "unknown remote API path");
        }
    }

    private static String normalizeMethod(String rawMethod) {
        return Objects.requireNonNull(rawMethod, "rawMethod").toUpperCase(Locale.ROOT);
    }

    record RouteRule(String template, Map<String, MorpheusRemoteRole> methods) {
    }

    /** The route a request names and the role its method requires there. */
    record Authorization(String template, MorpheusRemoteRole role) {
        boolean names(String route) {
            return template.equals(route);
        }

        /** The reads' deadline for the READ role; the writes' deadline for WRITE and ADMIN. */
        MorpheusRemoteProxyTransport.UpstreamDeadline upstreamDeadline() {
            return role == MorpheusRemoteRole.READ
                    ? MorpheusRemoteProxyTransport.UpstreamDeadline.READ
                    : MorpheusRemoteProxyTransport.UpstreamDeadline.WRITE;
        }
    }

    static final class RoutePolicyException extends RuntimeException {
        private final int status;
        private final String code;

        private RoutePolicyException(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        int status() {
            return status;
        }

        String code() {
            return code;
        }
    }
}
