package com.morpheus.integration.minos;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * An MCP STDIO peer that serves the recording found in the directory it is given: the recorded tools, and the recorded
 * text of a tool called with the recorded arguments. Any other call is an error that says what differs. The tools are
 * declared before the transport opens: a client that lists them at once would otherwise read an incomplete list.
 */
public final class RecordedPeerServer {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private RecordedPeerServer() {
    }

    public static void main(String[] args) throws Exception {
        PeerRecording recording = PeerRecording.read(Path.of(args[0]));
        McpSchema.ListToolsResult listed = McpJsonDefaults.getMapper().readValue(
                recording.files().get(PeerRecording.TOOLS_LIST), McpSchema.ListToolsResult.class);
        McpSyncServer server = McpServer.sync(new StdioServerTransportProvider(McpJsonDefaults.getMapper()))
                .serverInfo("recorded-peer", "1.0")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
                .validateToolInputs(true)
                .tools(listed.tools().stream().map(tool -> McpServerFeatures.SyncToolSpecification.builder()
                        .tool(tool)
                        .callHandler((exchange, request) -> answer(recording, tool.name(), request.arguments()))
                        .build()).toList())
                .build();
        try {
            Thread.currentThread().join();
        } finally {
            server.close();
        }
    }

    private static McpSchema.CallToolResult answer(PeerRecording recording, String tool, Map<String, Object> arguments) {
        String expected = recording.files().get(PeerRecording.requestOf(tool));
        String text = recording.files().get(PeerRecording.responseOf(tool));
        if (expected == null || text == null) {
            return result("no recorded answer for " + tool, true);
        }
        JsonNode sent = JSON.readTree(JSON.writeValueAsString(arguments == null ? Map.of() : arguments));
        if (!sent.equals(JSON.readTree(expected))) {
            return result("the arguments of " + tool + " differ from the recorded ones", true);
        }
        return result(text.stripTrailing(), false);
    }

    private static McpSchema.CallToolResult result(String text, boolean error) {
        return McpSchema.CallToolResult.builder(List.of(McpSchema.TextContent.builder(text).build()))
                .isError(error)
                .build();
    }
}
