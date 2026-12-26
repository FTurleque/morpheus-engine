package com.morpheus.mcp.server;

import com.morpheus.transport.mcp.BoundedStdioServerTransportProvider;
import io.modelcontextprotocol.json.McpJsonDefaults;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a client reads of the server before its first call, taken from the frames of a real session. */
class MorpheusMcpServerSelfDescriptionTest {
    private static final Pattern CITED_TOOL = Pattern.compile("\\b[a-z]+(?:_[a-z]+)+\\b");

    @TempDir
    Path temporaryDirectory;

    @Test
    void initializeTellsWhereAProjectIdentifierComesFromWhatIsReadAndThatSomeToolsWrite() throws IOException {
        List<String> frames = session();
        String instructions = String.valueOf(result(frames.get(0)).get("instructions"));

        assertTrue(instructions.contains("projectId"), instructions);
        assertTrue(instructions.contains("ACTIVE"), instructions);
        assertTrue(instructions.contains("readOnlyHint"), instructions);

        Set<String> cited = CITED_TOOL.matcher(instructions).results()
                .map(match -> match.group())
                .collect(Collectors.toCollection(TreeSet::new));
        assertFalse(cited.isEmpty(), "the instructions name no tool to start with");
        cited.removeAll(tools(frames.get(1)).stream().map(tool -> tool.get("name")).collect(Collectors.toSet()));
        assertEquals(Set.of(), cited, "the instructions name tools the server does not serve");
    }

    @Test
    void theCatalogueSaysWhichToolReadsAndWhichWrites() throws IOException {
        List<Map<String, Object>> tools = tools(session().get(1));

        assertEquals(true, readOnlyHint(tools, "find_requirements"));
        assertEquals(false, readOnlyHint(tools, "apply_change_lifecycle_transition"));
    }

    @Test
    void theDescribedCatalogueFitsInOneFrame() throws IOException {
        String frame = session().get(1);

        assertFalse(tools(frame).isEmpty(), "an empty catalogue fits in any frame");
        int bytes = frame.getBytes(StandardCharsets.UTF_8).length;
        assertTrue(bytes <= BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES,
                () -> "tools/list takes " + bytes + " bytes, more than the frame of "
                        + BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES);
    }

    /** The answers to {@code initialize} and to {@code tools/list}, in that order. */
    private List<String> session() {
        String input = """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"self-description-test","version":"1.0"}}}
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                """;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int exitCode = MorpheusMcpServer.run(temporaryDirectory.resolve("self-description.db"),
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), output);
        assertEquals(MorpheusMcpServer.EXIT_END_OF_INPUT, exitCode);
        List<String> frames = output.toString(StandardCharsets.UTF_8).lines().toList();
        assertEquals(2, frames.size(), () -> "one answer per request was expected: " + frames);
        return frames;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> result(String frame) throws IOException {
        Map<String, Object> message = McpJsonDefaults.getMapper().readValue(frame, Map.class);
        return (Map<String, Object>) message.get("result");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> tools(String frame) throws IOException {
        return (List<Map<String, Object>>) result(frame).get("tools");
    }

    private static Object readOnlyHint(List<Map<String, Object>> tools, String name) {
        Map<String, Object> tool = tools.stream().filter(candidate -> name.equals(candidate.get("name"))).findFirst()
                .orElseThrow(() -> new AssertionError(name + " is not served"));
        return ((Map<?, ?>) tool.get("annotations")).get("readOnlyHint");
    }
}
