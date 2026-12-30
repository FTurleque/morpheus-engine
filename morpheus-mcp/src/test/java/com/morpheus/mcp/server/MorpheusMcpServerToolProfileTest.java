package com.morpheus.mcp.server;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.mcp.McpServerTestDefaults;
import com.morpheus.mcp.McpToolProfile;
import io.modelcontextprotocol.json.McpJsonDefaults;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a client of each profile lists, what it is told, and what a call to a tool the profile does not serve gets. */
class MorpheusMcpServerToolProfileTest {
    private static final String CREATE_PACK = "{\"name\":\"create_policy_pack\",\"arguments\":{\"name\":\"Pack\","
            + "\"rules\":[{\"description\":\"No orphan requirement.\",\"kind\":\"QUALITY_THRESHOLD\","
            + "\"severity\":\"WARNING\",\"qualityMetric\":\"ORPHAN_REQUIREMENTS\",\"comparison\":\"LTE\","
            + "\"threshold\":3.0}],\"actor\":\"test\",\"reason\":\"profile test\"}}";
    private static final String LIST_PACKS = "{\"name\":\"list_policy_packs\",\"arguments\":{}}";
    private static final String PRODUCT_INFO = "{\"name\":\"get_product_info\",\"arguments\":{}}";

    @TempDir
    Path temporaryDirectory;

    @Test
    void theShortProfileListsNoAdministrationToolAndTheCompleteOneAddsThem() throws IOException {
        List<String> core = listed(McpToolProfile.CORE);
        List<String> all = listed(McpToolProfile.ALL);

        assertTrue(core.containsAll(List.of("list_projects", "find_requirements", "get_quality_report")), core::toString);
        for (String administration : List.of("create_portfolio", "create_saved_view", "create_policy_pack")) {
            assertFalse(core.contains(administration), core::toString);
            assertTrue(all.contains(administration), all::toString);
        }
        assertTrue(all.containsAll(core), "the complete profile must list every tool of the short one");
    }

    @Test
    void theInstructionsNameTheProfileServedAndTheOptionThatServesTheOther() throws IOException {
        String core = instructions(McpToolProfile.CORE);
        String all = instructions(McpToolProfile.ALL);

        assertTrue(core.contains("the short catalogue, core") && core.contains("--tools all"), core);
        assertFalse(core.contains("--tools core"), core);
        assertTrue(all.contains("every tool, all") && all.contains("--tools core"), all);
        assertFalse(all.contains("--tools all"), all);
    }

    @Test
    void theShortProfileNamesEveryFamilyItLeavesOutAndTheCompleteOneNamesNone() throws IOException {
        String core = instructions(McpToolProfile.CORE);
        String all = instructions(McpToolProfile.ALL);
        String absences = core.substring(core.indexOf("Profile:"));

        for (String family : List.of("Portfolios", "structured queries and exports", "saved views",
                "policy packs and their evaluation", "reasoning", "applying a transition", "are not in it")) {
            assertTrue(absences.contains(family), () -> family + " is not named: " + absences);
        }
        assertFalse(all.contains("are not in it"), all);
    }

    /** The answer is the SDK's own: this server registers no handler for the name and writes no refusal. */
    @Test
    void aToolOutsideTheProfileAnswersAsAnUnknownToolRunsNothingAndLeavesTheSessionOpen() throws IOException {
        Path database = temporaryDirectory.resolve("outside.db");
        Map<Integer, Map<String, Object>> answers = calls(database, McpToolProfile.CORE, CREATE_PACK, PRODUCT_INFO);

        assertUnknown(answers.get(2), "create_policy_pack");
        assertServed(answers.get(3));
        assertFalse(String.valueOf(result(calls(database, McpToolProfile.ALL, LIST_PACKS).get(2))).contains("Pack"),
                "a refused call must create no pack");
    }

    /** What makes the refusal above mean something: the same call creates the pack when the tool is served. */
    @Test
    void theSameCallCreatesThePackUnderTheCompleteProfile() throws IOException {
        Path database = temporaryDirectory.resolve("served.db");
        Map<Integer, Map<String, Object>> answers = calls(database, McpToolProfile.ALL, CREATE_PACK);

        assertServed(answers.get(2));
        assertTrue(String.valueOf(result(calls(database, McpToolProfile.ALL, LIST_PACKS).get(2))).contains("Pack"));
    }

