package com.morpheus.mcp;

import com.morpheus.application.context.AugmentedContextService;
import com.morpheus.application.context.TechnicalContextOptions;
import com.morpheus.application.context.TechnicalContextProvider;
import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalExecution;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.context.IntegrationStatusDisclosure;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Additive M13 read-only MCP tools for MORPHEUS intent augmented by optional technical context. */
public final class MorpheusAugmentedContextMcpTools implements McpToolFamily {
    static final String REQUIREMENT_TOOL = "get_augmented_requirement_context";
    static final String CHANGE_TOOL = "get_augmented_change_context";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final TechnicalContextProvider provider;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusAugmentedContextMcpTools(Path databasePath, OperationalRecorder recorder, TechnicalContextProvider provider) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                definition(
                        REQUIREMENT_TOOL,
                        "Build live technical context for one ACTIVE requirement. MORPHEUS supplies intent; the external provider owns technical ranking and token budgeting.",
                        SharedToolProperties.requirementId()),
                definition(
                        CHANGE_TOOL,
                        "Build live technical context for one ACTIVE change. MORPHEUS supplies change intent and facts; the external provider owns technical ranking and token budgeting.",
                        SharedToolProperties.changeId()));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private static McpToolDefinition definition(String name, String description, McpToolProperty subject) {
        return new McpToolDefinition(
                name,
                description,
                List.of(
                        SharedToolProperties.projectId(),
                        subject,
                        McpToolProperty.nonEmptyText("nexusProject",
                                "Identifier or name of the same project in NEXUS, the external context engine, which its "
                                        + "operator knows; not the MORPHEUS projectId."),
                        McpToolProperty.integer("tokenBudget",
                                "Largest size of the returned context, in tokens counted by NEXUS, "
                                        + TechnicalContextOptions.DEFAULT_TOKEN_BUDGET + " by default.",
                                1, TechnicalContextOptions.MAX_TOKEN_BUDGET),
                        new McpToolProperty("requestedSources",
                                "Kinds of source to take the context from; absent or empty leaves the choice to NEXUS.",
                                PayloadMap.of(
                                        "type", "array",
                                        "uniqueItems", true,
                                        "items", PayloadMap.of(
                                                "type", "string",
                                                "enum", TechnicalContextOptions.ALLOWED_SOURCES.stream().sorted().toList()))),
                        new McpToolProperty("constraints",
                                "Constraints handed to NEXUS as they are, by name; NEXUS defines the names it accepts. "
                                        + "They are not the constraints of a change, which MORPHEUS sends itself.",
                                PayloadMap.of(
                                        "type", "object", "additionalProperties", PayloadMap.of("type", "string"))),
                        McpToolProperty.flag("explain",
                                "true asks NEXUS to explain how it chose the context; false by default.")),
                List.of("projectId", subject.name(), "nexusProject"),
                McpToolIntent.READ,
                McpToolProfile.CORE);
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
            TechnicalContextOptions options = options(arguments);
            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                if (runtime.snapshots().findProject(projectId).isEmpty()) {
                    throw new KnowledgeStoreException("project not found: " + projectId);
                }
                AugmentedContextService service = new AugmentedContextService(
                        runtime.snapshots(),
                        runtime.content(),
                        runtime.requirements(),
                        runtime.traceability(),
                        runtime.externalReferences(),
                        provider, new OperationalExecution(recorder));
                Object result = switch (toolName) {
                    case REQUIREMENT_TOOL -> service.requirement(
                                    projectId,
                                    RequirementId.parse(McpArguments.requiredString(arguments, "requirementId")),
                                    options)
                            .map(IntegrationStatusDisclosure::project)
                            .orElseThrow(() -> new KnowledgeStoreException(
                                    "project has no ACTIVE snapshot: " + projectId));
                    case CHANGE_TOOL -> service.change(
                                    projectId,
                                    ChangeId.parse(McpArguments.requiredString(arguments, "changeId")),
                                    options)
                            .map(IntegrationStatusDisclosure::project)
                            .orElseThrow(() -> new KnowledgeStoreException(
                                    "project has no ACTIVE snapshot: " + projectId));
                    default -> throw new IllegalArgumentException("unknown M13 MCP tool: " + toolName);
                };
                McpSchema.TextContent content = McpSchema.TextContent.builder(json.toJson(result)).build();
                return McpSchema.CallToolResult.builder(List.of(content)).isError(false).build();
            }
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private TechnicalContextOptions options(Map<String, Object> arguments) {
        String nexusProject = McpArguments.requiredString(arguments, "nexusProject");
        int tokenBudget = McpArguments.optionalInt(
                arguments, "tokenBudget", TechnicalContextOptions.DEFAULT_TOKEN_BUDGET);
        Set<String> sources = upperCased(McpArguments.stringList(arguments, "requestedSources"));
        Map<String, String> constraints = McpArguments.stringMap(arguments, "constraints");
        boolean explain = McpArguments.optionalBoolean(arguments, "explain", false);
        return new TechnicalContextOptions(nexusProject, tokenBudget, sources, constraints, explain);
    }

    /** The source vocabulary is case-insensitive on this surface and normalised through the root locale. */
    private Set<String> upperCased(List<String> values) {
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            result.add(value.toUpperCase(java.util.Locale.ROOT));
        }
        return Set.copyOf(result);
    }

}
