package com.morpheus.mcp;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.query.dsl.PortfolioQueryScope;
import com.morpheus.application.query.dsl.ProjectQueryScope;
import com.morpheus.application.query.dsl.QueryBudgets;
import com.morpheus.application.query.dsl.QueryDefinition;
import com.morpheus.application.query.dsl.QueryDslParser;
import com.morpheus.application.query.dsl.QueryEntityType;
import com.morpheus.application.query.dsl.QueryPublicViews;
import com.morpheus.application.query.dsl.QueryScope;
import com.morpheus.application.query.export.QueryExportFormat;
import com.morpheus.application.query.saved.SavedViewId;
import com.morpheus.application.query.saved.SavedViewStatus;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static com.morpheus.mcp.SharedToolProperties.names;
import static com.morpheus.mcp.SharedToolProperties.scopeId;
import static com.morpheus.mcp.SharedToolProperties.scopeKind;

/** M24 MCP tools; transport schemas delegate all semantics to the shared application query services. */
public final class MorpheusQueryMcpTools implements McpToolFamily {
    static final String EXECUTE_QUERY = "execute_query";
    static final String CREATE_SAVED_VIEW = "create_saved_view";
    static final String LIST_SAVED_VIEWS = "list_saved_views";
    static final String GET_SAVED_VIEW = "get_saved_view";
    static final String LIST_SAVED_VIEW_VERSIONS = "list_saved_view_versions";
    static final String UPDATE_SAVED_VIEW = "update_saved_view";
    static final String ARCHIVE_SAVED_VIEW = "archive_saved_view";
    static final String EXECUTE_SAVED_VIEW = "execute_saved_view";
    static final String EXPORT_QUERY = "export_query";
    static final String EXPORT_SAVED_VIEW = "export_saved_view";

