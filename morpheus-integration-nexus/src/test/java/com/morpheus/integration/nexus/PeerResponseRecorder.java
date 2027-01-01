package com.morpheus.integration.nexus;

import com.morpheus.application.security.ExternalJarIntegrity;
import com.morpheus.transport.mcp.BoundedStdioClientTransport;
import com.morpheus.transport.mcp.McpPeerLaunch;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Records what a real NEXUS answers about the neutral project, for {@link RecordedPeerServer} to serve. Launched by
 * hand, never by a build: {@code docs/developer/INTEGRATIONS.md} gives the command. Every answer is held in memory and
 * checked before the first file is written, so a refusal leaves the versioned recording as it was.
 */
public final class PeerResponseRecorder {
    static final String DATA_DIRECTORY = "recorder.dataDirectory";
    static final String PROJECT = "neutral-greeting";
    static final String QUERY = "Greeter greets the reader";
    static final int TOKEN_BUDGET = 30;
    static final Set<String> SOURCES = Set.of("FILE", "SYMBOL", "TEST");
    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private PeerResponseRecorder() {
    }

    public static void main(String[] args) throws IOException {
        Path jar = Path.of(required("recorder.jar")).toRealPath();
        Path output = Path.of(required("recorder.output"));
        capture(new Request(
                Optional.ofNullable(System.getProperty(DATA_DIRECTORY)).filter(value -> !value.isBlank()).map(Path::of),
                usualDataDirectories(System.getProperty("user.home"), System.getenv()),
                dataDirectory -> new McpPeerLaunch(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        List.of("-Dnexus.home=" + dataDirectory, "-jar", jar.toString()),
                        Map.of()),
                Path.of(required("recorder.neutralProject")),
                version(jar), required("recorder.commit"), required("recorder.commitSource"),
                ExternalJarIntegrity.sha256(jar),
                System.getProperty("user.name"), output));
        System.out.println("recorded in " + output);
    }

    /**
     * What is recorded: from which data directory, never one of {@code usualDataDirectories}, by which launch, about
     * which neutral project, under which identity of the peer, by which account, never named in a file, and where.
     */
    record Request(
            Optional<Path> dataDirectory,
            List<Path> usualDataDirectories,
            Function<Path, McpPeerLaunch> launch,
            Path neutralProject,
            String version,
            String commit,
            String commitSource,
            String jarSha256,
            String account,
            Path output) {
    }

    /** The arguments the gateway sends; a gateway that sends others is refused by {@link RecordedPeerServer}. */
    static SortedMap<String, Map<String, Object>> calls() {
        return new TreeMap<>(Map.of(
                NexusMcpContextGateway.TOOL_LIST_PROJECTS, Map.of(),
                NexusMcpContextGateway.TOOL_BUILD_CONTEXT, contextArguments(),
                NexusMcpContextGateway.TOOL_EXPLAIN_CONTEXT, contextArguments()));
    }

    /** NEXUS refuses any constraint, so none is sent. */
    private static Map<String, Object> contextArguments() {
        return Map.of("project", PROJECT, "query", QUERY, "tokenBudget", TOKEN_BUDGET,
                "requestedSources", SOURCES.stream().sorted().toList());
    }

