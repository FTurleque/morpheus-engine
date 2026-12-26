package com.morpheus.mcp;

import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.identity.IdentityContinuityException;
import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.application.snapshot.SnapshotValidationException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.IncompleteSourceScanException;
import com.morpheus.application.sync.ProjectSynchronization;
import com.morpheus.application.sync.ProjectSynchronizationPublicView;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.application.sync.SyncStateConflictException;
import com.morpheus.domain.project.ProjectSpecificationId;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The project family of the MCP server: the registered projects, and the synchronization of one of them.
 *
 * <p>No tool takes a path and none registers a workspace: which directory of the machine is read stays the choice of a
 * person. A success is answered to a client of the same machine, so it names the workspace and relays each diagnostic
 * as produced; a refusal names no path the caller did not give, as every tool of the server does.</p>
 */
public final class MorpheusProjectMcpTools {
    static final String LIST = "list_projects";
    static final String SYNC = "sync_project";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final PublishableProviderCatalog providers;

    /** A project is synchronized through the providers of {@code providers}, which the launcher packages. */
    public MorpheusProjectMcpTools(
            Path databasePath, OperationalRecorder recorder, PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public List<McpServerFeatures.SyncToolSpecification> specifications() {
        return List.of(
                McpServerFeatures.SyncToolSpecification.builder()
                        .tool(new McpToolDefinition(LIST,
                                "List the projects registered in MORPHEUS, with the projectId the other tools take, the "
                                        + "workspace path and the provider that reads it. Start here.",
                                List.of(MorpheusMcpToolCatalog.offset(), MorpheusMcpToolCatalog.limit()),
                                List.of(), McpToolIntent.READ).toTool())
                        .callHandler((exchange, request) -> McpCatalogTool.answerOnceRead(
                                databasePath, recorder, request.arguments(), MorpheusProjectMcpTools::listing))
                        .build(),
                McpServerFeatures.SyncToolSpecification.builder()
                        .tool(new McpToolDefinition(SYNC,
                                "Read again the workspace a project was registered with and publish a new ACTIVE snapshot "
                                        + "if its sources changed; published is false when nothing changed. It writes to "
                                        + "the MORPHEUS database only, never to the workspace. A refusal leaves the "
                                        + "previous ACTIVE snapshot in place.",
                                List.of(
                                        SharedToolProperties.projectId(),
                                        McpToolProperty.nonEmptyText("revision",
                                                "Source revision the workspace is at, such as a Git commit, recorded "
                                                        + "with the snapshot; MORPHEUS does not check it.")),
                                List.of("projectId"), McpToolIntent.WRITE).toTool())
                        .callHandler((exchange, request) -> synchronize(request.arguments()))
                        .build());
    }

    private static McpCatalogTool.Answer listing(Map<String, Object> arguments) {
        PageRequest page = McpCatalogTool.page(arguments);
        return (runtime, ignored) -> PagedEnvelope.slice(
                page.offset(), page.limit(), runtime.snapshots().listProjects(),
                project -> PublicPayloads.project(project.id(), project.rootLocator(), project.providerId()));
    }

    private McpSchema.CallToolResult synchronize(Map<String, Object> arguments) {
        try {
            return McpCatalogTool.answerOnceRead(databasePath, recorder, arguments, this::synchronization);
        } catch (IncompleteSourceScanException incomplete) {
            return McpToolFailure.refusal("source scan is incomplete: " + incomplete.publicFailures());
        } catch (IncompleteProjectReadException refused) {
            return McpToolFailure.refusal(ServerLocationDisclosure.relayableText(refused) + "\ndiagnostics: "
                    + McpCatalogTool.json(BoundedDiagnostics.remote(refused.providerErrors())));
        } catch (IllegalStateException | SyncStateConflictException | IdentityCollisionException
                | IdentityContinuityException | SnapshotValidationException refused) {
            return McpToolFailure.refusal(ServerLocationDisclosure.relayableText(refused));
        }
    }

    private McpCatalogTool.Answer synchronization(Map<String, Object> arguments) {
        ProjectSpecificationId projectId = McpCatalogTool.projectId(arguments);
        Optional<String> revision = McpArguments.optionalString(arguments, "revision");
        return (runtime, ignored) -> {
            ProjectStoreEntry project = runtime.snapshots().findProject(projectId)
                    .orElseThrow(() -> McpCatalogTool.notFound("project not found: " + projectId));
            PublishableProvider provider = providers.providerOf(project);
            Path workspace = workspaceOf(project);
            SyncPlan.Trigger trigger = runtime.snapshots().activeSnapshot(projectId).isEmpty()
                    ? SyncPlan.Trigger.manual().forced()
                    : SyncPlan.Trigger.manual();
            return ProjectSynchronizationPublicView.local(new ProjectSynchronization(
                    runtime.snapshots(),
                    runtime.requirements(),
                    runtime.content(),
                    runtime.traceability(),
                    runtime.identities(),
                    runtime.syncState(),
                    recorder,
                    Clock.systemUTC())
                    .synchronize(projectId, provider, workspace, revision, trigger));
        };
    }

    private static Path workspaceOf(ProjectStoreEntry project) {
        if (!project.rootLocator().scheme().equals("file")) {
            throw new IllegalStateException("project workspace is not a local directory: " + project.id()
                    + " is registered with the scheme " + project.rootLocator().scheme());
        }
        Path workspace = Path.of(project.rootLocator().value()).toAbsolutePath().normalize();
        if (!Files.isDirectory(workspace)) {
            throw new IllegalStateException("project workspace is no longer a directory: " + project.id()
                    + "; " + LIST + " gives the path it was registered with");
        }
        return workspace;
    }
}
