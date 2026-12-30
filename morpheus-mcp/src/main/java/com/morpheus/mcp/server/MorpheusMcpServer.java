package com.morpheus.mcp.server;

import com.morpheus.application.context.DisabledTechnicalContextProvider;
import com.morpheus.application.context.TechnicalContextProvider;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityObservation;
import com.morpheus.application.lifecycle.mutation.ChangeWriteCapabilityResolver;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.product.ProductMetadata;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.mcp.McpToolDefinition;
import com.morpheus.mcp.McpToolFamily;
import com.morpheus.mcp.McpToolProfile;
import com.morpheus.mcp.MorpheusAcceptanceCriteriaMcpTools;
import com.morpheus.mcp.MorpheusAugmentedContextMcpTools;
import com.morpheus.mcp.MorpheusChangeAnalysisMcpTools;
import com.morpheus.mcp.MorpheusChangeMcpTools;
import com.morpheus.mcp.MorpheusCompositionMcpTools;
import com.morpheus.mcp.MorpheusControlledLifecycleMcpTools;
import com.morpheus.mcp.MorpheusExternalReferenceMcpTools;
import com.morpheus.mcp.MorpheusJarvisOrchestrationMcpTools;
import com.morpheus.mcp.MorpheusMcpRuntime;
import com.morpheus.mcp.MorpheusMcpToolCatalog;
import com.morpheus.mcp.MorpheusPolicyMcpManagementTools;
import com.morpheus.mcp.MorpheusPolicyMcpTools;
import com.morpheus.mcp.MorpheusPortfolioMcpTools;
import com.morpheus.mcp.MorpheusProductMcpTools;
import com.morpheus.mcp.MorpheusProjectMcpTools;
import com.morpheus.mcp.MorpheusQualityMcpTools;
import com.morpheus.mcp.MorpheusQueryMcpTools;
import com.morpheus.mcp.MorpheusReasoningMcpTools;
import com.morpheus.mcp.MorpheusRequirementMcpTools;
import com.morpheus.mcp.MorpheusSpecificationMcpTools;
import com.morpheus.mcp.MorpheusSyncStatusMcpTools;
import com.morpheus.transport.mcp.BoundedStdioServerTransportProvider;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/** Native STDIO MCP adapter. Stdout is owned exclusively by the MCP transport. */
public final class MorpheusMcpServer {
    public static final String SERVER_NAME = "morpheus";
    public static final String SERVER_VERSION = ProductMetadata.version();
    /** The peer closed stdin: the session ended the way the protocol says it ends. */
    public static final int EXIT_END_OF_INPUT = 0;
    /**
     * The transport failed the session closed, or the wait was interrupted before end of input. Converges with
     * {@code CliExitCode.IO_ERROR} without depending on the CLI, which depends on this module; the equality is
     * pinned by a test in morpheus-architecture-tests (ADR-0106).
     */
    public static final int EXIT_TRANSPORT_FAILURE = 5;
    /**
     * What a client should do when a response overflows the MCP frame. The transport knows no catalog, so this layer
     * says it. Generic on purpose: the tool that overflowed is not known here either, only that paginated read tools
     * share one pair of parameters.
     */
    public static final String OVERSIZED_RESPONSE_GUIDANCE =
            "paginated read tools accept offset and limit: retry with a smaller limit, then page with offset";

    /** Clients put the instructions in the context of every session, so their length is bounded. */
    public static final int MAX_INSTRUCTIONS_CHARS = 2_000;
    /** The tool profiles a launch may ask for, by their names on the command line. */
    public static final List<String> TOOL_PROFILES = McpToolProfile.launchNames();
    /** What a launch that asks for no profile serves: every tool, so that no configured client loses one. */
    public static final String DEFAULT_TOOL_PROFILE = McpToolProfile.ALL.launchName();

