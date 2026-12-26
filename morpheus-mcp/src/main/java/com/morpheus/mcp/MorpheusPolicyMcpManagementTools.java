package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.policy.PolicyPackService;
import com.morpheus.application.policy.PolicyPublicViews;
import com.morpheus.application.policy.PolicyScope;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Read-only M25 management surface for policy activation/CAS state discovery. */
public final class MorpheusPolicyMcpManagementTools implements McpToolFamily {
    static final String LIST_ACTIVATIONS = "list_policy_activations";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusPolicyMcpManagementTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(new McpToolDefinition(
                LIST_ACTIVATIONS,
                "List active policy versions and CAS revisions for one explicit scope.",
                List.of(SharedToolProperties.scopeKind(), SharedToolProperties.scopeId()),
                List.of("scopeKind", "scopeId"),
                McpToolIntent.READ,
                McpToolProfile.ALL));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> call(definition.name(), request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult call(String name, Map<String, Object> rawArguments) {
        try {
            Map<String, Object> arguments = McpArguments.orEmpty(rawArguments);
            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                PolicyPackService registry = new PolicyPackService(runtime.policyPacks());
                Object result = switch (name) {
                    case LIST_ACTIVATIONS -> PolicyPublicViews.activations(registry.activations(scope(arguments)));
                    default -> throw new IllegalArgumentException("unknown M25 policy management tool: " + name);
                };
                return McpSchema.CallToolResult.builder()
                        .addTextContent(json.toJson(result))
                        .isError(false)
                        .build();
            }
        } catch (IllegalArgumentException | IllegalStateException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private PolicyScope scope(Map<String, Object> arguments) {
        String kind = McpArguments.requiredString(arguments, "scopeKind").toUpperCase(Locale.ROOT);
        String id = McpArguments.requiredString(arguments, "scopeId");
        return switch (kind) {
            case "PROJECT" -> new PolicyScope.Project(ProjectSpecificationId.parse(id));
            case "PORTFOLIO" -> new PolicyScope.Portfolio(PortfolioId.parse(id));
            default -> throw new IllegalArgumentException("scopeKind must be PROJECT or PORTFOLIO");
        };
    }
}
