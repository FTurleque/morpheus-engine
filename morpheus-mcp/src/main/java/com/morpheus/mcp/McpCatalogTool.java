package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.BusinessContentQueryService;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.SnapshotItemResult;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.store.AbsentChange;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.Map;

/**
 * The frame of the tools {@link MorpheusMcpToolCatalog} defines: the published definition, one runtime per call, the
 * answer in canonical JSON, and a refused argument or an absent entity as a tool failure.
 *
 * <p>A capability class declares the call handler of each of its tools itself, so the handler stays the class's own;
 * the handler hands the call to {@link #answer}, or to {@link #answerOnceRead} when its arguments must be refused
 * before the database is opened.</p>
 */
final class McpCatalogTool {
    private static final CanonicalJsonSerializer JSON = new CanonicalJsonSerializer();
    private static final MorpheusMcpToolCatalog CATALOG = new MorpheusMcpToolCatalog();

    private McpCatalogTool() {
    }

    /** What one tool answers, given the runtime of its call and its arguments. */
    @FunctionalInterface
    interface Answer {
        Object answer(MorpheusMcpRuntime runtime, Map<String, Object> arguments);
    }

    /** What one tool answers once its arguments are read, before any runtime exists. */
    @FunctionalInterface
    interface Reading {
        Answer read(Map<String, Object> arguments);
    }

    static McpSchema.Tool definition(String name) {
        return CATALOG.require(name).toTool();
    }

    /** One call: a text answer, or the refusal of an argument or of an absent entity. */
    static McpSchema.CallToolResult answer(
            Path databasePath, OperationalRecorder recorder, Map<String, Object> arguments, Answer answer) {
        try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
            Object result = answer.answer(runtime, McpArguments.orEmpty(arguments));
            return McpSchema.CallToolResult.builder()
                    .addTextContent(result instanceof String serialized ? serialized : JSON.toJson(result))
                    .isError(false)
                    .build();
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    /** One call whose arguments are read, and refused, before the database is opened. */
    static McpSchema.CallToolResult answerOnceRead(
            Path databasePath, OperationalRecorder recorder, Map<String, Object> arguments, Reading reading) {
        Answer answer;
        try {
            answer = reading.read(McpArguments.orEmpty(arguments));
        } catch (IllegalArgumentException refused) {
            return McpToolFailure.result(refused);
        }
        return answer(databasePath, recorder, arguments, answer);
    }

    static ProjectSpecificationId projectId(Map<String, Object> arguments) {
        return ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId"));
    }

    /** {@code offset} up to one million and {@code limit} up to the catalogue's maximum, as the schemas declare. */
    static PageRequest page(Map<String, Object> arguments) {
        return new PageRequest(
                McpArguments.optionalInt(arguments, "offset", 0, 0, 1_000_000),
                McpArguments.optionalInt(arguments, "limit", MorpheusMcpToolCatalog.DEFAULT_LIMIT, 1, MorpheusMcpToolCatalog.MAX_LIMIT));
    }

    static BusinessContentQueryService business(MorpheusMcpRuntime runtime) {
        return new BusinessContentQueryService(runtime.snapshots(), runtime.content());
    }

    /** The change of the ACTIVE snapshot, refused when the snapshot or the change is absent. */
    static SnapshotItemResult<ChangeProposal> requireChange(
            MorpheusMcpRuntime runtime, ProjectSpecificationId projectId, ChangeId changeId) {
        var result = business(runtime).activeChange(projectId, changeId)
                .orElseThrow(() -> notFound("project has no ACTIVE snapshot: " + projectId));
        if (result.item().isEmpty()) {
            throw changeNotFound(runtime, changeId, result.snapshot().id());
        }
        return result;
    }

    static KnowledgeStoreException changeNotFound(
            MorpheusMcpRuntime runtime, ChangeId changeId, KnowledgeSnapshotId snapshotId) {
        return notFound(AbsentChange.refusal("change not found: " + changeId, runtime.content(), snapshotId));
    }

    static KnowledgeStoreException notFound(String message) {
        return new KnowledgeStoreException(message);
    }

    static String json(Object value) {
        return JSON.toJson(value);
    }
}
