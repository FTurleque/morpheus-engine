package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The page of {@code list_projects} holds what {@code projects list --json} prints: same projects, order and keys. */
class RegisteredProjectsAreListedAlikeByTheCliAndMcpTest {

    @TempDir
    Path temp;

    @Test
    void thePageHoldsTheArrayThatTheCommandPrints() {
        cli("projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString());
        cli("projects", "add", "--workspace", RepositoryRoot.fixture("openspec-state-matrix").toString());

        String printed = cli("--json", "projects", "list").trim();

        assertTrue(printed.contains("openspec-basic") && printed.contains("openspec-state-matrix"), printed);
        assertEquals("{\"hasMore\":false,\"items\":" + printed + ",\"limit\":50,\"offset\":0,\"totalMatches\":2}",
                listProjects().trim());
    }

    private String listProjects() {
        McpSchema.CallToolResult result = MorpheusMcpServer.toolSpecifications(
                        temp.resolve("data").resolve("morpheus.db"),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(),
                        OperationalRecorder.noop(),
                        McpServerTestDefaults.noProviders())
                .stream()
                .filter(specification -> specification.tool().name().equals("list_projects"))
                .findFirst().orElseThrow()
                .callHandler().apply(null, McpSchema.CallToolRequest.builder("list_projects")
                        .arguments(Map.of()).build());
        return ((McpSchema.TextContent) result.content().getFirst()).text();
    }

    private String cli(String... command) {
        String[] arguments = new String[command.length + 2];
        arguments[0] = "--data-dir";
        arguments[1] = temp.resolve("data").toString();
        System.arraycopy(command, 0, arguments, 2, command.length);
        Properties properties = new Properties();
        properties.setProperty("os.name", System.getProperty("os.name"));
        properties.setProperty("user.home", temp.resolve("home").toString());
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        int exitCode;
        try (PrintStream out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            exitCode = MorpheusMain.run(
                    OperationalRuntime.of(OperationalLogMode.OFF), arguments, out, err, Map.of(), properties);
        }
        assertEquals(0, exitCode, stderr.toString(StandardCharsets.UTF_8));
        return stdout.toString(StandardCharsets.UTF_8);
    }
}
