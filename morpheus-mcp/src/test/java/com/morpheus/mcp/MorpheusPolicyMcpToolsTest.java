package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.policy.PolicyBudgets;
import com.morpheus.mcp.server.MorpheusMcpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusPolicyMcpToolsTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void exposesCompleteM25IntentSetWithStrictSchemas() {
        var specifications = new MorpheusPolicyMcpTools(temporaryDirectory.resolve("morpheus.db"), OperationalRecorder.noop()).specifications();
        assertEquals(12, specifications.size());
        Set<String> names = specifications.stream().map(item -> item.tool().name()).collect(Collectors.toSet());
        assertEquals(Set.of(
                MorpheusPolicyMcpTools.CREATE,
                MorpheusPolicyMcpTools.LIST,
                MorpheusPolicyMcpTools.GET,
                MorpheusPolicyMcpTools.VERSIONS,
                MorpheusPolicyMcpTools.UPDATE,
                MorpheusPolicyMcpTools.ACTIVATE,
                MorpheusPolicyMcpTools.DEACTIVATE,
                MorpheusPolicyMcpTools.PUT_OVERRIDE,
                MorpheusPolicyMcpTools.LIST_OVERRIDES,
                MorpheusPolicyMcpTools.EVALUATE,
                MorpheusPolicyMcpTools.DRY_RUN,
                MorpheusPolicyMcpTools.AUDIT), names);

        for (var specification : specifications) {
            Map<String, Object> schema = specification.tool().inputSchema();
            assertEquals(false, schema.get("additionalProperties"), specification.tool().name());
            assertTrue(schema.containsKey("required"), specification.tool().name());
            assertTrue(schema.containsKey("properties"), specification.tool().name());
        }
    }

    @Test
    void createSchemaPublishesRuleBudgetAndNoExecutablePolicyFields() {
        var create = new MorpheusPolicyMcpTools(temporaryDirectory.resolve("morpheus.db"), OperationalRecorder.noop()).specifications().stream()
                .filter(item -> item.tool().name().equals(MorpheusPolicyMcpTools.CREATE))
                .findFirst().orElseThrow().tool().inputSchema();
        @SuppressWarnings("unchecked")
        Map<String, Object> properties = (Map<String, Object>) create.get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> rules = (Map<String, Object>) properties.get("rules");
        assertEquals(PolicyBudgets.MAX_RULES_PER_PACK, rules.get("maxItems"));

        Set<String> propertyNames = propertyNames(create);
        assertTrue(propertyNames.contains("description"));
        assertFalse(propertyNames.contains("sql"));
        assertFalse(propertyNames.contains("script"));
        assertFalse(propertyNames.contains("classname"));
    }

    @Test
    void serverCatalogAcceptsAllM25ToolsWithoutNameOrSchemaCollision() {
        var server = assertDoesNotThrow(() -> MorpheusMcpServer.build(
                        temporaryDirectory.resolve("morpheus.db"),
                        java.io.InputStream.nullInputStream(),
                        java.io.OutputStream.nullOutputStream()),
                "construction validates schemas, unique names and complete registration");
        server.close();
    }

    @Test
    void aGuardOnAnAbsentChangeIsAReportThatSaysUnknownAndNotAToolError() {
        Path database = temporaryDirectory.resolve("guards.db");
        String projectId = McpToolCall.publish(database).projectId();
        String absent = McpToolCall.ABSENT_CHANGE_ID;
        String packId = firstId(call(database, MorpheusPolicyMcpTools.CREATE, Map.of(
                "name", "Guards", "actor", "alice", "reason", "baseline",
                "rules", List.of(
                        Map.of("description", "constraints", "kind", "CONSTRAINT_GUARD", "severity", "BLOCKER",
                                "changeId", absent, "targetState", "IMPLEMENTING"),
                        Map.of("description", "transition", "kind", "LIFECYCLE_GUARD", "severity", "BLOCKER",
                                "changeId", absent, "sourceState", "PROPOSED", "targetState", "SPECIFIED")))), "id");
        String versionId = firstId(
                call(database, MorpheusPolicyMcpTools.VERSIONS, Map.of("id", packId)), "versionId");
        String dryRun = call(database, MorpheusPolicyMcpTools.DRY_RUN, Map.of(
                "id", packId, "versionId", versionId, "scopeKind", "PROJECT", "scopeId", projectId));
        call(database, MorpheusPolicyMcpTools.ACTIVATE, Map.of(
                "id", packId, "versionId", versionId, "scopeKind", "PROJECT", "scopeId", projectId,
                "expectedRevision", 0, "actor", "alice", "reason", "enable"));
        String evaluated = call(database, MorpheusPolicyMcpTools.EVALUATE,
                Map.of("scopeKind", "PROJECT", "scopeId", projectId));

        for (String report : List.of(dryRun, evaluated)) {
            assertTrue(report.contains("\"decision\":\"UNKNOWN\""), report);
            assertEquals(2, report.split("\"originalDecision\":\"UNKNOWN\"", -1).length - 1, report);
            assertTrue(report.contains("change " + absent
                    + " is absent from the ACTIVE snapshot: its constraints were not observed"), report);
            assertTrue(report.contains("change " + absent
                    + " is absent from the ACTIVE snapshot: its transition was not evaluated"), report);
        }
    }

    private static String call(Path database, String tool, Map<String, Object> arguments) {
        var result = McpToolCall.call(
                new MorpheusPolicyMcpTools(database, OperationalRecorder.noop()).specifications(), tool, arguments);
        assertEquals(false, result.isError(), () -> tool + ": " + McpToolCall.text(result));
        return McpToolCall.text(result);
    }

    private static String firstId(String json, String field) {
        Matcher id = Pattern.compile("\"" + field + "\":\"([0-9a-f-]{36})\"").matcher(json);
        assertTrue(id.find(), () -> field + " in " + json);
        return id.group(1);
    }

    private Set<String> propertyNames(Map<String, Object> schema) {
        Set<String> result = new HashSet<>();
        Object rawProperties = schema.get("properties");
        if (rawProperties instanceof Map<?, ?> properties) {
            for (Map.Entry<?, ?> entry : properties.entrySet()) {
                if (entry.getKey() instanceof String name) {
                    result.add(name.toLowerCase(Locale.ROOT));
                }
                if (entry.getValue() instanceof Map<?, ?> nested) {
                    result.addAll(propertyNames(stringKeyMap(nested)));
                }
            }
        }
        Object rawItems = schema.get("items");
        if (rawItems instanceof Map<?, ?> items) {
            result.addAll(propertyNames(stringKeyMap(items)));
        }
        return Set.copyOf(result);
    }

    private Map<String, Object> stringKeyMap(Map<?, ?> raw) {
        return raw.entrySet().stream()
                .filter(entry -> entry.getKey() instanceof String)
                .collect(Collectors.toMap(entry -> (String) entry.getKey(), entry -> entry.getValue()));
    }
}
