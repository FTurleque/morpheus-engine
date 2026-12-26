package com.morpheus.mcp;

import com.morpheus.domain.change.lifecycle.ChangeLifecyclePolicy;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.orchestration.ChangeLifecycleObservation;
import com.morpheus.application.orchestration.ChangeOrchestrationStateService;
import com.morpheus.application.orchestration.ChangeTransitionEvaluationService;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeAbandonmentReason;
import com.morpheus.domain.change.lifecycle.ChangeLifecycle;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Additive M14 read-only tools exposing lifecycle facts and transition decisions to orchestrators. */
public final class MorpheusJarvisOrchestrationMcpTools implements McpToolFamily {
    static final String STATE_TOOL = "get_change_orchestration_state";
    static final String TRANSITION_TOOL = "evaluate_change_transition";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusJarvisOrchestrationMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition(
                        STATE_TOOL,
                        "Return the read-only UC-16 orchestration state for one ACTIVE change. Lifecycle is never inferred; supply lifecycleState only when explicitly observed.",
                        List.of(
                                SharedToolProperties.projectId(),
                                SharedToolProperties.changeId(),
                                SharedToolProperties.lifecycleState("lifecycleState",
                                        "State in which the caller observed the change, never a guess; absent reports the "
                                                + "lifecycle as unavailable."),
                                SharedToolProperties.abandonmentReason("abandonmentReason",
                                        "Why the change was abandoned, when known; refused unless lifecycleState is "
                                                + "ABANDONED.")),
                        List.of("projectId", "changeId"),
                        McpToolIntent.READ,
                        McpToolProfile.CORE),
                new McpToolDefinition(
                        TRANSITION_TOOL,
                        "Evaluate one MORPHEUS lifecycle transition without mutating the change, provider, or snapshot.",
                        List.of(
                                SharedToolProperties.projectId(),
                                SharedToolProperties.changeId(),
                                SharedToolProperties.lifecycleState("fromState",
                                        "State the change is in, supplied by the caller: MORPHEUS does not look it up."),
                                SharedToolProperties.abandonmentReason("fromAbandonmentReason",
                                        "Why the change was abandoned; required when fromState is ABANDONED and refused "
                                                + "otherwise."),
                                SharedToolProperties.lifecycleState("targetState", "State the change would enter."),
                                SharedToolProperties.abandonmentReason("abandonmentReason",
                                        "Why the change would be abandoned; only for the targetState ABANDONED, which "
                                                + "needs it."),
                                McpToolProperty.flag("allowBackwardTransitions",
                                        "true permits a return to the previous state, such as PLANNED to DESIGNED; false "
                                                + "by default."),
                                McpToolProperty.flag("allowCompletedReopen",
                                        "true permits COMPLETED to VERIFYING, together with allowBackwardTransitions; "
                                                + "false by default.")),
                        List.of("projectId", "changeId", "fromState", "targetState"),
                        McpToolIntent.READ,
                        McpToolProfile.CORE));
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
            ProjectSpecificationId projectId = ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId"));
            ChangeId changeId = ChangeId.parse(McpArguments.requiredString(arguments, "changeId"));
            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                if (runtime.snapshots().findProject(projectId).isEmpty()) {
                    throw new KnowledgeStoreException("project not found: " + projectId);
                }
                Object result = switch (toolName) {
                    case STATE_TOOL -> new ChangeOrchestrationStateService(
                                    runtime.snapshots(),
                                    runtime.content(),
                                    runtime.requirements(),
                                    runtime.traceability(),
                                    runtime.externalReferences())
                            .active(projectId, changeId, observation(arguments))
                            .orElseThrow(() -> new KnowledgeStoreException(
                                    "project has no ACTIVE snapshot: " + projectId));
                    case TRANSITION_TOOL -> transition(runtime, projectId, changeId, arguments);
                    default -> throw new IllegalArgumentException("unknown M14 MCP tool: " + toolName);
                };
                return McpSchema.CallToolResult.builder()
                        .addTextContent(json.toJson(result))
                        .isError(false)
                        .build();
            }
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private Object transition(
            MorpheusMcpRuntime runtime,
            ProjectSpecificationId projectId,
            ChangeId changeId,
            Map<String, Object> arguments) {
        ChangeLifecycleState from = lifecycleState(McpArguments.requiredString(arguments, "fromState"), "fromState");
        ChangeLifecycleState target = lifecycleState(McpArguments.requiredString(arguments, "targetState"), "targetState");
        Optional<ChangeAbandonmentReason> fromReason = abandonmentReason(McpArguments.optionalString(arguments, "fromAbandonmentReason"), "fromAbandonmentReason");
        Optional<ChangeAbandonmentReason> targetReason = abandonmentReason(McpArguments.optionalString(arguments, "abandonmentReason"), "abandonmentReason");
        ChangeLifecycle source = from == ChangeLifecycleState.ABANDONED
                ? ChangeLifecycle.abandoned(changeId, fromReason.orElseThrow(() ->
                        new IllegalArgumentException("fromAbandonmentReason is required when fromState=ABANDONED")))
                : ChangeLifecycle.of(changeId, from);
        if (from != ChangeLifecycleState.ABANDONED && fromReason.isPresent()) {
            throw new IllegalArgumentException("fromAbandonmentReason is only valid when fromState=ABANDONED");
        }
        ChangeLifecyclePolicy policy = new ChangeLifecyclePolicy(
                McpArguments.optionalBoolean(arguments, "allowBackwardTransitions", false),
                McpArguments.optionalBoolean(arguments, "allowCompletedReopen", false));
        return new ChangeTransitionEvaluationService(
                        runtime.snapshots(),
                        runtime.content(),
                        runtime.requirements(),
                        runtime.traceability())
                .evaluateActive(projectId, source, target, policy, targetReason)
                .orElseThrow(() -> new KnowledgeStoreException(
                        "project has no ACTIVE snapshot: " + projectId));
    }

    private ChangeLifecycleObservation observation(Map<String, Object> arguments) {
        Optional<String> rawState = McpArguments.optionalString(arguments, "lifecycleState");
        Optional<String> rawReason = McpArguments.optionalString(arguments, "abandonmentReason");
        if (rawState.isEmpty()) {
            if (rawReason.isPresent()) {
                throw new IllegalArgumentException("abandonmentReason requires lifecycleState=ABANDONED");
            }
            return ChangeLifecycleObservation.unavailable();
        }
        return ChangeLifecycleObservation.callerSupplied(
                lifecycleState(rawState.orElseThrow(), "lifecycleState"),
                abandonmentReason(rawReason, "abandonmentReason"));
    }

    private ChangeLifecycleState lifecycleState(String value, String name) {
        try {
            return ChangeLifecycleState.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException(name + " is not a valid MORPHEUS lifecycle state: " + value, failure);
        }
    }

    private Optional<ChangeAbandonmentReason> abandonmentReason(Optional<String> value, String name) {
        if (value.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(ChangeAbandonmentReason.valueOf(value.orElseThrow().trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException(name + " is not a valid MORPHEUS abandonment reason: " + value.orElseThrow(), failure);
        }
    }

}
