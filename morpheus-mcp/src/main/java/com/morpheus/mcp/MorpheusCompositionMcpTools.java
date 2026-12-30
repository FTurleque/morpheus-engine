package com.morpheus.mcp;

import com.morpheus.application.composition.CompositionQueryService;
import com.morpheus.application.composition.CompositionStateView;
import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** M18 read-only tools exposing persisted multi-provider composition state and conflicts. */
public final class MorpheusCompositionMcpTools implements McpToolFamily {
    static final String STATUS_TOOL = "get_composition_status";
    static final String CONFLICTS_TOOL = "list_composition_conflicts";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusCompositionMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition(
                        STATUS_TOOL,
                        "Return persisted snapshot-scoped multi-provider composition status for the ACTIVE project snapshot.",
                        List.of(SharedToolProperties.projectId()),
                        List.of("projectId"),
                        McpToolIntent.READ,
                        McpToolProfile.CORE),
                new McpToolDefinition(
                        CONFLICTS_TOOL,
                        "List explicit persisted multi-provider composition conflicts with provenance-preserving candidates.",
                        List.of(SharedToolProperties.projectId(), PageArguments.offset(), PageArguments.limit()),
                        List.of("projectId"),
                        McpToolIntent.READ,
                        McpToolProfile.CORE));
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

    private McpSchema.CallToolResult call(String toolName, Map<String, Object> rawArguments) {
        try {
            Map<String, Object> arguments = McpArguments.orEmpty(rawArguments);
            ProjectSpecificationId projectId = ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId"));
            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                runtime.projects().requireProject(projectId);
                CompositionStateView state = new CompositionQueryService(
                        runtime.snapshots(), runtime.content(), runtime.compositions())
                        .findActive(projectId)
                        .orElseThrow(() -> new KnowledgeStoreException(
                                "project has no ACTIVE snapshot composition state: " + projectId));
                Object result = switch (toolName) {
                    case STATUS_TOOL -> state;
                    case CONFLICTS_TOOL -> conflicts(state, arguments);
                    default -> throw new IllegalArgumentException("unknown M18 MCP tool: " + toolName);
                };
                McpSchema.TextContent content = McpSchema.TextContent.builder(json.toJson(result)).build();
                return McpSchema.CallToolResult.builder(List.of(content)).isError(false).build();
            }
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private Object conflicts(CompositionStateView state, Map<String, Object> arguments) {
        return PagedEnvelope.following(
                PayloadMap.of("snapshotId", state.snapshotId(), "primaryProviderId", state.primaryProviderId()),
                PageArguments.slice(arguments, state::conflicts, Function.identity()));
    }
}