    private static final String READING_INSTRUCTIONS = """
            MORPHEUS answers questions about the specifications of a software project: requirements, changes, \
            constraints, decisions, acceptance criteria and the links between them. Use it to learn what the software \
            must do and why, not to read its source code.

            Getting a projectId: start with list_projects. It returns the identifier (UUID) most tools take, with the \
            workspace of each project. A project not listed is not registered; no tool registers one: ask the user to \
            run `morpheus projects add --workspace <directory>`. Never guess an identifier: take it from a previous \
            answer or from the user.

            Reading: continue with get_current_specification, find_requirements or list_changes, then follow the \
            identifiers they return. Reads describe the ACTIVE snapshot, the last one published by a \
            synchronization, not the files as they are now. get_sync_status tells how fresh it is; when it is not \
            FRESH, or when the specification files changed, sync_project reads the registered workspace again \
            and publishes a new snapshot. It refuses a project composed of several providers: do not retry, ask the \
            user to run `morpheus composition sync --project <projectId>`. A list is a page: use offset and limit, and \
            read on while hasMore is true. UNKNOWN means missing information, neither a pass nor a failure.

            """;
    private static final String CORE_INSTRUCTIONS = """
            Writing: sync_project is the only tool here that writes (its readOnlyHint is false). It writes to the \
            MORPHEUS database only and may be called whenever the data is out of date, except for a composed project. \
            evaluate_change_transition tells whether a transition is allowed; it applies nothing.

            Profile: this server serves the short catalogue, core. Portfolios, structured queries and exports, saved \
            views, policy packs and their evaluation, reasoning and applying a transition are not in it: the user gets \
            them by launching it with `--tools all`.""";
    private static final String ALL_INSTRUCTIONS = """
            Writing: some tools write; their readOnlyHint is false. sync_project writes to the MORPHEUS database only \
            and may be called whenever the data is out of date, except for a composed project. Call another one, such \
            as those that create a portfolio, a saved view or a policy pack, only when the user asked for it. \
            apply_change_lifecycle_transition also needs the user's explicit confirmation and the expected revision; \
            evaluate_change_transition tells whether a transition is allowed without applying it.

            Profile: this server serves every tool, all; `--tools core` serves a shorter catalogue.""";

    private MorpheusMcpServer() {
    }

    /**
     * What a client that knows neither the CLI nor the documentation needs before its first call. A tool is named only
     * if {@code profile} serves it, and the profile served is named with the option that serves the other.
     */
    public static String instructions(McpToolProfile profile) {
        return READING_INSTRUCTIONS + switch (profile) {
            case CORE -> CORE_INSTRUCTIONS;
            case ALL -> ALL_INSTRUCTIONS;
        };
    }

    public static McpSyncServer build(Path databasePath) {
        return build(databasePath, new ExternalReferenceResolverRegistry(List.of()), disabledNexus(), deniedWrites());
    }

    public static McpSyncServer build(Path databasePath, ExternalReferenceResolverRegistry resolverRegistry) {
        return build(databasePath, resolverRegistry, disabledNexus(), deniedWrites());
    }

    public static McpSyncServer build(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider) {
        return build(databasePath, resolverRegistry, technicalContextProvider, deniedWrites());
    }

    /**
     * A server built without a recorder counts nowhere, and one built without a provider catalog synchronizes no
     * project: only the launcher, which hands the recorder of the process and the providers it packages to
     * {@link #run(Path, ExternalReferenceResolverRegistry, TechnicalContextProvider, ChangeWriteCapabilityResolver,
     * OperationalRecorder, PublishableProviderCatalog, String)}, has them.
     */
    @SuppressWarnings("java:S106") // System.out is the actual MCP wire-protocol stream, not a log write.
    public static McpSyncServer build(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver) {
        return build(
                databasePath,
                resolverRegistry,
                technicalContextProvider,
                writeCapabilityResolver,
                OperationalRecorder.noop(),
                PublishableProviderCatalog.none(),
                McpToolProfile.ALL,
                transport(System.in, System.out));
    }

    public static McpSyncServer build(Path databasePath, InputStream inputStream, OutputStream outputStream) {
        Objects.requireNonNull(inputStream, "inputStream");
        Objects.requireNonNull(outputStream, "outputStream");
        return build(
                databasePath,
                new ExternalReferenceResolverRegistry(List.of()),
                disabledNexus(),
                deniedWrites(),
                OperationalRecorder.noop(),
                PublishableProviderCatalog.none(),
                McpToolProfile.ALL,
                transport(inputStream, outputStream));
    }

    private static BoundedStdioServerTransportProvider transport(InputStream inputStream, OutputStream outputStream) {
        return new BoundedStdioServerTransportProvider(
                McpJsonDefaults.getMapper(),
                inputStream,
                outputStream,
                BoundedStdioServerTransportProvider.DEFAULT_MAX_FRAME_BYTES,
                BoundedStdioServerTransportProvider.DEFAULT_MAX_PENDING_MESSAGES,
                OVERSIZED_RESPONSE_GUIDANCE);
    }

