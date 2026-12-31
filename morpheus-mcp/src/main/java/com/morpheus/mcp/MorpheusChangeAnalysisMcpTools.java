package com.morpheus.mcp;

import com.morpheus.application.analysis.WorkspaceChangeAnalysis;
import com.morpheus.application.analysis.compact.CompactChangeAnalysisViewService;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The change analysis of the MCP server: the impact a change, as the registered workspace proposes it now, would have
 * on the ACTIVE snapshot. It answers what {@code analyze-change --json} prints, and takes no path.
 */
public final class MorpheusChangeAnalysisMcpTools implements McpToolFamily {
    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final PublishableProviderCatalog providers;

    /** A workspace is read through the providers of {@code providers}, which the launcher packages. */
    public MorpheusChangeAnalysisMcpTools(
            Path databasePath, OperationalRecorder recorder, PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(new McpToolDefinition("analyze_change",
                "Compare one change, read in the registered workspace as it is now, with the ACTIVE snapshot: the "
                        + "requirements it adds, modifies or removes, what they depend on and what depends on them, and "
                        + "warnings about what could not be established. It publishes nothing and applies nothing.",
                List.of(SharedToolProperties.projectId(), SharedToolProperties.changeId(),
                        MorpheusMcpToolCatalog.depth("requirements the change touches")),
                List.of("projectId", "changeId"), McpToolIntent.READ, McpToolProfile.CORE));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> analyze(request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult analyze(Map<String, Object> arguments) {
        try {
            return McpCatalogTool.answerOnceRead(databasePath, recorder, arguments, this::analysis);
        } catch (IncompleteProjectReadException refused) {
            return McpToolFailure.incompleteRead(refused);
        } catch (IllegalStateException refused) {
            return McpToolFailure.refusal(ServerLocationDisclosure.relayableText(refused));
        }
    }

    private McpCatalogTool.Answer analysis(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = ChangeId.parse(McpArguments.requiredString(arguments, "changeId"));
        int depth = McpArguments.optionalInt(arguments, "depth",
                MorpheusMcpToolCatalog.DEFAULT_DEPTH, 1, MorpheusMcpToolCatalog.MAX_DEPTH);
        return (runtime, ignored) -> {
            ProjectStoreEntry project = runtime.projects().requireProject(projectId);
            PublishableProvider provider = providers.providerOf(project);
            runtime.projects().requireActiveSnapshot(projectId);
            Path workspace = McpProjectWorkspace.of(project);
            return new WorkspaceChangeAnalysis(
                    runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability(),
                    runtime.identities())
                    .analyze(projectId, provider, workspace, changeId, depth)
                    .map(new CompactChangeAnalysisViewService()::toJson)
                    .orElseThrow();
        };
    }
}
