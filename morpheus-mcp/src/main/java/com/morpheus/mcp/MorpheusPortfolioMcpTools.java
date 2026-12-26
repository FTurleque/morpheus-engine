package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.portfolio.PortfolioPublicViews;
import com.morpheus.application.portfolio.PortfolioQueryService;
import com.morpheus.application.portfolio.PortfolioRegistryService;
import com.morpheus.application.portfolio.PortfolioTraversalDirection;
import com.morpheus.application.portfolio.PortfolioTraversalService;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioFreshnessState;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.morpheus.mcp.SharedToolProperties.names;
import static com.morpheus.mcp.SharedToolProperties.portfolioId;

/** M23 MCP tools for explicit portfolio registry and bounded cross-project intelligence. */
public final class MorpheusPortfolioMcpTools implements McpToolFamily {
    static final String CREATE = "create_portfolio";
    static final String REGISTER_PROJECT = "register_portfolio_project";
    static final String MARK_MISSING = "mark_portfolio_project_missing";
    static final String OBSERVE_FRESHNESS = "observe_portfolio_freshness";
    static final String ADD_REFERENCE = "add_cross_project_reference";
    static final String OVERVIEW = "get_portfolio_overview";
    static final String REFERENCES = "list_portfolio_references";
    static final String TRAVERSE = "traverse_portfolio";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();

