package com.morpheus.cli.command;

import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.ProjectPayload;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.provider.ProjectRegistration;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.sync.ComposedSnapshotException;
import com.morpheus.application.sync.IncompleteSourceScanException;
import com.morpheus.application.sync.ProjectSynchronization;
import com.morpheus.application.sync.ProjectSynchronizationReceipt;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/**
 * The project family of the CLI: {@code projects list|add} and {@code sync}, which asks the application to synchronize
 * a workspace and prints its receipt.
 */
public final class MorpheusProjectCli {
    private static final String OPT_PROJECT = "project";
    private static final String OPT_FORCE = "force";
    private static final String OPT_REPLACE_COMPOSITION = "replace-composition";
    private static final Set<String> COMMANDS = Set.of("projects", "sync");

    private final OperationalRecorder recorder;
    private final PublishableProviderCatalog providers;

    /**
     * Every command counts what it puts on the database on {@code recorder}, the one the launcher handed, and reads a
     * workspace through the providers of {@code providers}, which the launcher packages.
     */
    public MorpheusProjectCli(OperationalRecorder recorder, PublishableProviderCatalog providers) {
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public static boolean handles(String[] args) {
        return COMMANDS.contains(GlobalArgs.command(args));
    }

    public int run(
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        return CliCommandRun.run(args, out, err, environment, properties, recorder, (tokens, run) -> {
            List<String> commandTokens = tokens.subList(1, tokens.size());
            return tokens.getFirst().equals("projects") ? projects(commandTokens, run) : sync(commandTokens, run);
        });
    }

    private int projects(List<String> tokens, CliCommandRun run) {
        if (tokens.isEmpty()) {
            throw CliFailure.usage("projects requires subcommand: list | add");
        }
        String subcommand = tokens.getFirst();
        CommandOptions options = CommandOptions.parse(tokens.subList(1, tokens.size()), switch (subcommand) {
            case "list" -> CommandOptions.Declared.nothing();
            case "add" -> CommandOptions.Declared.values("workspace");
            default -> throw CliFailure.usage("unknown projects subcommand: " + subcommand);
        });
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            return switch (subcommand) {
                case "list" -> {
                    List<ProjectPayload> projects = runtime.snapshots().listProjects().stream()
                            .map(MorpheusProjectCli::view)
                            .toList();
                    if (run.json()) {
                        run.printJson(projects);
                    } else if (projects.isEmpty()) {
                        run.printLine("No projects registered.");
                    } else {
                        projects.forEach(item -> run.printLine(
                                item.projectId() + "\t" + item.workspace() + "\t" + item.provider()));
                    }
                    yield CliExitCode.SUCCESS.code();
                }
                case "add" -> {
                    Path workspace = ProjectWorkspace.existingDirectory(options.requiredPath("workspace"));
                    ProjectRegistration.Registered registered =
                            new ProjectRegistration(runtime.snapshots(), providers).register(workspace);
                    ProjectPayload project = view(registered.project());
                    RegisteredView view = new RegisteredView(
                            project.projectId(),
                            project.workspace(),
                            project.provider(),
                            registered.otherProviders().stream().map(ProviderId::value).toList());
                    run.print(view,
                            "projectId=" + view.projectId() + System.lineSeparator()
                                    + "workspace=" + view.workspace() + System.lineSeparator()
                                    + "provider=" + view.provider() + System.lineSeparator()
                                    + "otherProviders=" + String.join(",", view.otherProviders()));
                    yield CliExitCode.SUCCESS.code();
                }
                default -> throw CliFailure.usage("unknown projects subcommand: " + subcommand);
            };
        }
    }