    static final int QUERY_DEFAULT_LIMIT = 100;

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final QueryDslParser parser = new QueryDslParser();
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusQueryMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                read(EXECUTE_QUERY, "Execute one bounded provider-neutral MORPHEUS query.",
                        List.of(scopeKind(), scopeId(), entity(), filter(), sort(), fields(), offset(), limit()),
                        "scopeKind", "scopeId", "entity"),
                write(CREATE_SAVED_VIEW, "Persist a versioned query definition, never materialized results.",
                        List.of(name(), scopeKind(), scopeId(), entity(), filter(), sort(), fields(), offset(), limit()),
                        "name", "scopeKind", "scopeId", "entity"),
                read(LIST_SAVED_VIEWS, "List active saved views for one explicit project or portfolio scope.",
                        List.of(scopeKind(), scopeId()),
                        "scopeKind", "scopeId"),
                read(GET_SAVED_VIEW, "Read one saved view by stable identity.", List.of(savedViewId()), "id"),
                read(LIST_SAVED_VIEW_VERSIONS, "List immutable saved-view revisions in ascending order, one page at a time (offset, limit; default 50, maximum 100).",
                        List.of(savedViewId(), PageArguments.offset(), PageArguments.limit()),
                        "id"),
                write(UPDATE_SAVED_VIEW, "CAS-update one saved-view definition using expectedRevision.",
                        List.of(savedViewId(), expectedRevision(), name(), entity(), filter(), sort(), fields(), offset(), limit()),
                        "id", "expectedRevision", "name", "entity"),
                write(ARCHIVE_SAVED_VIEW, "CAS-archive one saved view without deleting revision history.",
                        List.of(savedViewId(), expectedRevision()),
                        "id", "expectedRevision"),
                read(EXECUTE_SAVED_VIEW, "Execute the current stored query definition of one active saved view.",
                        List.of(savedViewId()),
                        "id"),
                read(EXPORT_QUERY, "Export the complete bounded query view as canonical JSON, CSV or Markdown. An export is always complete"
                        + " (at most " + QueryBudgets.MAX_EXPORT_ROWS + " rows, refused above): it takes no offset or limit."
                        + " Over MCP a response past 1 MiB is refused (MCP_RESPONSE_TOO_LARGE) and this export cannot be paged: read the"
                        + " rows with execute_query, page by page, or export with the CLI (export query) or HTTP (POST /api/v1/exports).",
                        List.of(scopeKind(), scopeId(), entity(), filter(), sort(), fields(), formatProperty()),
                        "scopeKind", "scopeId", "entity", "format"),
                read(EXPORT_SAVED_VIEW, "Export one active saved view as canonical JSON, CSV or Markdown. The export is always complete: it"
                        + " ignores the page stored with the view.",
                        List.of(savedViewId(), formatProperty()),
                        "id", "format"));
    }

    @Override
    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return definitions().stream().map(this::tool).toList();
    }

    private static McpToolDefinition read(
            String name, String description, List<McpToolProperty> properties, String... required) {
        return new McpToolDefinition(
                name, description, properties, List.of(required), McpToolIntent.READ, McpToolProfile.ALL);
    }

    private static McpToolDefinition write(
            String name, String description, List<McpToolProperty> properties, String... required) {
        return new McpToolDefinition(
                name, description, properties, List.of(required), McpToolIntent.WRITE, McpToolProfile.ALL);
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
            try (MorpheusMcpRuntime runtime = new MorpheusMcpRuntime(databasePath, recorder)) {
                Object result = switch (toolName) {
                    case EXECUTE_QUERY -> QueryPublicViews.result(runtime.queries().execute(query(arguments, scope(arguments))));
                    case CREATE_SAVED_VIEW -> QueryPublicViews.savedView(runtime.views().create(
                            McpArguments.requiredString(arguments, "name"), query(arguments, scope(arguments))));
                    case LIST_SAVED_VIEWS -> QueryPublicViews.savedViews(runtime.views().list(scope(arguments)));
                    case GET_SAVED_VIEW -> QueryPublicViews.savedView(runtime.views().get(id(arguments)));
                    case LIST_SAVED_VIEW_VERSIONS -> PageArguments.slice(
                            arguments, () -> runtime.views().versions(id(arguments)), QueryPublicViews::savedVersion);
                    case UPDATE_SAVED_VIEW -> {
                        SavedViewId id = id(arguments);
                        var current = runtime.views().get(id);
                        yield QueryPublicViews.savedView(runtime.views().update(
                                id,
                                McpArguments.requiredInteger(arguments, "expectedRevision", 1, Long.MAX_VALUE),
                                McpArguments.requiredString(arguments, "name"),
                                query(arguments, current.query().scope())));
                    }
                    case ARCHIVE_SAVED_VIEW -> QueryPublicViews.savedView(runtime.views().archive(
                            id(arguments), McpArguments.requiredInteger(arguments, "expectedRevision", 1, Long.MAX_VALUE)));
                    case EXECUTE_SAVED_VIEW -> QueryPublicViews.result(runtime.views().execute(id(arguments)));
                    case EXPORT_QUERY -> runtime.exports().export(
                            query(arguments, scope(arguments), 0, QUERY_DEFAULT_LIMIT), format(arguments)).content();
                    case EXPORT_SAVED_VIEW -> {
                        var view = runtime.views().get(id(arguments));
                        if (view.status() != SavedViewStatus.ACTIVE) {
                            throw new IllegalStateException("saved view is archived: " + view.id());
                        }
                        yield runtime.exports().export(view.query(), format(arguments)).content();
                    }
                    default -> throw new IllegalArgumentException("unknown M24 MCP tool: " + toolName);
                };
                String output = result instanceof String text ? text : json.toJson(result);
                return McpSchema.CallToolResult.builder()
                        .addTextContent(output)
                        .isError(false)
                        .build();
            }
        } catch (IllegalArgumentException | IllegalStateException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private QueryDefinition query(Map<String, Object> arguments, QueryScope scope) {
        return query(
                arguments,
                scope,
                McpArguments.optionalInt(arguments, "offset", 0, 0, Integer.MAX_VALUE),
                McpArguments.optionalInt(arguments, "limit", QUERY_DEFAULT_LIMIT, 1, QueryBudgets.MAX_PAGE_SIZE));
    }

    /** The page is the caller's for a query and irrelevant to an export, which is always complete. */
    private QueryDefinition query(Map<String, Object> arguments, QueryScope scope, int offset, int limit) {
        return parser.parse(
                scope,
                McpArguments.requiredString(arguments, "entity"),
                McpArguments.optionalString(arguments, "filter").orElse(null),
                McpArguments.optionalString(arguments, "sort").orElse(null),
                McpArguments.optionalString(arguments, "fields").orElse(null),
                offset,
                limit);
    }

    private QueryScope scope(Map<String, Object> arguments) {
        String kind = McpArguments.requiredString(arguments, "scopeKind").toUpperCase(Locale.ROOT);
        String id = McpArguments.requiredString(arguments, "scopeId");
        return switch (kind) {
            case "PROJECT" -> new ProjectQueryScope(ProjectSpecificationId.parse(id));
            case "PORTFOLIO" -> new PortfolioQueryScope(PortfolioId.parse(id));
            default -> throw new IllegalArgumentException("scopeKind must be PROJECT or PORTFOLIO");
        };
    }

    private SavedViewId id(Map<String, Object> arguments) {
        return SavedViewId.parse(McpArguments.requiredString(arguments, "id"));
    }

    private QueryExportFormat format(Map<String, Object> arguments) {
        try {
            return QueryExportFormat.valueOf(McpArguments.requiredString(arguments, "format").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("format must be JSON, CSV or MARKDOWN");
        }
    }

    private static McpToolProperty savedViewId() {
        return McpToolProperty.nonEmptyText("id",
                "Saved view identifier (UUID) returned by list_saved_views or create_saved_view.");
    }

    private static McpToolProperty expectedRevision() {
        return McpToolProperty.integer("expectedRevision",
                "Current revision of the view, as get_saved_view returns it; another value is refused as stale.", 1);
    }

    private static McpToolProperty name() {
        return McpToolProperty.nonEmptyText("name", "Name of the saved view.", QueryBudgets.MAX_SAVED_VIEW_NAME);
    }

    private static McpToolProperty entity() {
        return McpToolProperty.nonEmptyText("entity",
                "What the query returns. One of " + names(QueryEntityType.values())
                        + "; the last two only in a PORTFOLIO scope.");
    }

    private static McpToolProperty filter() {
        return new McpToolProperty("filter",
                "Condition on fields: `field OPERATOR value` with EQ, NEQ, CONTAINS, STARTS_WITH, ENDS_WITH, "
                        + "IN [a, b] or EXISTS (no value), combined by and(...), or(...) and not(...). Quote a value that "
                        + "holds spaces, as in and(title CONTAINS \"session expiry\", key EXISTS). CONTAINS, STARTS_WITH "
                        + "and ENDS_WITH apply to text fields only. Absent keeps every entity.",
                PayloadMap.of("type", "string", "maxLength", QueryBudgets.MAX_ENCODED_EXPRESSION_BYTES));
    }

    private static McpToolProperty sort() {
        return McpToolProperty.nonEmptyText("sort",
                "Order of the rows: field:asc or field:desc, separated by commas, " + QueryBudgets.MAX_SORT_FIELDS
                        + " fields at most.");
    }

    private static McpToolProperty fields() {
        return McpToolProperty.nonEmptyText("fields",
                "Names of the fields to return, separated by commas, " + QueryBudgets.MAX_PROJECTION_FIELDS
                        + " at most. Absent returns every field of the entity, which shows the names that filter, sort "
                        + "and fields accept.");
    }

    private static McpToolProperty offset() {
        return SharedToolProperties.offset();
    }

    private static McpToolProperty limit() {
        return SharedToolProperties.limit(QUERY_DEFAULT_LIMIT, QueryBudgets.MAX_PAGE_SIZE);
    }

    private static McpToolProperty formatProperty() {
        return McpToolProperty.oneOf("format", "Format of the exported text.", List.of("JSON", "CSV", "MARKDOWN"));
    }
}