    public MorpheusPortfolioMcpTools(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                write(CREATE, "Create a stable MORPHEUS portfolio identity.",
                        List.of(text("name", "Name of the portfolio, 256 characters at most.")),
                        "name"),
                write(REGISTER_PROJECT, "Register or refresh one project membership without deriving identity from paths.",
                        List.of(
                                portfolioId(),
                                text("projectId",
                                        "MORPHEUS project identifier (UUID) of the project to register, returned by "
                                                + "list_projects."),
                                text("name", "Name shown for the project in this portfolio, 256 characters at most."),
                                text("workspace",
                                        "Path of the project's workspace, recorded as an observation; MORPHEUS neither "
                                                + "opens nor checks it here. A new registration without it erases the one "
                                                + "recorded."),
                                text("repository",
                                        "Where the project's repository is, as scheme:value, such as "
                                                + "git:https://example.org/project.git. A new registration without it "
                                                + "erases the one recorded."),
                                text("providers",
                                        "Provider identifiers observed for the project, separated by commas, such as "
                                                + "openspec,structured-markdown. A new registration without it erases the "
                                                + "ones recorded.")),
                        "portfolioId", "projectId", "name"),
                write(MARK_MISSING, "Mark one portfolio project missing without deleting identity or references.",
                        List.of(portfolioId(), member("projectId", "the project")),
                        "portfolioId", "projectId"),
                write(OBSERVE_FRESHNESS, "Record incremental project freshness for one portfolio member.",
                        List.of(
                                portfolioId(),
                                member("projectId", "the project"),
                                text("state", "Freshness observed. One of " + names(PortfolioFreshnessState.values()) + "."),
                                text("revision",
                                        "Source revision the observation was made on, such as a Git commit, 512 characters "
                                                + "at most."),
                                text("explanation", "Why this state was recorded, 1024 characters at most.")),
                        "portfolioId", "projectId", "state"),
                write(ADD_REFERENCE, "Persist one provenance-preserving cross-project reference observation.",
                        List.of(
                                portfolioId(),
                                member("sourceProjectId", "the project the reference starts from"),
                                entityType("sourceType", "sourceId"),
                                entityId("sourceId", "the reference starts from"),
                                member("targetProjectId", "the project the reference points to, different from sourceProjectId"),
                                entityType("targetType", "targetId"),
                                entityId("targetId", "the reference points to"),
                                text("relation",
                                        "Name of the relation from source to target, such as depends-on, 128 characters at "
                                                + "most."),
                                text("providerId",
                                        "Identifier of the provider that observed the reference, such as openspec."),
                                text("sourceLocator",
                                        "Where the reference was observed, as scheme:value, such as "
                                                + "file:openspec/specs/auth/spec.md."),
                                text("evidenceId",
                                        "Evidence identifier (UUID) that supports the reference, as execute_query returns "
                                                + "it for the EVIDENCE entity.")),
                        "portfolioId", "sourceProjectId", "sourceType", "sourceId",
                        "targetProjectId", "targetType", "targetId", "relation", "providerId"),
                read(OVERVIEW, "Return portfolio members, freshness, reference count and explicit conflicts.",
                        List.of(portfolioId()),
                        "portfolioId"),
                read(REFERENCES, "List portfolio-scoped or project-scoped cross-project references.",
                        List.of(
                                portfolioId(),
                                text("projectId",
                                        "Identifier (UUID) of the member whose references are listed, as "
                                                + "get_portfolio_overview returns it; absent lists those of every member."),
                                McpToolProperty.integer("offset",
                                        "Number of references to skip, 0 by default; a page shorter than the limit is the "
                                                + "last one.",
                                        0),
                                SharedToolProperties.limit(100, PortfolioQueryService.MAX_PAGE_SIZE)),
                        "portfolioId"),
                read(TRAVERSE, "Traverse cross-project references with explicit depth/node/link budgets.",
                        List.of(
                                portfolioId(),
                                member("startProjectId", "the project of the starting entity"),
                                entityType("startType", "startId"),
                                entityId("startId", "the traversal starts from"),
                                text("direction",
                                        "References to follow: OUTGOING, INCOMING or BOTH; BOTH by default."),
                                McpToolProperty.integer("maxDepth",
                                        "Number of references followed from the start, 4 by default.",
                                        1, PortfolioTraversalService.MAX_DEPTH),
                                McpToolProperty.integer("maxNodes",
                                        "Number of entities after which the traversal stops and says so, 250 by default.",
                                        1, PortfolioTraversalService.MAX_NODES),
                                McpToolProperty.integer("maxLinks",
                                        "Number of references after which the traversal stops and says so, 1000 by default.",
                                        1, PortfolioTraversalService.MAX_LINKS)),
                        "portfolioId", "startProjectId", "startType", "startId"));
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
                PortfolioStore store = runtime.portfolios();
                PortfolioRegistryService registry = new PortfolioRegistryService(store);
                PortfolioQueryService query = new PortfolioQueryService(store);
                PortfolioTraversalService traversal = new PortfolioTraversalService(store);
                Object result = switch (toolName) {
                    case CREATE -> registry.create(McpArguments.requiredString(arguments, "name"));
                    case REGISTER_PROJECT -> registry.registerProject(
                            portfolio(arguments),
                            ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId")),
                            McpArguments.requiredString(arguments, "name"),
                            McpArguments.optionalString(arguments, "workspace").map(SourceLocator::file),
                            McpArguments.optionalString(arguments, "repository").map(MorpheusPortfolioMcpTools::locator),
                            providers(McpArguments.optionalString(arguments, "providers")));
                    case MARK_MISSING -> registry.markMissing(
                            portfolio(arguments), ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId")));
                    case OBSERVE_FRESHNESS -> registry.observeFreshness(
                            portfolio(arguments),
                            ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "projectId")),
                            PortfolioFreshnessState.valueOf(McpArguments.requiredString(arguments, "state").toUpperCase(Locale.ROOT)),
                            McpArguments.optionalString(arguments, "revision"),
                            McpArguments.optionalString(arguments, "explanation"));
                    case ADD_REFERENCE -> registry.addReference(
                            portfolio(arguments),
                            entity(arguments, "source"),
                            entity(arguments, "target"),
                            McpArguments.requiredString(arguments, "relation"),
                            new ProviderId(McpArguments.requiredString(arguments, "providerId")),
                            McpArguments.optionalString(arguments, "sourceLocator").map(MorpheusPortfolioMcpTools::locator),
                            McpArguments.optionalString(arguments, "evidenceId").map(EvidenceId::parse));
                    case OVERVIEW -> query.overview(portfolio(arguments));
                    case REFERENCES -> McpArguments.optionalString(arguments, "projectId")
                            .map(ProjectSpecificationId::parse)
                            .map(projectId -> query.projectReferences(
                                    portfolio(arguments), projectId,
                                    McpArguments.optionalInt(arguments, "offset", 0, 0, Integer.MAX_VALUE),
                                    McpArguments.optionalInt(arguments, "limit", 100, 1, PortfolioQueryService.MAX_PAGE_SIZE)))
                            .orElseGet(() -> query.references(
                                    portfolio(arguments),
                                    McpArguments.optionalInt(arguments, "offset", 0, 0, Integer.MAX_VALUE),
                                    McpArguments.optionalInt(arguments, "limit", 100, 1, PortfolioQueryService.MAX_PAGE_SIZE)));
                    case TRAVERSE -> traversal.traverse(
                            portfolio(arguments),
                            new PortfolioEntityRef(
                                    ProjectSpecificationId.parse(McpArguments.requiredString(arguments, "startProjectId")),
                                    McpArguments.requiredString(arguments, "startType"),
                                    DomainIdentity.parse(McpArguments.requiredString(arguments, "startId"))),
                            McpArguments.optionalInt(arguments, "maxDepth", 4, 1, PortfolioTraversalService.MAX_DEPTH),
                            McpArguments.optionalInt(arguments, "maxNodes", 250, 1, PortfolioTraversalService.MAX_NODES),
                            McpArguments.optionalInt(arguments, "maxLinks", 1000, 1, PortfolioTraversalService.MAX_LINKS),
                            PortfolioTraversalDirection.valueOf(
                                    McpArguments.optionalString(arguments, "direction").orElse("BOTH").toUpperCase(Locale.ROOT)));
                    default -> throw new IllegalArgumentException("unknown M23 MCP tool: " + toolName);
                };
                return McpSchema.CallToolResult.builder()
                        .addTextContent(json.toJson(PortfolioPublicViews.project(result)))
                        .isError(false)
                        .build();
            }
        } catch (IllegalArgumentException | KnowledgeStoreException expected) {
            return McpToolFailure.result(expected);
        }
    }

    private static PortfolioId portfolio(Map<String, Object> arguments) {
        return PortfolioId.parse(McpArguments.requiredString(arguments, "portfolioId"));
    }

    private static PortfolioEntityRef entity(Map<String, Object> arguments, String prefix) {
        return new PortfolioEntityRef(
                ProjectSpecificationId.parse(McpArguments.requiredString(arguments, prefix + "ProjectId")),
                McpArguments.requiredString(arguments, prefix + "Type"),
                DomainIdentity.parse(McpArguments.requiredString(arguments, prefix + "Id")));
    }

    private static SourceLocator locator(String encoded) {
        int separator = encoded.indexOf(':');
        if (separator <= 0 || separator == encoded.length() - 1) {
            throw new IllegalArgumentException("locator must use scheme:value syntax");
        }
        return new SourceLocator(encoded.substring(0, separator), encoded.substring(separator + 1));
    }

    private static Set<ProviderId> providers(Optional<String> encoded) {
        return encoded.stream()
                .flatMap(value -> java.util.Arrays.stream(value.split(",")))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(ProviderId::new)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static McpToolProperty text(String name, String description) {
        return McpToolProperty.nonEmptyText(name, description);
    }

    private static McpToolProperty member(String name, String project) {
        return text(name,
                "Identifier (UUID) of " + project + "; it must be one of the members get_portfolio_overview returns.");
    }

    private static McpToolProperty entityType(String name, String entityId) {
        return text(name,
                "Type of the entity " + entityId + " names, such as REQUIREMENT, SPECIFICATION or CHANGE; compared "
                        + "exactly, case included.");
    }

    private static McpToolProperty entityId(String name, String role) {
        return text(name,
                "Identifier (UUID) of the entity " + role + ", as find_requirements, list_changes or execute_query "
                        + "returns it.");
    }
}
