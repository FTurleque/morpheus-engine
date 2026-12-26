package com.morpheus.cli;

import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.cli.command.CliExitCode;
import com.morpheus.cli.launch.ApiLaunchOptions;
import com.morpheus.cli.launch.McpLaunchOptions;
import com.morpheus.cli.launch.RemoteApiLaunchOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusMainTest {
    @TempDir
    Path tempDir;

    @Test
    void officialLauncherKeepsAPlainSyncIncrementalInsteadOfInjectingForce() {
        String projectId = registerFixtureProject();

        Invocation bootstrap = launch("--data-dir", data().toString(), "sync", "--project", projectId);
        assertEquals(CliExitCode.SUCCESS.code(), bootstrap.exitCode(), bootstrap.stderr());
        assertTrue(bootstrap.stdout().contains("mode=FULL_REBUILD"), bootstrap.stdout());

        Invocation unchanged = launch("--data-dir", data().toString(), "sync", "--project", projectId);
        assertEquals(CliExitCode.SUCCESS.code(), unchanged.exitCode(), unchanged.stderr());
        assertTrue(unchanged.stdout().contains("mode=INCREMENTAL"), unchanged.stdout());
        assertTrue(unchanged.stdout().contains("fullRebuildReason=none"), unchanged.stdout());
        assertTrue(unchanged.stdout().contains("published=false"), unchanged.stdout());
    }

    @Test
    void officialLauncherForwardsAnExplicitForceExactlyOnce() {
        String projectId = registerFixtureProject();
        assertEquals(CliExitCode.SUCCESS.code(), launch("--data-dir", data().toString(), "sync", "--project", projectId).exitCode());

        Invocation forced = launch("--data-dir", data().toString(), "sync", "--project", projectId, "--force");

        // A second --force would be rejected by CommandOptions as a duplicate option, so SUCCESS proves single delivery.
        assertEquals(CliExitCode.SUCCESS.code(), forced.exitCode(), forced.stderr());
        assertTrue(forced.stdout().contains("mode=FULL_REBUILD"), forced.stdout());
        assertTrue(forced.stdout().contains("fullRebuildReason=FORCED"), forced.stdout());
    }

    @Test
    void officialLauncherForwardsGlobalLayoutFlagsBeforeASyncWithoutForcing() {
        String projectId = registerFixtureProject();
        assertEquals(CliExitCode.SUCCESS.code(), launch("--data-dir", data().toString(), "sync", "--project", projectId).exitCode());

        Invocation json = launch("--data-dir", data().toString(), "--json", "sync", "--project", projectId);
        assertEquals(CliExitCode.SUCCESS.code(), json.exitCode(), json.stderr());
        assertTrue(json.stdout().contains("\"mode\":\"INCREMENTAL\""), json.stdout());

        Invocation config = launch(
                "--data-dir", data().toString(),
                "--config-dir", tempDir.resolve("config").toString(),
                "sync", "--project", projectId);
        assertEquals(CliExitCode.SUCCESS.code(), config.exitCode(), config.stderr());
        assertTrue(config.stdout().contains("mode=INCREMENTAL"), config.stdout());

        Invocation db = launch(
                "--data-dir", data().toString(),
                "--db", data().resolve("morpheus.db").toString(),
                "sync", "--project", projectId);
        assertEquals(CliExitCode.SUCCESS.code(), db.exitCode(), db.stderr());
        assertTrue(db.stdout().contains("mode=INCREMENTAL"), db.stdout());
    }

    @Test
    void detectsAndParsesNativeMcpStdioCommandWithoutProtocolOutput() {
        assertTrue(McpLaunchOptions.isMcpCommand(new String[]{"--db", "state.db", "mcp", "--stdio"}));
        assertFalse(McpLaunchOptions.isMcpCommand(new String[]{"requirements", "find"}));

        Properties properties = properties();
        McpLaunchOptions options = McpLaunchOptions.parse(
                new String[]{"mcp", "--stdio", "--db", "state.db"}, Map.of(), properties);

        assertEquals(Path.of("state.db").toAbsolutePath().normalize(), options.layout().databasePath());
    }

    @Test
    void anMcpLaunchServesEveryToolUnlessItAsksForAProfile() {
        assertEquals("all", toolProfile());
        assertEquals("core", toolProfile("--tools", "core"));
        assertEquals("core", toolProfile("--tools=core"));
        assertEquals("all", toolProfile("--tools", "all"));
    }

    private String toolProfile(String... option) {
        List<String> args = new ArrayList<>(List.of("mcp", "--stdio"));
        args.addAll(List.of(option));
        return McpLaunchOptions.parse(args.toArray(String[]::new), Map.of(), properties()).toolProfile();
    }

    /** The launcher parses before any server exists: a refusal creates nothing. */
    @Test
    void anUnknownToolProfileIsAUsageErrorThatNamesTheDeclaredOnesAndCreatesNothing() {
        for (String[] option : List.of(new String[]{"--tools", "tout"}, new String[]{"--tools=tout"})) {
            List<String> args = new ArrayList<>(List.of("--data-dir", data().toString(), "mcp", "--stdio"));
            args.addAll(List.of(option));
            ByteArrayOutputStream stderr = new ByteArrayOutputStream();

            int exitCode = MorpheusMain.runMcp(
                    OperationalRuntime.of(OperationalLogMode.OFF),
                    args.toArray(String[]::new),
                    new PrintStream(stderr, true, StandardCharsets.UTF_8),
                    Map.of(),
                    properties());

            String refusal = stderr.toString(StandardCharsets.UTF_8);
            assertEquals(CliExitCode.USAGE.code(), exitCode, refusal);
            assertTrue(refusal.contains("--tools must be one of [core, all]: tout"), refusal);
            assertFalse(Files.exists(data()));
        }
    }

    @Test
    void aToolProfileOptionWithoutAValueIsRefusedByName() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> toolProfile("--tools"));
        assertEquals("--tools requires a value: one of [core, all]", refused.getMessage());
    }

    @Test
    void detectsAndParsesNativeApiCommandWithLoopbackDefaults() {
        assertTrue(ApiLaunchOptions.isApiCommand(new String[]{"--db", "state.db", "api"}));
        assertFalse(ApiLaunchOptions.isApiCommand(new String[]{"mcp", "--stdio"}));

        ApiLaunchOptions defaults = ApiLaunchOptions.parse(
                new String[]{"api", "--db", "state.db"}, Map.of(), properties());
        assertEquals("127.0.0.1", defaults.host());
        assertEquals(8765, defaults.port());
        assertEquals(Path.of("state.db").toAbsolutePath().normalize(), defaults.layout().databasePath());

        ApiLaunchOptions explicit = ApiLaunchOptions.parse(
                new String[]{"--db=state.db", "api", "--host=localhost", "--port=9876"}, Map.of(), properties());
        assertEquals("localhost", explicit.host());
        assertEquals(9876, explicit.port());
    }

    @Test
    void officialHelpDocumentsMcpHeadlessApiAndOptionalMinosModes() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        int exit;
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            exit = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), new String[]{"help"}, out, err, Map.of(), properties());
        }

        assertEquals(CliExitCode.SUCCESS.code(), exit);
        String help = output.toString(StandardCharsets.UTF_8);
        assertTrue(help.contains("mcp --stdio"));
        assertTrue(help.contains("api [--host HOST] [--port PORT]"));
        assertTrue(help.contains("/api/v1"));
        assertTrue(help.contains("minos-status"));
        assertTrue(help.contains("external-references list"));
        assertTrue(help.contains("MORPHEUS_MINOS_JAR"));
        assertTrue(help.contains("server identity create --principal NAME --role READ|WRITE|ADMIN [--expires-at ISO-8601]"));
        assertTrue(help.contains("server identity rotate --principal NAME [--expires-at ISO-8601|never]"));
        assertTrue(help.contains("at least one active ADMIN identity"));
        assertTrue(help.contains("--expires-at never makes the credential permanent"));
        assertTrue(errors.toString(StandardCharsets.UTF_8).isEmpty());
    }

    @Test
    void helpIsDetectedAfterSkippingAValueConsumingGlobalFlag() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        int exit;
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            exit = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), new String[]{"--data-dir", "data", "help"}, out, err, Map.of(), properties());
        }

        assertEquals(CliExitCode.SUCCESS.code(), exit);
        String help = output.toString(StandardCharsets.UTF_8);
        assertTrue(help.contains("mcp --stdio"));
        assertTrue(help.contains("api [--host HOST] [--port PORT]"));
        assertTrue(help.contains("Usage:"));
        assertTrue(help.contains("Team / remote server (opt-in):"));
        assertTrue(help.contains("JARVIS / orchestration contract (read-only):"));
        assertTrue(errors.toString(StandardCharsets.UTF_8).isEmpty());
    }

    @Test
    void emptyArgumentsAreTreatedAsAnImplicitHelpRequestWithoutForcingSync() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();

        int exit;
        try (PrintStream out = new PrintStream(output, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            exit = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), new String[0], out, err, Map.of(), properties());
        }

        assertEquals(CliExitCode.SUCCESS.code(), exit);
        String help = output.toString(StandardCharsets.UTF_8);
        assertTrue(help.contains("mcp --stdio"));
        assertTrue(help.contains("api [--host HOST] [--port PORT]"));
    }

    @Test
    void rejectsUnsupportedMcpModesAndJsonWrapper() {
        Properties properties = properties();
        IllegalArgumentException withoutMode = assertThrows(IllegalArgumentException.class,
                () -> McpLaunchOptions.parse(new String[]{"mcp"}, Map.of(), properties));
        assertEquals("M10 supports only: mcp --stdio", withoutMode.getMessage());
        IllegalArgumentException httpMode = assertThrows(IllegalArgumentException.class,
                () -> McpLaunchOptions.parse(new String[]{"mcp", "--http"}, Map.of(), properties));
        assertEquals("M10 supports only: mcp --stdio", httpMode.getMessage());
        IllegalArgumentException jsonWrapper = assertThrows(IllegalArgumentException.class,
                () -> McpLaunchOptions.parse(new String[]{"mcp", "--stdio", "--json"}, Map.of(), properties));
        assertEquals("--json is not valid for MCP transport mode", jsonWrapper.getMessage());
    }

    /** The launch parsers refuse after their loop, a shape the option guard does not see; this test holds it. */
    @Test
    void eachLaunchParserNamesAnUnknownArgument() {
        Properties properties = properties();
        Map<String, String> environment = Map.of("MORPHEUS_SERVER_TLS_PASSWORD", "changeit");

        IllegalArgumentException mcp = assertThrows(IllegalArgumentException.class,
                () -> McpLaunchOptions.parse(new String[]{"mcp", "--stdio", "--verbose"}, environment, properties));
        IllegalArgumentException api = assertThrows(IllegalArgumentException.class,
                () -> ApiLaunchOptions.parse(new String[]{"api", "--verbose"}, environment, properties));
        IllegalArgumentException remote = assertThrows(IllegalArgumentException.class,
                () -> RemoteApiLaunchOptions.parse(new String[]{"api", "--remote", "--verbose"}, environment, properties));

        assertTrue(mcp.getMessage().contains("unknown MCP launcher arguments: [--verbose]"), mcp.getMessage());
        assertTrue(api.getMessage().contains("unknown API launcher arguments: [--verbose]"), api.getMessage());
        assertTrue(remote.getMessage().contains("unknown remote API arguments: [--verbose]"), remote.getMessage());
    }

    @Test
    void rejectsInvalidApiPortJsonAndUnknownArguments() {
        Properties properties = properties();
        IllegalArgumentException zeroPort = assertThrows(IllegalArgumentException.class,
                () -> ApiLaunchOptions.parse(new String[]{"api", "--port", "0"}, Map.of(), properties));
        assertEquals("--port must be between 1 and 65535", zeroPort.getMessage());
        IllegalArgumentException oversizedPort = assertThrows(IllegalArgumentException.class,
                () -> ApiLaunchOptions.parse(new String[]{"api", "--port", "70000"}, Map.of(), properties));
        assertEquals("--port must be between 1 and 65535", oversizedPort.getMessage());
        IllegalArgumentException jsonWrapper = assertThrows(IllegalArgumentException.class,
                () -> ApiLaunchOptions.parse(new String[]{"api", "--json"}, Map.of(), properties));
        assertEquals("--json is not valid for API server mode", jsonWrapper.getMessage());
        IllegalArgumentException tlsFlag = assertThrows(IllegalArgumentException.class,
                () -> ApiLaunchOptions.parse(new String[]{"api", "--tls"}, Map.of(), properties));
        assertEquals("unknown API launcher arguments: [--tls]", tlsFlag.getMessage());
    }

    private Path data() {
        return tempDir.resolve("data");
    }

    private String registerFixtureProject() {
        Invocation add = launch("--data-dir", data().toString(), "projects", "add", "--workspace", RepositoryRoot.fixture("openspec-basic").toString());
        assertEquals(CliExitCode.SUCCESS.code(), add.exitCode(), add.stderr());
        return add.stdout().lines()
                .filter(line -> line.startsWith("projectId="))
                .findFirst()
                .map(line -> line.substring("projectId=".length()).trim())
                .orElseThrow(() -> new AssertionError("missing projectId in output: " + add.stdout()));
    }

    private Invocation launch(String... args) {
        ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        try (PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8)) {
            int exitCode = MorpheusMain.run(OperationalRuntime.of(OperationalLogMode.OFF), args, out, err, Map.of(), properties());
            return new Invocation(
                    exitCode,
                    outBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                    errBytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"));
        }
    }

    private record Invocation(int exitCode, String stdout, String stderr) {}

    private Properties properties() {
        Properties properties = new Properties();
        properties.setProperty("user.home", Path.of("home").toAbsolutePath().toString());
        properties.setProperty("os.name", "Linux");
        return properties;
    }
}