    private int sync(List<String> tokens, CliCommandRun run) {
        CommandOptions options = CommandOptions.parse(tokens,
                CommandOptions.Declared.values(OPT_PROJECT, "revision").andFlags(OPT_FORCE, OPT_REPLACE_COMPOSITION));
        CliProjectSelection project = run.project(options);
        Optional<String> revision = options.optional("revision");
        boolean force = options.flag(OPT_FORCE);

        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectStoreEntry registered = project.registeredIn(runtime);
            ProjectSpecificationId projectId = registered.id();
            PublishableProvider provider = providers.providerOf(registered);
            Path workspace = ProjectWorkspace.of(registered);
            ProjectSynchronization synchronization = new ProjectSynchronization(
                    runtime.snapshots(),
                    runtime.requirements(),
                    runtime.content(),
                    runtime.traceability(),
                    runtime.identities(),
                    runtime.compositions(),
                    runtime.syncState(),
                    recorder,
                    Clock.systemUTC());
            ProjectSynchronizationReceipt receipt;
            if (options.flag(OPT_REPLACE_COMPOSITION)) {
                receipt = synchronization.replaceComposition(projectId, provider, workspace, revision);
            } else {
                SyncPlan.Trigger trigger = force || runtime.snapshots().activeSnapshot(projectId).isEmpty()
                        ? SyncPlan.Trigger.manual().forced()
                        : SyncPlan.Trigger.manual();
                receipt = synchronize(synchronization, projectId, provider, workspace, revision, trigger);
            }
            printSync(run, SyncView.of(receipt));
            return CliExitCode.SUCCESS.code();
        } catch (IncompleteSourceScanException incomplete) {
            throw CliFailure.state("source scan is incomplete: " + incomplete.failures());
        }
    }

    /** A refusal to replace a composition also names the option that does, which only this surface has. */
    private static ProjectSynchronizationReceipt synchronize(
            ProjectSynchronization synchronization,
            ProjectSpecificationId projectId,
            PublishableProvider provider,
            Path workspace,
            Optional<String> revision,
            SyncPlan.Trigger trigger) {
        try {
            return synchronization.synchronize(projectId, provider, workspace, revision, trigger);
        } catch (ComposedSnapshotException composed) {
            throw CliFailure.state(composed.getMessage() + "; to keep the content of "
                    + composed.projectProvider().value() + " only: morpheus sync --project " + projectId
                    + " --" + OPT_REPLACE_COMPOSITION);
        }
    }

    private static void printSync(CliCommandRun run, SyncView view) {
        List<String> lines = new ArrayList<>(List.of(
                "projectId=" + view.projectId(),
                "snapshotId=" + view.snapshotId(),
                "mode=" + view.mode(),
                "fullRebuildReason=" + view.fullRebuildReason().orElse("none"),
                "unattachedRevision=" + view.unattachedRevision().orElse("none"),
                "sources=" + view.sourceCount(),
                "requirements=" + view.requirementCount(),
                "traceLinks=" + view.traceabilityLinkCount(),
                "archivedChangesLeftOut=" + view.archivedChangesLeftOut(),
                "diagnostics=" + view.diagnosticCount(),
                "published=" + view.published()));
        lines.addAll(CliDiagnosticLines.of(view.diagnostics()));
        run.print(view, String.join(System.lineSeparator(), lines));
    }

    private static ProjectPayload view(ProjectStoreEntry project) {
        return PublicPayloads.project(project.id(), project.rootLocator(), project.providerId());
    }

    private record RegisteredView(
            String projectId, String workspace, String provider, List<String> otherProviders) {}
    private record SyncView(
            String projectId,
            String snapshotId,
            String mode,
            Optional<String> fullRebuildReason,
            Optional<String> unattachedRevision,
            int sourceCount,
            int requirementCount,
            int traceabilityLinkCount,
            int archivedChangesLeftOut,
            int diagnosticCount,
            boolean published,
            BoundedDiagnostics diagnostics) {
        private static SyncView of(ProjectSynchronizationReceipt receipt) {
            return new SyncView(
                    receipt.projectId().toString(),
                    receipt.snapshotId().toString(),
                    receipt.mode().name(),
                    receipt.fullRebuildReason().map(Enum::name),
                    receipt.unattachedRevision(),
                    receipt.sourceCount(),
                    receipt.requirementCount(),
                    receipt.traceabilityLinkCount(),
                    receipt.archivedChangesLeftOut(),
                    receipt.diagnostics().size(),
                    receipt.published(),
                    BoundedDiagnostics.local(receipt.diagnostics()));
        }
    }
}
