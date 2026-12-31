package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.RequirementHistoryPublicView;
import com.morpheus.application.query.RequirementHistoryQueryService;
import com.morpheus.application.query.RequirementQueryService;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.application.query.TraceRequirementQueryService;
import com.morpheus.application.query.compact.CompactQueryViewService;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * The requirement family of the MCP server: {@code find_requirements}, {@code trace_requirement} and
 * {@code get_requirement_history}.
 */
public final class MorpheusRequirementMcpTools {
    static final String FIND_TOOL = "find_requirements";
    static final String TRACE_TOOL = "trace_requirement";
    static final String HISTORY_TOOL = "get_requirement_history";

    private final Path databasePath;
    private final OperationalRecorder recorder;

    public MorpheusRequirementMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return List.of(
                tool(FIND_TOOL, arguments -> McpCatalogTool.answerOnceRead(
                        databasePath, recorder, arguments, MorpheusRequirementMcpTools::findRequirements)),
                tool(TRACE_TOOL, arguments -> McpCatalogTool.answer(
                        databasePath, recorder, arguments, MorpheusRequirementMcpTools::traceRequirement)),
                tool(HISTORY_TOOL, arguments -> McpCatalogTool.answer(
                        databasePath, recorder, arguments, MorpheusRequirementMcpTools::requirementHistory)));
    }

    /** The handler is declared here, so the tool's owner is this class (ADR-0149). */
    private static McpServerFeatures.SyncToolSpecification tool(
            String name, Function<Map<String, Object>, McpSchema.CallToolResult> call) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(McpCatalogTool.definition(name))
                .callHandler((exchange, request) -> call.apply(request.arguments()))
                .build();
    }

    private static McpCatalogTool.Answer findRequirements(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        String queryText = McpArguments.optionalText(arguments, "query").orElse("");
        RequirementSearchQuery search = new RequirementSearchQuery(queryText);
        PageRequest pageRequest = McpCatalogTool.page(arguments);
        return (runtime, read) -> requirementPage(runtime, projectId, queryText, search, pageRequest);
    }

    private static Object requirementPage(
            MorpheusMcpRuntime runtime,
            ProjectSpecificationId projectId,
            String queryText,
            RequirementSearchQuery search,
            PageRequest pageRequest) {
        runtime.projects().requireActiveSnapshot(projectId);
        var result = new RequirementQueryService(runtime.snapshots(), runtime.requirements())
                .findActive(projectId, search, pageRequest)
                .orElseThrow();
        return PagedEnvelope.following(
                PayloadMap.of("snapshotId", result.snapshot().id().toString(), "query", queryText),
                PagedEnvelope.page(result.pageRequest(), result.totalMatches(), result.hasMore(),
                        result.items().stream()
                                .map(item -> PublicPayloads.requirement(item.entityVersion().content()))
                                .toList()));
    }

    private static Object requirementHistory(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        RequirementId requirementId = RequirementId.parse(McpArguments.requiredString(arguments, "requirementId"));
        PageRequest pageRequest = McpCatalogTool.page(arguments);
        runtime.projects().requireActiveSnapshot(projectId);
        var history = new RequirementHistoryQueryService(
                runtime.snapshots(), runtime.requirements(), runtime.content())
                .active(projectId, requirementId, pageRequest)
                .orElseThrow(() -> ProjectEntityNotFoundException.requirement(requirementId));
        return McpCatalogTool.json(PagedEnvelope.following(
                RequirementHistoryPublicView.header(history),
                PagedEnvelope.page(pageRequest, history.totalMatches(), history.hasMore(),
                        RequirementHistoryPublicView.items(history))));
    }

    private static Object traceRequirement(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        RequirementId requirementId = RequirementId.parse(McpArguments.requiredString(arguments, "requirementId"));
        int depth = McpArguments.optionalInt(
                arguments, "depth", MorpheusMcpToolCatalog.DEFAULT_DEPTH, 1, MorpheusMcpToolCatalog.MAX_DEPTH);
        runtime.projects().requireActiveSnapshot(projectId);
        var result = new TraceRequirementQueryService(
                runtime.snapshots(), runtime.requirements(), runtime.traceability(), runtime.externalReferences())
                .active(projectId, requirementId, depth, Set.of())
                .orElseThrow(() -> ProjectEntityNotFoundException.requirement(requirementId));
        return McpCatalogTool.json(new CompactQueryViewService(runtime.content()).traceRequirement(result));
    }
}
