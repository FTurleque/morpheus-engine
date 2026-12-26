package com.morpheus.mcp;

import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationCommand;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationPolicy;
import com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationResultView;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityResolver;
import com.morpheus.application.lifecycle.mutation.ControlledChangeLifecycleMutationService;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.orchestration.ChangeTransitionEvaluationService;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.lifecycle.ChangeAbandonmentReason;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleIdempotencyKey;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleMutationId;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleRevision;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * M17 write tool, intentionally separate from the M14-M16 read-only orchestration tools.
 *
 * <p>The mutation service returns its refusals instead of throwing them, so {@code isError} is decided from the
 * result state ({@link com.morpheus.application.lifecycle.mutation.ChangeLifecycleMutationResultState#successful()}),
 * not from an exception. The body is the same JSON either way: the flag adds a fact, it removes none.</p>
 */
public final class MorpheusControlledLifecycleMcpTools implements McpToolFamily {
    static final String APPLY_TOOL = "apply_change_lifecycle_transition";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final ChangeWriteCapabilityResolver writeCapability;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusControlledLifecycleMcpTools(Path databasePath, OperationalRecorder recorder, ChangeWriteCapabilityResolver writeCapability) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.writeCapability = Objects.requireNonNull(writeCapability, "writeCapability");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(new McpToolDefinition(
                APPLY_TOOL,
                "Apply one controlled MORPHEUS lifecycle transition. This is a side-effecting M17 operation requiring WRITE_CHANGE capability, expectedRevision, idempotencyKey and explicit confirmation.",
                List.of(
                        SharedToolProperties.projectId(),
                        SharedToolProperties.changeId(),
                        SharedToolProperties.lifecycleState("targetState",
                                "State to put the change in, from the one MORPHEUS recorded (DRAFT before the first "
                                        + "transition); evaluate_change_transition tells whether it is allowed."),
                        SharedToolProperties.abandonmentReason("abandonmentReason",
                                "Why the change is abandoned; required for the targetState ABANDONED and refused for any "
                                        + "other."),
                        McpToolProperty.integer("expectedRevision",
                                "Lifecycle revision the change is at: 0 before its first transition, then the one the "
                                        + "last applied transition returned. Another value is refused as CONFLICT, which "
                                        + "names the current one.",
                                0),
                        McpToolProperty.nonEmptyText("idempotencyKey",
                                "Key the caller chooses for this transition, 200 characters at most. Repeating the call "
                                        + "with the same key and arguments returns ALREADY_APPLIED and applies nothing."),
                        McpToolProperty.nonEmptyText("mutationId",
                                "Identifier (UUIDv7) the caller gives this transition; absent, MORPHEUS generates one."),
                        McpToolProperty.nonEmptyText("actor", "Who asks for the transition, kept in its audit record."),
                        McpToolProperty.flag("confirmed",
                                "true only once the user has confirmed this transition; false is answered "
                                        + "REQUIRES_CONFIRMATION and applies nothing.")),
                List.of("projectId", "changeId", "idempotencyKey", "expectedRevision", "targetState", "actor", "confirmed"),
                McpToolIntent.WRITE,
                McpToolProfile.ALL));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(definition.toTool())
                .callHandler((exchange, request) -> call(request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult call(Map<String, Object> rawArguments) {
        try {
            Map<String, Object> arguments = McpArguments.orEmpty(rawArguments);
            ProjectSpecificationId projectId = ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId"));
            ChangeId changeId = ChangeId.parse(McpArguments.requiredString(arguments, "changeId"));
            ChangeLifecycleState targetState = lifecycleState(McpArguments.requiredString(arguments, "targetState"));
            long expectedRevision = McpArguments.requiredInteger(arguments, "expectedRevision");
            if (expectedRevision < 0) {
                throw new IllegalArgumentException("expectedRevision must be non-negative");
            }
            ChangeLifecycleMutationId mutationId = McpArguments.optionalString(arguments, "mutationId")
                    .map(ChangeLifecycleMutationId::parse)
                    .orElseGet(ChangeLifecycleMutationId::generate);
            ChangeLifecycleIdempotencyKey idempotencyKey =
                    new ChangeLifecycleIdempotencyKey(McpArguments.requiredString(arguments, "idempotencyKey"));
            String actor = McpArguments.requiredString(arguments, "actor");
            boolean confirmed = McpArguments.requiredBoolean(arguments, "confirmed");
            Optional<ChangeAbandonmentReason> abandonmentReason = abandonmentReason(
                    McpArguments.optionalString(arguments, "abandonmentReason"));

            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                if (runtime.snapshots().findProject(projectId).isEmpty()) {
                    throw new KnowledgeStoreException("project not found: " + projectId);
                }
                var service = new ControlledChangeLifecycleMutationService(
                        new ChangeTransitionEvaluationService(
                                runtime.snapshots(),
                                runtime.content(),
                                runtime.requirements(),
                                runtime.traceability()),
                        runtime.lifecycleMutations(),
                        writeCapability);
                var result = service.apply(
                        new ChangeLifecycleMutationCommand(
                                mutationId,
                                idempotencyKey,
                                projectId,
                                changeId,
                                new ChangeLifecycleRevision(expectedRevision),
                                targetState,
                                abandonmentReason,
                                confirmed,
                                actor,
                                Instant.now()),
                        ChangeLifecycleMutationPolicy.strict());
                String body = json.toJson(ChangeLifecycleMutationResultView.from(result));
                return result.state().successful()
                        ? McpSchema.CallToolResult.builder().addTextContent(body).isError(false).build()
                        : McpToolFailure.refusal(body);
            }
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private ChangeLifecycleState lifecycleState(String value) {
        try {
            return ChangeLifecycleState.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("targetState is not a valid MORPHEUS lifecycle state: " + value, failure);
        }
    }

    private Optional<ChangeAbandonmentReason> abandonmentReason(Optional<String> value) {
        if (value.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(ChangeAbandonmentReason.valueOf(value.orElseThrow().trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("abandonmentReason is invalid: " + value.orElseThrow(), failure);
        }
    }

}