    private static McpSyncServer build(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            OperationalRecorder recorder,
            PublishableProviderCatalog providers,
            McpToolProfile profile,
            BoundedStdioServerTransportProvider transport) {
        Objects.requireNonNull(databasePath, "databasePath");
        Objects.requireNonNull(recorder, "recorder");
        Objects.requireNonNull(resolverRegistry, "resolverRegistry");
        Objects.requireNonNull(technicalContextProvider, "technicalContextProvider");
        Objects.requireNonNull(writeCapabilityResolver, "writeCapabilityResolver");
        Objects.requireNonNull(providers, "providers");
        Objects.requireNonNull(transport, "transport");
        MorpheusMcpRuntime.recoverInterruptedPublications(databasePath, recorder);
        List<McpServerFeatures.SyncToolSpecification> tools = toolSpecifications(
                databasePath, resolverRegistry, technicalContextProvider, writeCapabilityResolver, recorder, providers,
                profile);

        return McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .instructions(instructions(profile))
                .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
                .validateToolInputs(true)
                .tools(tools)
                .build();
    }

    /**
     * Every tool of the complete wiring, assembled once so a contract test can hold the same list the transport
     * does. A tool class wired into the server but absent from the failure contract would otherwise be invisible to
     * the tests that exist to catch exactly that.
     */
    public static List<McpServerFeatures.SyncToolSpecification> toolSpecifications(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            OperationalRecorder recorder,
            PublishableProviderCatalog providers) {
        return toolSpecifications(databasePath, resolverRegistry, technicalContextProvider, writeCapabilityResolver,
                recorder, providers, McpToolProfile.ALL);
    }

    /** The tools of the complete wiring that {@code profile} serves; the others are not registered at all. */
    public static List<McpServerFeatures.SyncToolSpecification> toolSpecifications(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            OperationalRecorder recorder,
            PublishableProviderCatalog providers,
            McpToolProfile profile) {
        List<McpToolFamily> families = List.of(
                new MorpheusProjectMcpTools(databasePath, recorder, providers),
                new MorpheusQualityMcpTools(databasePath, recorder),
                new MorpheusChangeAnalysisMcpTools(databasePath, recorder, providers),
                new MorpheusProductMcpTools(),
                new MorpheusPortfolioMcpTools(databasePath, recorder),
                new MorpheusQueryMcpTools(databasePath, recorder),
                new MorpheusPolicyMcpTools(databasePath, recorder),
                new MorpheusPolicyMcpManagementTools(databasePath, recorder),
                new MorpheusReasoningMcpTools(recorder),
                new MorpheusExternalReferenceMcpTools(databasePath, recorder, resolverRegistry),
                new MorpheusAugmentedContextMcpTools(databasePath, recorder, technicalContextProvider),
                new MorpheusJarvisOrchestrationMcpTools(databasePath, recorder),
                new MorpheusCompositionMcpTools(databasePath, recorder),
                new MorpheusControlledLifecycleMcpTools(databasePath, recorder, writeCapabilityResolver));
        List<McpServerFeatures.SyncToolSpecification> tools =
                new ArrayList<>(catalogueTools(databasePath, recorder, profile));
        families.forEach(family -> tools.addAll(family.specifications(profile)));
        return List.copyOf(tools);
    }

    /** The catalogue tools the capability classes serve, by name; a name served twice stops the server from being built. */
    static Map<String, McpServerFeatures.SyncToolSpecification> byName(
            List<McpServerFeatures.SyncToolSpecification> specifications) {
        Map<String, McpServerFeatures.SyncToolSpecification> byName = new LinkedHashMap<>();
        for (McpServerFeatures.SyncToolSpecification specification : specifications) {
            if (byName.putIfAbsent(specification.tool().name(), specification) != null) {
                throw new IllegalStateException(
                        "catalogue tool served by two capability classes: " + specification.tool().name());
            }
        }
        return byName;
    }

