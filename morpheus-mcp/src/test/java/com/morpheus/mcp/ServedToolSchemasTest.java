package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * What a client may send to each tool: parameter names, types, bounds, admitted values and required parameters,
 * compared with {@code tool-schemas.txt}, one tool per line. The texts that describe a parameter constrain nothing and
 * are left out, so a rewritten description never changes this record and a changed bound always does. When the record
 * differs, the served one is written to {@code target/transcripts-actual/tool-schemas.txt}.
 */
class ServedToolSchemasTest {
    private static final String RECORD = "tool-schemas.txt";

    @TempDir
    Path tempDir;

    @Test
    void theServedSchemasConstrainExactlyWhatTheRecordSays() throws IOException {
        Map<String, Map<?, ?>> served = served();
        assertFalse(served.isEmpty(), "the server publishes no tool");

        List<String> differences = differences(recorded(), served);

        if (!differences.isEmpty()) {
            Path written = Path.of("target", "transcripts-actual", RECORD);
            Files.createDirectories(written.getParent());
            Files.writeString(written, text(served), StandardCharsets.UTF_8);
        }
        assertEquals(List.of(), differences,
                "a served schema differs from its record; the served one is in target/transcripts-actual");
    }

    @Test
    void aChangedBoundIsNamedWithItsToolItsParameterAndBothValues() {
        assertEquals(
                List.of("search: limit.maximum is recorded as 100 and served as 200"),
                differences(
                        Map.of("search", schema(Map.of("limit", Map.of("type", "integer", "maximum", 100)))),
                        Map.of("search", schema(Map.of("limit", Map.of("type", "integer", "maximum", 200))))));
    }

    @Test
    void anAddedToolARemovedToolAndARemovedParameterAreEachNamed() {
        Map<?, ?> text = Map.of("type", "string");
        assertEquals(
                List.of(
                        "added: served without a record",
                        "changed: query.type is recorded as string and served as absent",
                        "removed: recorded and no longer served"),
                differences(
                        Map.of("removed", schema(Map.of("query", text)), "changed", schema(Map.of("id", text, "query", text))),
                        Map.of("added", schema(Map.of("query", text)), "changed", schema(Map.of("id", text)))));
    }

    @Test
    void aDescriptionChangesNothingAndAParameterNamedDescriptionIsStillCompared() {
        assertEquals(List.of(), differences(
                Map.of("search", schema(Map.of("query", Map.of("type", "string")))),
                Map.of("search", schema(Map.of("query", Map.of("type", "string", "description", "Words to find."))))));
        assertEquals(
                List.of("search: description.type is recorded as string and served as integer"),
                differences(
                        Map.of("search", schema(Map.of("description", Map.of("type", "string")))),
                        Map.of("search", schema(Map.of("description", Map.of("type", "integer"))))));
    }

    private Map<String, Map<?, ?>> served() throws IOException {
        Map<String, Map<?, ?>> schemas = new TreeMap<>();
        for (McpServerFeatures.SyncToolSpecification specification : MorpheusMcpServer.toolSpecifications(
                tempDir.resolve("schemas.db").toAbsolutePath(),
                new ExternalReferenceResolverRegistry(List.of()),
                McpServerTestDefaults.unconfiguredTechnicalContext(),
                McpServerTestDefaults.deniedWriteCapability(),
                OperationalRecorder.noop(),
                McpServerTestDefaults.noProviders())) {
            McpSchema.Tool tool = specification.tool();
            schemas.put(tool.name(), parsed(McpJsonDefaults.getMapper().writeValueAsString(tool.inputSchema())));
        }
        return schemas;
    }

    private static Map<String, Map<?, ?>> recorded() throws IOException {
        Map<String, Map<?, ?>> schemas = new TreeMap<>();
        try (InputStream stream = ServedToolSchemasTest.class.getResourceAsStream("transcripts/" + RECORD)) {
            if (stream == null) {
                return schemas;
            }
            for (String line : new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                int separator = line.indexOf(' ');
                schemas.put(line.substring(0, separator), parsed(line.substring(separator + 1)));
            }
        }
        return schemas;
    }

    private static Map<?, ?> parsed(String json) throws IOException {
        return McpJsonDefaults.getMapper().readValue(json, Map.class);
    }

    private static String text(Map<String, Map<?, ?>> schemas) {
        CanonicalJsonSerializer json = new CanonicalJsonSerializer();
        StringBuilder text = new StringBuilder();
        schemas.forEach((name, schema) ->
                text.append(name).append(' ').append(json.toJson(withoutDescriptions(schema, false))).append('\n'));
        return text.toString();
    }

    private static Map<?, ?> schema(Map<String, ?> properties) {
        return Map.of("type", "object", "properties", properties);
    }

    private static List<String> differences(Map<String, Map<?, ?>> recorded, Map<String, Map<?, ?>> served) {
        List<String> differences = new ArrayList<>();
        TreeSet<String> names = new TreeSet<>(recorded.keySet());
        names.addAll(served.keySet());
        for (String name : names) {
            if (!recorded.containsKey(name)) {
                differences.add(name + ": served without a record");
            } else if (!served.containsKey(name)) {
                differences.add(name + ": recorded and no longer served");
            } else {
                Map<String, String> before = constraints(recorded.get(name));
                Map<String, String> after = constraints(served.get(name));
                TreeSet<String> paths = new TreeSet<>(before.keySet());
                paths.addAll(after.keySet());
                paths.stream()
                        .filter(path -> !before.getOrDefault(path, "absent").equals(after.getOrDefault(path, "absent")))
                        .map(path -> name + ": " + path + " is recorded as " + before.getOrDefault(path, "absent")
                                + " and served as " + after.getOrDefault(path, "absent"))
                        .forEach(differences::add);
            }
        }
        return differences;
    }

    /** Each constraint of a schema by its path; the path of a parameter's constraint starts with its name. */
    private static Map<String, String> constraints(Map<?, ?> schema) {
        Map<String, String> constraints = new TreeMap<>();
        collect(withoutDescriptions(schema, false), "", constraints);
        return constraints;
    }

    private static void collect(Map<?, ?> schema, String prefix, Map<String, String> constraints) {
        schema.forEach((key, value) -> {
            String path = key.equals("properties") ? prefix : prefix + key + ".";
            if (value instanceof Map<?, ?> nested && !nested.isEmpty()) {
                collect(nested, path, constraints);
            } else {
                constraints.put(prefix + key, String.valueOf(value));
            }
        });
    }

    /** Under {@code properties} the keys are parameter names, one of which may be {@code description}. */
    private static Map<?, ?> withoutDescriptions(Map<?, ?> schema, boolean namesParameters) {
        Map<String, Object> kept = new LinkedHashMap<>();
        schema.forEach((key, value) -> {
            if (namesParameters || !key.equals("description")) {
                kept.put(key.toString(), value instanceof Map<?, ?> nested
                        ? withoutDescriptions(nested, !namesParameters && key.equals("properties"))
                        : value);
            }
        });
        return kept;
    }
}
