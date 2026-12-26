package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.reference.LiveExternalReferenceResolutionService;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.reference.ExternalReference;
import com.morpheus.domain.reference.ExternalReferenceId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Additive M12 read-only MCP tools for snapshot-scoped external references. */
public final class MorpheusExternalReferenceMcpTools implements McpToolFamily {
    static final String LIST_TOOL = "list_external_references";
    static final String RESOLVE_TOOL = "resolve_external_reference";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final ExternalReferenceResolverRegistry resolverRegistry;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusExternalReferenceMcpTools(Path databasePath, OperationalRecorder recorder, ExternalReferenceResolverRegistry resolverRegistry) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.resolverRegistry = Objects.requireNonNull(resolverRegistry, "resolverRegistry");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition(
                        LIST_TOOL,
                        "List snapshot-scoped external references owned by one entity in the ACTIVE project snapshot.",
                        List.of(
                                SharedToolProperties.projectId(),
                                McpToolProperty.nonEmptyText("ownerId",
                                        "Identifier (UUID) of the entity whose references are listed, such as a "
                                                + "requirement find_requirements returns or a change list_changes returns.")),
                        List.of("projectId", "ownerId"),
                        McpToolIntent.READ,
                        McpToolProfile.CORE),
                new McpToolDefinition(
                        RESOLVE_TOOL,
                        "Resolve one stored external reference live without mutating the published snapshot.",
                        List.of(
                                SharedToolProperties.projectId(),
                                McpToolProperty.nonEmptyText("referenceId",
                                        "External reference identifier (UUID): the id list_external_references returns, "
                                                + "not the externalId of its target.")),
                        List.of("projectId", "referenceId"),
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

    private McpSchema.CallToolResult call(String toolName, Map<String, Object> arguments) {
        try {
            String result = switch (toolName) {
                case LIST_TOOL -> list(McpArguments.orEmpty(arguments));
                case RESOLVE_TOOL -> resolve(McpArguments.orEmpty(arguments));
                default -> throw new IllegalArgumentException("unknown M12 MCP tool: " + toolName);
            };
            return McpSchema.CallToolResult.builder()
                    .addTextContent(result)
                    .isError(false)
                    .build();
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private String list(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId"));
        DomainIdentity ownerId = DomainIdentity.parse(McpArguments.requiredString(arguments, "ownerId"));
        try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
            if (runtime.snapshots().findProject(projectId).isEmpty()) {
                throw new KnowledgeStoreException("project not found: " + projectId);
            }
            List<ExternalReference> references = new LiveExternalReferenceResolutionService(
                    runtime.snapshots(), runtime.externalReferences(), resolverRegistry, Clock.systemUTC(), recorder)
                    .listActive(projectId, ownerId)
                    .orElseThrow(() -> new KnowledgeStoreException("project has no ACTIVE snapshot: " + projectId));
            return json.toJson(Map.of(
                    "projectId", projectId.toString(),
                    "ownerId", ownerId.toString(),
                    "items", references.stream().map(this::reference).toList()));
        }
    }

    private String resolve(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId"));
        ExternalReferenceId referenceId = ExternalReferenceId.parse(McpArguments.requiredString(arguments, "referenceId"));
        try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
            if (runtime.snapshots().findProject(projectId).isEmpty()) {
                throw new KnowledgeStoreException("project not found: " + projectId);
            }
            var result = new LiveExternalReferenceResolutionService(
                    runtime.snapshots(), runtime.externalReferences(), resolverRegistry, Clock.systemUTC(), recorder)
                    .resolveActive(projectId, referenceId)
                    .orElseThrow(() -> new KnowledgeStoreException("project has no ACTIVE snapshot: " + projectId));
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("snapshotId", result.snapshot().id().toString());
            view.put("stored", reference(result.storedReference()));
            view.put("observed", reference(result.observedReference()));
            view.put("persisted", false);
            return json.toJson(view);
        }
    }

    private Map<String, Object> reference(ExternalReference reference) {
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("system", reference.target().system());
        target.put("project", reference.target().project().orElse(null));
        target.put("resourceType", reference.target().resourceType());
        target.put("externalId", reference.target().externalId());
        target.put("revision", reference.target().revision().orElse(null));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", reference.id().toString());
        result.put("ownerId", reference.ownerId().toString());
        result.put("target", target);
        result.put("resolutionState", reference.resolutionState().name());
        result.put("resolutionReason", reference.resolutionReason().name());
        result.put("resolvedAttributes", reference.resolvedTarget().map(value -> value.attributes()).orElse(Map.of()));
        result.put("historyCount", reference.history().size());
        return result;
    }
}
