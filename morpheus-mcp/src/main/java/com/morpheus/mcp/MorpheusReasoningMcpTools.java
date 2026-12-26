package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.reasoning.ReasoningContracts.Evidence;
import com.morpheus.application.reasoning.ReasoningContracts.EvidenceKind;
import com.morpheus.application.reasoning.ReasoningContracts.Request;
import com.morpheus.application.reasoning.ReasoningContracts;
import com.morpheus.application.reasoning.ReasoningService;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** M27 read-only MCP tools. Adapters are listed and selected explicitly. */
public final class MorpheusReasoningMcpTools implements McpToolFamily {
    static final String LIST_TOOL = "list_reasoning_adapters";
    static final String REASON_TOOL = "reason_with_evidence";

    private final ReasoningService service;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    /** Adapter discovery failures it skips are counted on {@code recorder}, the one its server was handed. */
    public MorpheusReasoningMcpTools(OperationalRecorder recorder) {
        this(ReasoningService.standard(recorder
                .suppressing(SuppressedFailureFamily.ADAPTER_DISCOVERY)));
    }

    public MorpheusReasoningMcpTools(ReasoningService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition(
                        LIST_TOOL,
                        "List optional MORPHEUS reasoning adapters. Listing never activates an adapter or performs network access.",
                        List.of(),
                        List.of(),
                        McpToolIntent.READ,
                        McpToolProfile.ALL),
                new McpToolDefinition(
                        REASON_TOOL,
                        "Produce evidence-backed inferences, heuristics and suggestions without mutating published facts. adapterIds must be explicit; an empty list returns facts only.",
                        List.of(
                                McpToolProperty.nonEmptyText("question",
                                        "What to reason about.", ReasoningContracts.MAX_QUESTION_CHARS),
                                evidenceProperty(),
                                new McpToolProperty("adapterIds",
                                        "Identifiers of the adapters to run, " + ReasoningContracts.MAX_ADAPTERS
                                                + " at most, as list_reasoning_adapters returns them. Absent or empty "
                                                + "runs none and returns the facts only.",
                                        PayloadMap.of(
                                                "type", "array",
                                                "maxItems", ReasoningContracts.MAX_ADAPTERS,
                                                "uniqueItems", true,
                                                "items", PayloadMap.of("type", "string", "minLength", 1, "maxLength", 128))),
                                namedTexts("parameters",
                                        "Settings handed as they are to every selected adapter, by name; the built-in "
                                                + "adapter reads none.",
                                        ReasoningContracts.MAX_PARAMETER_ENTRIES),
                                McpToolProperty.integer("maxClaims",
                                        "Largest number of inferences, heuristics and suggestions returned in all, "
                                                + ReasoningContracts.MAX_CLAIMS + " by default.",
                                        1, ReasoningContracts.MAX_CLAIMS)),
                        List.of("question"),
                        McpToolIntent.READ,
                        McpToolProfile.ALL));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> call(definition.name(), request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult call(String toolName, Map<String, Object> rawArguments) {
        try {
            Map<String, Object> arguments = McpArguments.orEmpty(rawArguments);
            Object result = switch (toolName) {
                case LIST_TOOL -> service.adapters();
                case REASON_TOOL -> service.execute(toRequest(arguments));
                default -> throw new IllegalArgumentException("unknown M27 MCP tool: " + toolName);
            };
            return McpSchema.CallToolResult.builder()
                    .addTextContent(json.toJson(result))
                    .isError(false)
                    .build();
        } catch (IllegalArgumentException | IllegalStateException expected) {
            return McpToolFailure.result(expected);
        }
    }

    /**
     * Arguments outside the published schema are refused by the SDK before dispatch (ADR-0102), so this
     * reader states only what the schema cannot: the shape each accepted argument must have.
     */
    private static Request toRequest(Map<String, Object> arguments) {
        String question = McpArguments.requiredString(arguments, "question");
        List<Evidence> evidence = evidence(arguments.get("evidence"));
        List<String> adapterIds = McpArguments.stringList(arguments, "adapterIds");
        Map<String, String> parameters = McpArguments.stringMap(arguments, "parameters");
        int maxClaims = McpArguments.optionalInt(arguments, "maxClaims", ReasoningContracts.MAX_CLAIMS);
        return new Request(question, evidence, adapterIds, parameters, maxClaims);
    }

    private static List<Evidence> evidence(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> items)) {
            throw new IllegalArgumentException("evidence must be an array");
        }
        List<Evidence> result = new ArrayList<>(items.size());
        for (Object item : items) {
            Map<String, Object> values = McpArguments.nestedObject(item, "evidence");
            result.add(new Evidence(
                    McpArguments.requiredString(values, "id"),
                    evidenceKind(McpArguments.requiredString(values, "kind")),
                    McpArguments.requiredString(values, "subject"),
                    McpArguments.requiredString(values, "statement"),
                    McpArguments.stringMap(values, "provenance")));
        }
        return List.copyOf(result);
    }

    private static EvidenceKind evidenceKind(String raw) {
        try {
            return EvidenceKind.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("invalid evidence kind: " + raw, failure);
        }
    }


    private static McpToolProperty evidenceProperty() {
        List<McpToolProperty> item = List.of(
                McpToolProperty.nonEmptyText("id",
                        "Identifier the caller gives this evidence, unique in the call; a claim cites it.", 128),
                McpToolProperty.oneOf("kind",
                        "What the evidence is. Only a PUBLISHED_FACT, something MORPHEUS published, is returned among the "
                                + "facts.",
                        List.of("PUBLISHED_FACT", "SOURCE_EXCERPT", "POLICY_RESULT", "EXTERNAL_CONTEXT", "OBSERVATION")),
                McpToolProperty.nonEmptyText("subject",
                        "What the evidence is about, such as a requirement identifier.", 512),
                McpToolProperty.nonEmptyText("statement",
                        "What the evidence says.", ReasoningContracts.MAX_STATEMENT_CHARS),
                namedTexts("provenance",
                        "Where the evidence comes from, by name, such as a source path or a snapshotId.",
                        ReasoningContracts.MAX_PROVENANCE_ENTRIES));
        return new McpToolProperty("evidence",
                "Facts and observations the adapters reason on; MORPHEUS adds none of its own, so pass here what its "
                        + "other tools returned.",
                PayloadMap.of(
                        "type", "array",
                        "maxItems", ReasoningContracts.MAX_EVIDENCE,
                        "items", McpToolDefinition.objectSchema(item, List.of("id", "kind", "subject", "statement"))));
    }

    private static McpToolProperty namedTexts(String name, String description, int maxProperties) {
        return new McpToolProperty(name, description, PayloadMap.of(
                "type", "object",
                "maxProperties", maxProperties,
                "additionalProperties", PayloadMap.of("type", "string")));
    }
}
