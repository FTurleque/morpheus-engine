package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.m21.PublicSurfaceManifest;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The server describes each of its tools to a client that knows nothing else: every parameter has a description, every
 * tool says whether it only reads, as the {@code intent} column of {@code contracts/public-surfaces.tsv} does, and
 * every tool named by the instructions or by a description is served, in each profile.
 *
 * <p>The assertions read the served values, those of {@code MorpheusMcpServer.toolSpecifications} in the default
 * wiring, not the text of the sources: a tool added by any class is judged the day it is added.</p>
 *
 * <p><b>What it does not cover.</b> That a description is right: a wrong sentence passes, and the review reads it. A
 * tool name is recognised by its underscore, so a tool named by one word would not be seen as cited;
 * {@link #everyServedToolNameIsOneTheCitationCheckRecognises} refuses such a name.</p>
 */
class ServedCatalogueDescribesItselfTest {
    private static final Pattern CITED_TOOL = Pattern.compile("\\b[a-z]+(?:_[a-z]+)+\\b");

    @TempDir
    Path temporaryDirectory;

    @Test
    void everyParameterOfEveryServedToolIsDescribed() {
        assertEquals(List.of(), undescribedParameters(served()));
    }

    @Test
    void everyServedToolIsAnnotatedWithTheIntentOfItsManifestRow() throws IOException {
        assertEquals(List.of(), intentMismatches(served(), PublicSurfaceManifest.rows(RepositoryRoot.locate())));
    }

    @Test
    void theInstructionsAreWithinTheirBoundAndNameOnlyServedTools() {
        for (McpToolProfile profile : McpToolProfile.values()) {
            assertEquals(List.of(),
                    instructionProblems(MorpheusMcpServer.instructions(profile), names(served(profile))),
                    () -> "profile " + profile);
        }
    }

    @Test
    void theDescriptionsNameOnlyServedTools() {
        for (McpToolProfile profile : McpToolProfile.values()) {
            assertEquals(List.of(), unservedToolsNamedByDescriptions(served(profile)), () -> "profile " + profile);
        }
    }

    @Test
    void everyServedToolNameIsOneTheCitationCheckRecognises() {
        assertEquals(Set.of(), names(served()).stream()
                .filter(name -> !CITED_TOOL.matcher(name).matches())
                .collect(Collectors.toSet()));
    }

    @Test
    void anEmptyCatalogueIsAFailureNotAPass() {
        assertEquals(List.of("no tool was served: the guard read nothing"), undescribedParameters(List.of()));
        assertEquals(List.of("no tool was served: the guard read nothing"), intentMismatches(List.of(), rows()));
        assertEquals(List.of("no tool was served: the guard read nothing"), unservedToolsNamedByDescriptions(List.of()));
        assertEquals(List.of("no parameter was served: the guard read nothing"),
                undescribedParameters(List.of(tool("bare_tool", Map.of(), true))));
    }

    @Test
    void anUndescribedParameterIsNamedWithItsToolEvenWhenItIsNested() {
        Map<String, Object> properties = Map.of(
                "absent", Map.of("type", "string"),
                "blank", Map.of("type", "string", "description", " "),
                "described", Map.of("type", "string", "description", "Something to say."),
                "rules", Map.of("type", "array", "description", "The rules.",
                        "items", Map.of("type", "object", "properties", Map.of("inner", Map.of("type", "string")))));

        assertEquals(List.of(
                "one_tool: parameter absent has no description",
                "one_tool: parameter blank has no description",
                "one_tool: parameter rules.inner has no description"),
                undescribedParameters(List.of(tool("one_tool", properties, true))));
    }

    @Test
    void anAnnotationAgainstTheManifestIsNamedWithBothValues() {
        List<McpSchema.Tool> tools = List.of(
                tool("reads_well", Map.of(), true),
                tool("writes_well", Map.of(), false),
                tool("writes_but_says_it_reads", Map.of(), true),
                tool("reads_but_says_it_writes", Map.of(), false),
                tool("says_nothing", Map.of(), null),
                tool("without_row", Map.of(), true));

        assertEquals(List.of(
                "writes_but_says_it_reads: the manifest says WRITE, readOnlyHint is true",
                "reads_but_says_it_writes: the manifest says READ, readOnlyHint is false",
                "says_nothing: the manifest says READ, readOnlyHint is null",
                "without_row: no row of the manifest names it"),
                intentMismatches(tools, rows(
                        row("READ", "reads_well"),
                        row("WRITE", "writes_well"),
                        row("WRITE", "writes_but_says_it_reads"),
                        row("READ", "reads_but_says_it_writes"),
                        row("READ", "says_nothing"))));
    }

    @Test
    void instructionsPassAtTheBoundAndAreRefusedOneCharacterPast() {
        String cited = "kept_tool ";
        String atTheBound = cited + "x".repeat(MorpheusMcpServer.MAX_INSTRUCTIONS_CHARS - cited.length());

        assertEquals(List.of(), instructionProblems(atTheBound, Set.of("kept_tool")));
        assertEquals(List.of("the instructions take " + (MorpheusMcpServer.MAX_INSTRUCTIONS_CHARS + 1)
                        + " characters, more than MAX_INSTRUCTIONS_CHARS = " + MorpheusMcpServer.MAX_INSTRUCTIONS_CHARS),
                instructionProblems(atTheBound + "x", Set.of("kept_tool")));
    }

    @Test
    void instructionsThatNameNoToolOrAToolNoLongerServedAreRefused() {
        assertEquals(List.of("the instructions name no tool"), instructionProblems(" ", Set.of("kept_tool")));
        assertEquals(List.of("the instructions name gone_tool, which is not served"),
                instructionProblems("Call kept_tool, then gone_tool.", Set.of("kept_tool")));
    }

    @Test
    void aDescriptionThatNamesAToolNoLongerServedIsNamed() {
        Map<String, Object> properties = Map.of("id", Map.of("description", "Returned by gone_tool."));

        assertEquals(List.of("one_tool: a description names gone_tool, which is not served"),
                unservedToolsNamedByDescriptions(List.of(tool("one_tool", properties, true))));
    }

    // ---------------------------------------------------------------------------------------------

    private static List<String> undescribedParameters(List<McpSchema.Tool> tools) {
        List<String> problems = new ArrayList<>();
        int parameters = 0;
        for (McpSchema.Tool tool : tools) {
            for (Parameter parameter : parameters(tool)) {
                parameters++;
                if (parameter.description().isBlank()) {
                    problems.add(tool.name() + ": parameter " + parameter.path() + " has no description");
                }
            }
        }
        if (tools.isEmpty()) {
            problems.add("no tool was served: the guard read nothing");
        } else if (parameters == 0) {
            problems.add("no parameter was served: the guard read nothing");
        }
        return problems;
    }

    private static List<String> intentMismatches(List<McpSchema.Tool> tools, List<String[]> rows) {
        if (tools.isEmpty()) {
            return List.of("no tool was served: the guard read nothing");
        }
        Map<String, String> intents = rows.stream().collect(Collectors.toMap(
                columns -> columns[PublicSurfaceManifest.MCP].trim(),
                columns -> columns[PublicSurfaceManifest.INTENT].trim(),
                (first, second) -> first));
        List<String> problems = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            String intent = intents.get(tool.name());
            Boolean readOnly = tool.annotations() == null ? null : tool.annotations().readOnlyHint();
            if (intent == null) {
                problems.add(tool.name() + ": no row of the manifest names it");
            } else if (readOnly == null || !intent.equals(readOnly ? "READ" : "WRITE")) {
                problems.add(tool.name() + ": the manifest says " + intent + ", readOnlyHint is " + readOnly);
            }
        }
        return problems;
    }

    private static List<String> instructionProblems(String instructions, Set<String> served) {
        List<String> problems = new ArrayList<>();
        if (instructions.length() > MorpheusMcpServer.MAX_INSTRUCTIONS_CHARS) {
            problems.add("the instructions take " + instructions.length()
                    + " characters, more than MAX_INSTRUCTIONS_CHARS = " + MorpheusMcpServer.MAX_INSTRUCTIONS_CHARS);
        }
        Set<String> cited = cited(instructions);
        if (cited.isEmpty()) {
            problems.add("the instructions name no tool");
        }
        cited.stream().filter(name -> !served.contains(name))
                .forEach(name -> problems.add("the instructions name " + name + ", which is not served"));
        return problems;
    }

    private static List<String> unservedToolsNamedByDescriptions(List<McpSchema.Tool> tools) {
        if (tools.isEmpty()) {
            return List.of("no tool was served: the guard read nothing");
        }
        Set<String> served = names(tools);
        List<String> problems = new ArrayList<>();
        for (McpSchema.Tool tool : tools) {
            Set<String> cited = cited(tool.description());
            parameters(tool).forEach(parameter -> cited.addAll(cited(parameter.description())));
            cited.stream().filter(name -> !served.contains(name))
                    .forEach(name -> problems.add(tool.name() + ": a description names " + name + ", which is not served"));
        }
        return problems;
    }

    private record Parameter(String path, String description) {
    }

    private static List<Parameter> parameters(McpSchema.Tool tool) {
        List<Parameter> parameters = new ArrayList<>();
        collect(tool.inputSchema(), "", parameters);
        return parameters;
    }

    /** The parameters of a schema and of the objects its arrays and maps hold, in the order of their names. */
    private static void collect(Map<?, ?> schema, String prefix, List<Parameter> parameters) {
        if (schema.get("properties") instanceof Map<?, ?> properties) {
            for (Object name : properties.keySet().stream().sorted(Comparator.comparing(Object::toString)).toList()) {
                Map<?, ?> property = (Map<?, ?>) properties.get(name);
                Object description = property.get("description");
                parameters.add(new Parameter(prefix + name, description == null ? "" : description.toString()));
                collect(property, prefix + name + ".", parameters);
            }
        }
        for (String nested : List.of("items", "additionalProperties")) {
            if (schema.get(nested) instanceof Map<?, ?> held) {
                collect(held, prefix, parameters);
            }
        }
    }

    private static Set<String> cited(String text) {
        return CITED_TOOL.matcher(text).results()
                .map(match -> match.group())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<String> names(List<McpSchema.Tool> tools) {
        return tools.stream().map(McpSchema.Tool::name).collect(Collectors.toUnmodifiableSet());
    }

    private static McpSchema.Tool tool(String name, Map<String, Object> properties, Boolean readOnlyHint) {
        return McpSchema.Tool.builder(name, Map.of("type", "object", "properties", properties))
                .description("A tool of this test.")
                .annotations(McpSchema.ToolAnnotations.builder().readOnlyHint(readOnlyHint).build())
                .build();
    }

    /** Not {@code List.of}: an array argument to it is read as the varargs, not as one element. */
    private static List<String[]> rows(String[]... rows) {
        return Arrays.asList(rows);
    }

    private static String[] row(String intent, String mcp) {
        return new String[] {"capability", intent, "cli", mcp, "http", "notes"};
    }

    private List<McpSchema.Tool> served() {
        return served(McpToolProfile.ALL);
    }

    private List<McpSchema.Tool> served(McpToolProfile profile) {
        List<McpSchema.Tool> tools = MorpheusMcpServer.toolSpecifications(
                        temporaryDirectory.resolve("self-description.db").toAbsolutePath().normalize(),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(), OperationalRecorder.noop(),
                        McpServerTestDefaults.noProviders(), profile)
                .stream()
                .map(McpServerFeatures.SyncToolSpecification::tool)
                .toList();
        assertTrue(tools.size() > 10, () -> "the server served " + tools.size() + " tools: the wiring changed or the read is empty");
        return tools;
    }
}
