package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.mcp.server.MorpheusMcpServer;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What every tool that reads a project, or acts on one, answers when the project does not exist, when the project
 * never published a snapshot, and when the entity it names is not in the snapshot.
 *
 * <p>The tools are read from the served catalogue: one that takes a {@code projectId}, a
 * {@code scopeKind} or a saved view is examined without being listed, unless {@link #EXCLUDED} names it. A refusal writes nothing:
 * the rows of every table of the database are counted before and after it.</p>
 */
class NamedEntityToolTableTest {
    private static final String ABSENT = McpToolCall.ABSENT_PROJECT_ID;

    /** The tools that take a project, a scope or a saved view and are not examined, by the reason why. */
    private static final Map<String, Set<String>> EXCLUDED = Map.of(
            "its scope is that of a definition or of an activation, which it does not read", Set.of(
                    MorpheusQueryMcpTools.CREATE_SAVED_VIEW, MorpheusQueryMcpTools.LIST_SAVED_VIEWS,
                    MorpheusQueryMcpTools.GET_SAVED_VIEW, MorpheusQueryMcpTools.LIST_SAVED_VIEW_VERSIONS,
                    MorpheusQueryMcpTools.UPDATE_SAVED_VIEW, MorpheusQueryMcpTools.ARCHIVE_SAVED_VIEW,
                    MorpheusPolicyMcpTools.ACTIVATE, MorpheusPolicyMcpTools.DEACTIVATE, MorpheusPolicyMcpTools.PUT_OVERRIDE,
                    MorpheusPolicyMcpTools.LIST_OVERRIDES, "list_policy_activations"),
            "its project is a member of a portfolio, which may not be registered here", Set.of(
                    "list_portfolio_references", "register_portfolio_project",
                    "mark_portfolio_project_missing", "observe_portfolio_freshness"));

    /** They read the workspace through its provider before the snapshot: their own tests cover them with one. */
    private static final Set<String> READING_THE_WORKSPACE = Set.of("sync_project", "analyze_change");

    /**
     * What a project without an ACTIVE snapshot is answered by a tool that does not refuse it for that: the freshness is
     * unknown, a transition is refused by its own result state, and a policy evaluation reports what it could not observe.
     */
    private static final Map<String, String> ANSWERED_WITHOUT_A_SNAPSHOT = Map.of(
            "get_sync_status", "\"state\":\"UNKNOWN\"",
            "apply_change_lifecycle_transition", "\"state\":\"NOT_AUTHORIZED\"",
            MorpheusPolicyMcpTools.EVALUATE, "\"decision\":\"PASS\"",
            MorpheusPolicyMcpTools.DRY_RUN, "\"decision\":\"UNKNOWN\"");

    private static final Map<String, String> ENTITY_ARGUMENTS = Map.of(
            "changeId", "change not found: " + ABSENT,
            "requirementId", "requirement not found: " + ABSENT,
            "specificationId", "specification not found",
            "referenceId", "external reference not found: " + ABSENT);

    @TempDir
    Path temporaryDirectory;

    private Path database;
    private List<McpServerFeatures.SyncToolSpecification> served;
    private String published;
    private String unpublished;

    @BeforeEach
    void serveAPublishedAndAnUnpublishedProject() {
        database = temporaryDirectory.resolve("named-entities.db").toAbsolutePath().normalize();
        published = McpToolCall.publish(database).projectId();
        ProjectSpecificationId registered = ProjectSpecificationId.generate();
        try (SqliteSpecificationKnowledgeStore snapshots = new SqliteSpecificationKnowledgeStore(database)) {
            snapshots.putProject(new ProjectStoreEntry(
                    registered, SourceLocator.file("never-synchronized"), new ProviderId("openspec")));
        }
        unpublished = registered.toString();
        served = MorpheusMcpServer.toolSpecifications(
                database,
                new ExternalReferenceResolverRegistry(List.of()),
                McpServerTestDefaults.unconfiguredTechnicalContext(),
                McpServerTestDefaults.deniedWriteCapability(),
                OperationalRecorder.noop(),
                McpServerTestDefaults.noProviders());
    }

    @Test
    void anAbsentProjectIsNotFoundByEveryToolAndNothingIsWritten() throws SQLException {
        Set<String> tools = projectTools();

        assertRefusals(tools, ABSENT, tool -> "project not found: " + ABSENT);
    }

    @Test
    void aProjectThatPublishedNothingIsToldSoByEveryToolThatReadsItsSnapshot() throws SQLException {
        Set<String> tools = projectTools();
        tools.removeAll(READING_THE_WORKSPACE);
        tools.removeAll(ANSWERED_WITHOUT_A_SNAPSHOT.keySet());

        assertRefusals(tools, unpublished, tool -> "project has no ACTIVE snapshot");

        ANSWERED_WITHOUT_A_SNAPSHOT.forEach((tool, answer) -> {
            McpSchema.CallToolResult result = McpToolCall.call(served, tool, arguments(tool, unpublished));
            assertEquals(tool.startsWith("apply"), result.isError(), tool);
            assertTrue(McpToolCall.text(result).contains(answer), () -> tool + ": " + McpToolCall.text(result));
        });
    }

    @Test
    void anAbsentEntityOfAPublishedProjectIsNotFoundByEveryToolThatNamesOne() throws SQLException {
        Set<String> tools = projectTools();
        tools.removeAll(READING_THE_WORKSPACE);
        tools.removeIf(tool -> entityArgument(tool).isEmpty());

        assertRefusals(tools, published, tool -> ENTITY_ARGUMENTS.get(entityArgument(tool)));
    }

    @FunctionalInterface
    private interface Refusal {
        String of(String tool);
    }

    private void assertRefusals(Set<String> tools, String project, Refusal refusal) throws SQLException {
        assertTrue(tools.size() > 3, () -> "too few tools were examined: " + tools);
        Map<String, String> unexpected = new TreeMap<>();
        for (String tool : tools) {
            Map<String, Object> arguments = arguments(tool, project);
            Map<String, Long> before = rowCounts();
            McpSchema.CallToolResult result = McpToolCall.call(served, tool, arguments);
            if (!Boolean.TRUE.equals(result.isError()) || !McpToolCall.text(result).contains(refusal.of(tool))) {
                unexpected.put(tool, "isError=" + result.isError() + " " + McpToolCall.text(result));
            }
            assertEquals(before, rowCounts(), tool + " wrote a row while refusing");
        }
        assertEquals(Map.of(), unexpected, "tools that do not refuse as the others do");
    }

    @Test
    void everyNamedExclusionIsAServedToolThatTakesAProjectOrAScope() {
        Set<String> candidates = candidates();
        Set<String> excluded = EXCLUDED.values().stream().flatMap(Set::stream).collect(Collectors.toCollection(TreeSet::new));

        excluded.removeAll(candidates);
        assertEquals(Set.of(), excluded, "an exclusion that no longer excludes a tool");
    }

    /** The served tools that read a project of this database, or act on one. */
    private Set<String> projectTools() {
        Set<String> tools = candidates();
        EXCLUDED.values().forEach(tools::removeAll);
        return tools;
    }

    private Set<String> candidates() {
        return served.stream().map(McpServerFeatures.SyncToolSpecification::tool)
                .filter(tool -> properties(tool).containsKey("projectId") || properties(tool).containsKey("scopeKind")
                        || tool.name().contains("saved_view"))
                .map(McpSchema.Tool::name)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private String entityArgument(String tool) {
        Set<?> properties = properties(definition(tool)).keySet();
        return ENTITY_ARGUMENTS.keySet().stream().filter(properties::contains).findFirst().orElse("");
    }

    private Map<String, Object> arguments(String tool, String project) {
        Map<String, Object> arguments = new LinkedHashMap<>(McpSchemaArguments.valid(definition(tool).inputSchema()));
        if (arguments.containsKey("projectId")) {
            arguments.put("projectId", project);
        }
        if (arguments.containsKey("scopeKind")) {
            arguments.put("scopeKind", "PROJECT");
            arguments.put("scopeId", project);
        }
        if (arguments.containsKey("entity")) {
            arguments.put("entity", "CHANGE");
        }
        if (arguments.containsKey("versionId")) {
            arguments.putAll(policyPack());
        }
        if (tool.equals("apply_change_lifecycle_transition")) {
            arguments.put("confirmed", true);
        }
        if (tool.equals(MorpheusQueryMcpTools.EXECUTE_SAVED_VIEW) || tool.equals(MorpheusQueryMcpTools.EXPORT_SAVED_VIEW)) {
            arguments.put("id", savedView(project));
        }
        return arguments;
    }

    private String savedView(String project) {
        McpSchema.CallToolResult created = McpToolCall.call(served, MorpheusQueryMcpTools.CREATE_SAVED_VIEW, Map.of(
                "name", "changes", "scopeKind", "PROJECT", "scopeId", project, "entity", "CHANGE"));
        return valueOf(created, "id");
    }

    /** A pack whose rule needs the snapshot of the project, as the arguments that name it. */
    private Map<String, Object> policyPack() {
        McpSchema.CallToolResult created = McpToolCall.call(served, MorpheusPolicyMcpTools.CREATE, Map.of(
                "name", "pack", "actor", "alice", "reason", "table", "rules", List.of(Map.of(
                        "description", "no change", "kind", "QUALITY_THRESHOLD", "severity", "WARNING",
                        "qualityMetric", "CHANGES", "comparison", "EQ", "threshold", 0))));
        String pack = valueOf(created, "id");
        McpSchema.CallToolResult versions =
                McpToolCall.call(served, MorpheusPolicyMcpTools.VERSIONS, Map.of("id", pack));
        return Map.of("id", pack, "versionId", valueOf(versions, "versionId"));
    }

    private static String valueOf(McpSchema.CallToolResult result, String field) {
        assertFalse(result.isError(), () -> McpToolCall.text(result));
        Matcher value = Pattern.compile("\"" + field + "\":\"([0-9a-f-]{36})\"").matcher(McpToolCall.text(result));
        assertTrue(value.find(), () -> McpToolCall.text(result));
        return value.group(1);
    }

    private McpSchema.Tool definition(String name) {
        return served.stream().map(McpServerFeatures.SyncToolSpecification::tool)
                .filter(tool -> tool.name().equals(name)).findFirst().orElseThrow();
    }

    private static Map<?, ?> properties(McpSchema.Tool tool) {
        return tool.inputSchema().get("properties") instanceof Map<?, ?> properties ? properties : Map.of();
    }

    private Map<String, Long> rowCounts() throws SQLException {
        Map<String, Long> counts = new TreeMap<>();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet names = statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'")) {
                while (names.next()) {
                    tables.add(names.getString(1));
                }
            }
            for (String table : tables) {
                try (ResultSet count = statement.executeQuery("SELECT COUNT(*) FROM \"" + table + "\"")) {
                    counts.put(table, count.getLong(1));
                }
            }
        }
        assertTrue(counts.size() > 1, "the database holds no table");
        return counts;
    }
}