    @Test
    void aToolNoProfileServesAnswersTheSameWayInBoth() throws IOException {
        for (McpToolProfile profile : McpToolProfile.values()) {
            Map<Integer, Map<String, Object>> answers = calls(temporaryDirectory.resolve(profile + ".db"), profile,
                    "{\"name\":\"no_such_tool\",\"arguments\":{}}", PRODUCT_INFO);

            assertUnknown(answers.get(2), "no_such_tool");
            assertServed(answers.get(3));
        }
    }

    @Test
    void aProfileNobodyDeclaredIsRefusedBeforeTheDatabaseIsTouched() {
        Path database = temporaryDirectory.resolve("refused.db");

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> MorpheusMcpServer.run(
                database,
                new ExternalReferenceResolverRegistry(List.of()),
                McpServerTestDefaults.unconfiguredTechnicalContext(),
                McpServerTestDefaults.deniedWriteCapability(),
                OperationalRecorder.noop(),
                McpServerTestDefaults.noProviders(),
                "tout"));

        assertEquals("unknown MCP tool profile: tout; expected one of [core, all]", refused.getMessage());
        assertFalse(Files.exists(database));
    }

    @Test
    void aLaunchThatAsksForNothingServesEveryTool() {
        assertEquals("all", MorpheusMcpServer.DEFAULT_TOOL_PROFILE);
        assertEquals(List.of("core", "all"), MorpheusMcpServer.TOOL_PROFILES);
    }

    private static void assertUnknown(Map<String, Object> answer, String tool) {
        Map<?, ?> error = (Map<?, ?>) answer.get("error");
        assertEquals(-32602, error.get("code"), answer::toString);
        assertEquals("Unknown tool: invalid_tool_name", error.get("message"), answer::toString);
        assertEquals("Tool not found: " + tool, error.get("data"), answer::toString);
    }

    private static void assertServed(Map<String, Object> answer) {
        assertEquals(false, result(answer).get("isError"), answer::toString);
    }

    @SuppressWarnings("unchecked")
    private List<String> listed(McpToolProfile profile) throws IOException {
        Map<String, Object> answer = session(temporaryDirectory.resolve("list.db"), profile,
                List.of(request(2, "tools/list", "{}"))).get(2);
        return ((List<Map<String, Object>>) result(answer).get("tools")).stream()
                .map(tool -> String.valueOf(tool.get("name")))
                .toList();
    }

    private String instructions(McpToolProfile profile) throws IOException {
        return String.valueOf(result(session(
                temporaryDirectory.resolve("instructions.db"), profile, List.of()).get(1)).get("instructions"));
    }

    /** The answers to {@code calls}, by request identifier, the first call being request 2. */
    private static Map<Integer, Map<String, Object>> calls(Path database, McpToolProfile profile, String... calls)
            throws IOException {
        List<String> requests = new ArrayList<>();
        for (String call : calls) {
            requests.add(request(requests.size() + 2, "tools/call", call));
        }
        return session(database, profile, requests);
    }

    private static String request(int id, String method, String params) {
        return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"" + method + "\",\"params\":" + params + "}";
    }

    /** One session until end of input: every request is answered and the server ends on the end of its input. */
    @SuppressWarnings("unchecked")
    private static Map<Integer, Map<String, Object>> session(
            Path database, McpToolProfile profile, List<String> requests) throws IOException {
        StringBuilder input = new StringBuilder(request(1, "initialize",
                "{\"protocolVersion\":\"2025-11-25\",\"capabilities\":{},"
                        + "\"clientInfo\":{\"name\":\"profile-test\",\"version\":\"1.0\"}}"))
                .append("\n{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}\n");
        requests.forEach(request -> input.append(request).append('\n'));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int exitCode = MorpheusMcpServer.run(database, profile,
                new ByteArrayInputStream(input.toString().getBytes(StandardCharsets.UTF_8)), output);
        assertEquals(MorpheusMcpServer.EXIT_END_OF_INPUT, exitCode);
        Map<Integer, Map<String, Object>> answers = new LinkedHashMap<>();
        for (String line : output.toString(StandardCharsets.UTF_8).lines().toList()) {
            Map<String, Object> answer = McpJsonDefaults.getMapper().readValue(line, Map.class);
            answers.put((Integer) answer.get("id"), answer);
        }
        assertEquals(requests.size() + 1, answers.size(), () -> "one answer per request was expected: " + answers);
        return answers;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> result(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("result");
    }
}
