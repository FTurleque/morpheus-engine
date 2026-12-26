package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportView;
import com.morpheus.application.query.PageRequest;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * The quality family of the MCP server: the quality report of the ACTIVE snapshot of one project.
 *
 * <p>The report is the one {@code quality --json} prints. Its findings grow with the project, so they are answered one
 * page at a time; everything else, the counts of all the findings included, is in every page.</p>
 */
public final class MorpheusQualityMcpTools implements McpToolFamily {
    private final Path databasePath;
    private final OperationalRecorder recorder;

    public MorpheusQualityMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(new McpToolDefinition("get_quality_report",
                        "Return the quality report of the ACTIVE snapshot of one project: requirement, scenario and task "
                                + "coverage, the number of findings by code and severity, and one page of the findings, each with "
                                + "the entity it is about.",
                        List.of(SharedToolProperties.projectId(),
                                MorpheusMcpToolCatalog.offset(), MorpheusMcpToolCatalog.limit()),
                        List.of("projectId"), McpToolIntent.READ, McpToolProfile.CORE));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> McpCatalogTool.answerOnceRead(
                        databasePath, recorder, request.arguments(), MorpheusQualityMcpTools::report))
                .build();
    }

    private static McpCatalogTool.Answer report(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        PageRequest page = McpCatalogTool.page(arguments);
        return (runtime, ignored) -> {
            McpProjectWorkspace.requireProject(runtime, projectId);
            CompactQualityReportView report = QualityReportService.fromStores(
                    runtime.snapshots(), runtime.requirements(), runtime.content(), runtime.traceability(),
                    runtime.externalReferences())
                    .assessActive(projectId)
                    .map(new CompactQualityReportService()::view)
                    .orElseThrow(() -> McpCatalogTool.notFound("project has no ACTIVE snapshot: " + projectId));
            return PayloadMap.of(
                    "query", report.query(),
                    "snapshot", report.snapshot(),
                    "metrics", report.metrics(),
                    "findings", PagedEnvelope.slice(
                            page.offset(), page.limit(), report.findings(), Function.identity()));
        };
    }
}