    /**
     * The tools {@link MorpheusMcpToolCatalog} defines and {@code profile} serves, in the order of the catalogue, each
     * served by its capability class. A definition no class serves, and a tool served under a name the catalogue does
     * not define, stop the server from being built, whatever the profile.
     */
    private static List<McpServerFeatures.SyncToolSpecification> catalogueTools(
            Path databasePath, OperationalRecorder recorder, McpToolProfile profile) {
        Map<String, McpServerFeatures.SyncToolSpecification> served = byName(Stream.of(
                        new MorpheusSpecificationMcpTools(databasePath, recorder).specifications(),
                        new MorpheusRequirementMcpTools(databasePath, recorder).specifications(),
                        new MorpheusChangeMcpTools(databasePath, recorder).specifications(),
                        new MorpheusAcceptanceCriteriaMcpTools(databasePath, recorder).specifications(),
                        new MorpheusSyncStatusMcpTools(databasePath, recorder).specifications())
                .flatMap(List::stream)
                .toList());
        List<McpServerFeatures.SyncToolSpecification> tools = new ArrayList<>();
        for (McpToolDefinition definition : new MorpheusMcpToolCatalog().tools()) {
            McpServerFeatures.SyncToolSpecification tool = served.remove(definition.name());
            if (tool == null) {
                throw new IllegalStateException("catalogue tool served by no capability class: " + definition.name());
            }
            if (profile.serves(definition.profile())) {
                tools.add(tool);
            }
        }
        if (!served.isEmpty()) {
            throw new IllegalStateException("tools served as catalogue tools but absent from the catalogue: "
                    + served.keySet());
        }
        return tools;
    }

    public static int run(Path databasePath) {
        return run(databasePath, new ExternalReferenceResolverRegistry(List.of()), disabledNexus(), deniedWrites());
    }

    public static int run(Path databasePath, ExternalReferenceResolverRegistry resolverRegistry) {
        return run(databasePath, resolverRegistry, disabledNexus(), deniedWrites());
    }

    public static int run(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider) {
        return run(databasePath, resolverRegistry, technicalContextProvider, deniedWrites());
    }

    public static int run(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver) {
        return run(databasePath, resolverRegistry, technicalContextProvider, writeCapabilityResolver,
                OperationalRecorder.noop(), PublishableProviderCatalog.none(), DEFAULT_TOOL_PROFILE);
    }

    /**
     * Serves STDIO until end of input; every tool call counts what it puts on the database on {@code recorder}, and a
     * project is synchronized through the providers of {@code providers}, which the launcher packages.
     *
     * @param toolProfile one of {@link #TOOL_PROFILES}; another name is refused before anything is read or written
     */
    @SuppressWarnings("java:S106") // System.out is the actual MCP wire-protocol stream, not a log write.
    public static int run(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            OperationalRecorder recorder,
            PublishableProviderCatalog providers,
            String toolProfile) {
        McpToolProfile profile = McpToolProfile.named(toolProfile);
        return serve(
                databasePath,
                resolverRegistry,
                technicalContextProvider,
                writeCapabilityResolver,
                recorder,
                providers,
                profile,
                transport(System.in, System.out));
    }

    public static int run(Path databasePath, InputStream inputStream, OutputStream outputStream) {
        return run(databasePath, McpToolProfile.ALL, inputStream, outputStream);
    }

    static int run(Path databasePath, McpToolProfile profile, InputStream inputStream, OutputStream outputStream) {
        Objects.requireNonNull(inputStream, "inputStream");
        Objects.requireNonNull(outputStream, "outputStream");
        return serve(
                databasePath,
                new ExternalReferenceResolverRegistry(List.of()),
                disabledNexus(),
                deniedWrites(),
                OperationalRecorder.noop(),
                PublishableProviderCatalog.none(),
                profile,
                transport(inputStream, outputStream));
    }

    private static int serve(
            Path databasePath,
            ExternalReferenceResolverRegistry resolverRegistry,
            TechnicalContextProvider technicalContextProvider,
            ChangeWriteCapabilityResolver writeCapabilityResolver,
            OperationalRecorder recorder,
            PublishableProviderCatalog providers,
            McpToolProfile profile,
            BoundedStdioServerTransportProvider transport) {
        McpSyncServer server = build(
                databasePath,
                resolverRegistry,
                technicalContextProvider,
                writeCapabilityResolver,
                recorder,
                providers,
                profile,
                transport);
        try {
            transport.awaitTermination();
            return transport.terminatedInFailure() ? EXIT_TRANSPORT_FAILURE : EXIT_END_OF_INPUT;
        } catch (InterruptedException interrupted) {
            // The server never reached the end of its input stream, so this is not the clean exit EOF reports.
            Thread.currentThread().interrupt();
            return EXIT_TRANSPORT_FAILURE;
        } finally {
            server.close();
        }
    }

    private static TechnicalContextProvider disabledNexus() {
        return new DisabledTechnicalContextProvider("NEXUS", "NEXUS integration is not configured");
    }

    private static ChangeWriteCapabilityResolver deniedWrites() {
        return projectId -> ChangeWriteCapabilityObservation.denied(
                "No WRITE_CHANGE provider capability resolver is configured for this MCP server");
    }

}
