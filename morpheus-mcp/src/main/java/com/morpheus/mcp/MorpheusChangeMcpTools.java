package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.quality.ChangeCompletenessAssessment;
import com.morpheus.application.quality.ChangeCompletenessReport;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.query.ChangeContextQueryService;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.SnapshotPage;
import com.morpheus.application.query.compact.CompactQueryViewService;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import io.modelcontextprotocol.server.McpServerFeatures;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The change family of the MCP server: one change, the list of changes, what is attached to a change, its context,
 * and the lifecycle facts observable on it.
 */
public final class MorpheusChangeMcpTools {
    private final Path databasePath;
    private final OperationalRecorder recorder;

    public MorpheusChangeMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return List.of(
                tool("get_change", MorpheusChangeMcpTools::getChange),
                McpServerFeatures.SyncToolSpecification.builder()
                        .tool(McpCatalogTool.definition("list_changes"))
                        .callHandler((exchange, request) -> McpCatalogTool.answerOnceRead(
                                databasePath, recorder, request.arguments(), MorpheusChangeMcpTools::listChanges))
                        .build(),
                tool("get_constraints", MorpheusChangeMcpTools::constraints),
                tool("get_design_decisions", MorpheusChangeMcpTools::decisions),
                tool("get_implementation_tasks", MorpheusChangeMcpTools::tasks),
                tool("get_change_context", MorpheusChangeMcpTools::changeContext),
                tool("get_change_status", MorpheusChangeMcpTools::changeStatus),
                tool("get_blocking_conditions", MorpheusChangeMcpTools::blockingConditions));
    }

    private McpServerFeatures.SyncToolSpecification tool(String name, McpCatalogTool.Answer answer) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(McpCatalogTool.definition(name))
                .callHandler((exchange, request) -> McpCatalogTool.answer(databasePath, recorder, request.arguments(), answer))
                .build();
    }

    private static Object getChange(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        runtime.projects().requireActiveSnapshot(projectId);
        var result = McpCatalogTool.business(runtime).activeChange(projectId, changeId).orElseThrow();
        ChangeProposal change = result.item().orElseThrow(() ->
                ProjectEntityNotFoundException.change(changeId, runtime.content(), result.snapshot().id()));
        return PayloadMap.of("snapshotId", result.snapshot().id().toString(),
                "change", PublicPayloads.change(change));
    }

    private static McpCatalogTool.Answer listChanges(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        boolean archived = McpArguments.optionalBoolean(arguments, "archived", false);
        PageRequest page = McpCatalogTool.page(arguments);
        return (runtime, ignored) -> {
            runtime.projects().requireActiveSnapshot(projectId);
            SnapshotPage<ChangeProposal> result = McpCatalogTool.business(runtime)
                    .listActiveChanges(projectId, archived, page)
                    .orElseThrow();
            List<?> items = result.items().stream().map(PublicPayloads::change).toList();
            return archived
                    ? McpContentPayloads.archivePage(
                            result, items, runtime.content().findArchivedChangesLeftOut(result.snapshot().id()))
                    : McpContentPayloads.page(result, items);
        };
    }

    private static Object constraints(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        runtime.projects().requireActiveSnapshot(projectId);
        SnapshotPage<Constraint> result = McpCatalogTool.business(runtime)
                .activeConstraints(projectId, changeId, McpCatalogTool.page(arguments))
                .orElseThrow()
                .requirePage();
        return McpContentPayloads.page(result, result.items().stream().map(PublicPayloads::constraint).toList());
    }

    private static Object decisions(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        runtime.projects().requireActiveSnapshot(projectId);
        SnapshotPage<DesignDecision> result = McpCatalogTool.business(runtime)
                .activeDesignDecisions(projectId, changeId, McpCatalogTool.page(arguments))
                .orElseThrow()
                .requirePage();
        return McpContentPayloads.page(result, result.items().stream().map(PublicPayloads::decision).toList());
    }

    private static Object tasks(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        runtime.projects().requireActiveSnapshot(projectId);
        SnapshotPage<ImplementationTask> result = McpCatalogTool.business(runtime)
                .activeImplementationTasks(projectId, changeId, McpCatalogTool.page(arguments))
                .orElseThrow()
                .requirePage();
        return McpContentPayloads.page(result, result.items().stream().map(PublicPayloads::task).toList());
    }

    private static Object changeContext(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        int depth = McpArguments.optionalInt(
                arguments, "depth", MorpheusMcpToolCatalog.DEFAULT_DEPTH, 1, MorpheusMcpToolCatalog.MAX_DEPTH);
        runtime.projects().requireActiveSnapshot(projectId);
        var result = new ChangeContextQueryService(
                runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability(), runtime.externalReferences())
                .active(projectId, changeId, depth, Set.of())
                .orElseThrow();
        if (result.change().isEmpty()) {
            throw ProjectEntityNotFoundException.change(changeId, runtime.content(), result.snapshot().id());
        }
        return McpCatalogTool.json(new CompactQueryViewService(runtime.content()).changeContext(result));
    }

    private static Object changeStatus(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        ChangeCompletenessReport report = activeReport(runtime, projectId);
        ChangeCompletenessAssessment assessment = completeness(runtime, report, changeId);
        return PayloadMap.of(
                "snapshotId", report.snapshot().id().toString(),
                "changeId", changeId.toString(),
                "status", "UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT",
                "lifecycleState", "UNAVAILABLE",
                "observableFacts", McpContentPayloads.lifecycleFacts(assessment),
                "reason", "Published snapshot content does not persist an explicit ChangeLifecycle state; MORPHEUS does not infer it.");
    }

    private static Object blockingConditions(MorpheusMcpRuntime runtime, Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        ChangeId changeId = changeId(arguments);
        ChangeCompletenessReport report = activeReport(runtime, projectId);
        ChangeCompletenessAssessment assessment = completeness(runtime, report, changeId);
        return PayloadMap.of(
                "snapshotId", report.snapshot().id().toString(),
                "changeId", changeId.toString(),
                "currentRequirementCount", assessment.currentRequirementCount(),
                "constraintCount", assessment.constraintCount(),
                "designDecisionCount", assessment.designDecisionCount(),
                "implementationTaskCount", assessment.implementationTaskCount(),
                "observableFacts", McpContentPayloads.lifecycleFacts(assessment),
                "unavailableFacts", assessment.lifecycleFacts().unavailableFacts(),
                "findings", assessment.findings().stream().map(McpContentPayloads::finding).toList());
    }

    private static ChangeId changeId(Map<String, Object> arguments) {
        return ChangeId.parse(McpArguments.requiredString(arguments, "changeId"));
    }

    /** The changes assessed on the snapshot that is ACTIVE when they are read: the answer names that snapshot. */
    private static ChangeCompletenessReport activeReport(MorpheusMcpRuntime runtime, ProjectSpecificationId projectId) {
        runtime.projects().requireActiveSnapshot(projectId);
        return new ChangeCompletenessService(
                runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability())
                .assessActive(projectId)
                .orElseThrow();
    }

    private static ChangeCompletenessAssessment completeness(
            MorpheusMcpRuntime runtime, ChangeCompletenessReport report, ChangeId changeId) {
        return report.changes().stream()
                .filter(item -> item.change().id().equals(changeId))
                .findFirst()
                .orElseThrow(() -> ProjectEntityNotFoundException.change(changeId, runtime.content(), report.snapshot().id()));
    }
}
