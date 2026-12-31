package com.morpheus.mcp;

import java.util.List;
import java.util.Objects;

import static com.morpheus.mcp.SharedToolProperties.changeId;
import static com.morpheus.mcp.SharedToolProperties.projectId;
import static com.morpheus.mcp.SharedToolProperties.requirementId;

/**
 * The tools that read the ACTIVE snapshot and the synchronization state of one project, with strict JSON Schema inputs.
 * They all read, and they are not every tool of the server: the other capability classes declare their own, some of
 * which write.
 */
public final class MorpheusMcpToolCatalog {
    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 100;
    public static final int DEFAULT_DEPTH = 2;
    public static final int MAX_DEPTH = 20;
    public static final long DEFAULT_MAX_AGE_MINUTES = 60L;
    public static final long MAX_MAX_AGE_MINUTES = 525_600L;

    private final List<McpToolDefinition> tools = List.of(
            tool("get_current_specification",
                    "Return the ACTIVE snapshot of one project: its identifiers and entity counts, and one page of its specifications, each with its full description.",
                    List.of(projectId(), offset(), limit()),
                    "projectId"),
            tool("find_requirements",
                    "Find CURRENT requirements in the ACTIVE snapshot using deterministic lexical search over their key, title, statement and scenarios. Every term is required; case and accents are ignored. Results are ordered by where the terms are found: title or key, then statement, then scenarios.",
                    List.of(
                            projectId(),
                            McpToolProperty.text("query",
                                    "Words to find, separated by spaces, 32 distinct words at most; a requirement must "
                                            + "contain all of them. Absent or blank returns every requirement."),
                            offset(),
                            limit()),
                    "projectId"),
            tool("get_change", "Return one normalized change proposal from the ACTIVE snapshot.",
                    List.of(projectId(), changeId()),
                    "projectId", "changeId"),
            tool("list_changes",
                    "List normalized change proposals from the ACTIVE snapshot: the current ones, or with archived the ones the source keeps as archived.",
                    List.of(
                            projectId(),
                            McpToolProperty.flag("archived",
                                    "True to list the archived changes instead of the current ones, with archivedChangesLeftOut, "
                                            + "how many the snapshot lacks. Default false."),
                            offset(),
                            limit()),
                    "projectId"),
            tool("get_constraints", "List constraints explicitly attached to one change.",
                    List.of(projectId(), changeId(), offset(), limit()),
                    "projectId", "changeId"),
            tool("get_acceptance_criteria",
                    "List explicit persisted acceptance criteria for one change with verification status and evidence; never converts scenarios or test presence into acceptance facts.",
                    List.of(projectId(), changeId(), offset(), limit()),
                    "projectId", "changeId"),
            tool("get_design_decisions", "List design decisions explicitly attached to one change.",
                    List.of(projectId(), changeId(), offset(), limit()),
                    "projectId", "changeId"),
            tool("get_implementation_tasks", "List implementation tasks explicitly attached to one change.",
                    List.of(projectId(), changeId(), offset(), limit()),
                    "projectId", "changeId"),
            tool("trace_requirement", "Return bounded deterministic traceability context for one CURRENT requirement.",
                    List.of(projectId(), requirementId(), depth("requirement")),
                    "projectId", "requirementId"),
            tool("get_requirement_history",
                    "Return what archived changes declare to have written to one CURRENT requirement, followed through "
                            + "its renamings, oldest first, with the change it comes from when the history proves it.",
                    List.of(projectId(), requirementId(), offset(), limit()),
                    "projectId", "requirementId"),
            tool("get_change_context", "Return bounded deterministic context and traceability for one change.",
                    List.of(projectId(), changeId(), depth("change")),
                    "projectId", "changeId"),
            tool("get_specification_context", "Return bounded CURRENT requirements and associated scenarios/changes for one specification.",
                    List.of(
                            projectId(),
                            McpToolProperty.nonEmptyText("specificationId",
                                    "Specification identifier (UUID) returned by get_current_specification; not the "
                                            + "specification key."),
                            offset(),
                            limit()),
                    "projectId", "specificationId"),
            tool("get_change_status", "Return observable lifecycle facts of one change in progress without inferring a lifecycle "
                            + "state that is not persisted. An archived change is refused.",
                    List.of(projectId(), changeId()),
                    "projectId", "changeId"),
            tool("get_blocking_conditions", "Return deterministic completeness findings and observable blocker facts for one "
                            + "change in progress. An archived change is refused.",
                    List.of(projectId(), changeId()),
                    "projectId", "changeId"),
            tool("get_sync_status", "Return persisted synchronization freshness for one project.",
                    List.of(
                            projectId(),
                            McpToolProperty.integer("maxAgeMinutes",
                                    "Age in minutes up to which the last successful synchronization still counts as FRESH, "
                                            + DEFAULT_MAX_AGE_MINUTES + " by default; an older one is STALE.",
                                    1, Math.toIntExact(MAX_MAX_AGE_MINUTES))),
                    "projectId")
    );

    public List<McpToolDefinition> tools() {
        return tools;
    }

    public McpToolDefinition require(String name) {
        Objects.requireNonNull(name, "name");
        return tools.stream()
                .filter(tool -> tool.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown MCP tool: " + name));
    }

    private static McpToolDefinition tool(
            String name, String description, List<McpToolProperty> properties, String... required) {
        return new McpToolDefinition(
                name, description, properties, List.of(required), McpToolIntent.READ, McpToolProfile.CORE);
    }

    /** The bound {@link McpCatalogTool#page} enforces. */
    static McpToolProperty offset() {
        return SharedToolProperties.offset(1_000_000);
    }

    /** The default and the bounds {@link McpCatalogTool#page} enforces. */
    static McpToolProperty limit() {
        return SharedToolProperties.limit(DEFAULT_LIMIT, MAX_LIMIT);
    }

    static McpToolProperty depth(String start) {
        return McpToolProperty.integer("depth",
                "Number of traceability links followed from the " + start + ", " + DEFAULT_DEPTH + " by default.",
                1, MAX_DEPTH);
    }
}