    static void capture(Request request) throws IOException {
        Path dataDirectory = dedicated(request.dataDirectory(), request.usualDataDirectories());
        Path root = request.neutralProject().toRealPath();
        SortedMap<String, String> files = new TreeMap<>();
        McpSyncClient client = McpClient.sync(new BoundedStdioClientTransport(
                        request.launch().apply(dataDirectory), McpJsonDefaults.getMapper(),
                        NexusMcpContextGateway.MAX_MCP_RESPONSE_BYTES,
                        failure -> System.err.println("a process of the peer may still run: " + failure)))
                .requestTimeout(TIMEOUT).build();
        try {
            client.initialize();
            requireOnlyTheNeutralProjectAndItsIndex(client);
            files.put(PeerRecording.TOOLS_LIST, pretty(McpJsonDefaults.getMapper().writeValueAsString(client.listTools())));
            for (Map.Entry<String, Map<String, Object>> call : calls().entrySet()) {
                String tool = call.getKey();
                files.put(PeerRecording.requestOf(tool), pretty(JSON.writeValueAsString(call.getValue())));
                files.put(PeerRecording.responseOf(tool),
                        withoutRoot(answer(client, tool, call.getValue()), root) + "\n");
            }
        } finally {
            if (!client.closeGracefully()) {
                System.err.println("the peer may still run: it did not close in time");
            }
        }
        files.put(PeerRecording.SHEET, sheet(request, root, files));
        PeerRecording recording = new PeerRecording(files);
        requireNoAccountName(recording, request.account());
        List<String> problems = recording.problems(RecordedNexus.PEER, RecordedNexus.READ_FIELDS);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("nothing was written: " + problems);
        }
        recording.write(request.output());
    }

    static List<Path> usualDataDirectories(String userHome, Map<String, String> environment) {
        List<Path> usual = new ArrayList<>(List.of(Path.of(userHome, ".nexus")));
        Optional.ofNullable(environment.get("NEXUS_HOME")).filter(value -> !value.isBlank())
                .ifPresent(value -> usual.add(Path.of(value)));
        Optional.ofNullable(environment.get("LOCALAPPDATA")).filter(value -> !value.isBlank())
                .ifPresent(value -> usual.add(Path.of(value, "NEXUS")));
        return List.copyOf(usual);
    }

    /** The data directory given, links resolved, when it is neither a usual one nor inside or around one. */
    private static Path dedicated(Optional<Path> dataDirectory, List<Path> usual) throws IOException {
        if (dataDirectory.isEmpty() || !Files.isDirectory(dataDirectory.get())) {
            throw new IllegalStateException(
                    "the peer was not launched: set -D" + DATA_DIRECTORY + " to an existing dedicated directory");
        }
        Path dedicated = dataDirectory.get().toRealPath();
        for (Path directory : usual) {
            Path resolved = Files.exists(directory) ? directory.toRealPath() : directory.toAbsolutePath().normalize();
            if (dedicated.startsWith(resolved) || resolved.startsWith(dedicated)) {
                throw new IllegalStateException("the peer was not launched: -D" + DATA_DIRECTORY
                        + " names the data directory the peer uses by default");
            }
        }
        return dedicated;
    }

    private static void requireOnlyTheNeutralProjectAndItsIndex(McpSyncClient client) {
        JsonNode projects = JSON.readTree(answer(client, NexusMcpContextGateway.TOOL_LIST_PROJECTS, Map.of()));
        long others = projects.valueStream()
                .filter(project -> !PROJECT.equals(project.path("name").asString("")))
                .count();
        if (others > 0) {
            throw new IllegalStateException("nothing was written: the peer knows " + others + " other project(s)");
        }
        String status = projects.path(0).path("indexStatus").asString("");
        if (!status.equals("READY")) {
            throw new IllegalStateException("nothing was written: the index of the neutral project is " + status);
        }
    }

    private static void requireNoAccountName(PeerRecording recording, String name) {
        Pattern account = Pattern.compile("(?<![A-Za-z0-9])" + Pattern.quote(name) + "(?![A-Za-z0-9])",
                Pattern.CASE_INSENSITIVE);
        recording.files().forEach((file, text) -> {
            boolean named = file.endsWith(".json")
                    ? PeerRecording.anyText(JSON.readTree(text), value -> account.matcher(value).find())
                    : account.matcher(text).find();
            if (named) {
                throw new IllegalStateException("nothing was written: " + file + " names the account that records");
            }
        });
    }

    private static String answer(McpSyncClient client, String tool, Map<String, Object> arguments) {
        McpSchema.CallToolResult result =
                client.callTool(McpSchema.CallToolRequest.builder(tool).arguments(arguments).build());
        if (Boolean.TRUE.equals(result.isError()) || result.content().size() != 1
                || !(result.content().getFirst() instanceof McpSchema.TextContent text)) {
            throw new IllegalStateException("nothing was written: " + tool + " did not answer with one text");
        }
        return text.text();
    }

    /**
     * The answer with the root of the neutral project, as JSON writes it, replaced by the marker. The path that follows
     * a Windows root is written with solidi, so that the same recording is accepted whatever system it was made on. A
     * longer name is another directory: the root is replaced only when it starts a path and a separator or a quote
     * follows it, and what is left is refused as a location.
     */
    private static String withoutRoot(String answer, Path root) {
        String written = root.toString();
        String escaped = JSON.writeValueAsString(written);
        return Pattern.compile("(?<![A-Za-z0-9_./\\\\-])(?:" + Pattern.quote(escaped.substring(1, escaped.length() - 1))
                        + "|" + Pattern.quote(written.replace('\\', '/')) + ")(?=[\"'/]|\\\\[\\\\\"])"
                        + "((?:\\\\\\\\[^\"\\\\\\s]+)*)")
                .matcher(answer)
                .replaceAll(found -> Matcher.quoteReplacement(
                        PeerRecording.ROOT_MARKER + found.group(1).replace("\\\\", "/")));
    }

    private static String sheet(Request request, Path root, Map<String, String> answers) throws IOException {
        int replacements = answers.values().stream()
                .mapToInt(answer -> answer.split(Pattern.quote(PeerRecording.ROOT_MARKER), -1).length - 1).sum();
        SortedMap<String, String> sheet = new TreeMap<>(Map.of(
                PeerRecording.PEER_NAME, RecordedNexus.PEER,
                PeerRecording.PEER_VERSION, request.version(),
                PeerRecording.PEER_COMMIT, request.commit(),
                PeerRecording.PEER_COMMIT_SOURCE, request.commitSource(),
                PeerRecording.PEER_JAR_SHA256, request.jarSha256(),
                PeerRecording.RECORDED_ON, LocalDate.now(ZoneOffset.UTC).toString(),
                PeerRecording.NEUTRAL_PROJECT_SHA256, PeerRecording.treeDigest(root),
                PeerRecording.ROOT_REPLACED_BY, PeerRecording.ROOT_MARKER,
                PeerRecording.ROOT_REPLACEMENTS, Integer.toString(replacements)));
        StringBuilder text = new StringBuilder();
        sheet.forEach((key, value) -> text.append(key).append('=').append(value).append('\n'));
        return text.toString();
    }

    /** Indented, its keys in order: a peer lists the properties of a schema in another order at each start. */
    private static String pretty(String json) {
        return JSON.writerWithDefaultPrettyPrinter().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .writeValueAsString(JSON.readValue(json, Object.class)).replace("\r\n", "\n") + "\n";
    }

    private static String version(Path jar) throws IOException {
        try (JarFile archive = new JarFile(jar.toFile())) {
            String version = archive.getManifest().getMainAttributes().getValue("Implementation-Version");
            return Optional.ofNullable(version).orElseThrow(() ->
                    new IllegalStateException("the peer was not launched: its JAR states no Implementation-Version"));
        }
    }

    private static String required(String property) {
        String value = System.getProperty(property, "");
        if (value.isBlank()) {
            throw new IllegalStateException("the peer was not launched: -D" + property + " is missing");
        }
        return value;
    }
}
