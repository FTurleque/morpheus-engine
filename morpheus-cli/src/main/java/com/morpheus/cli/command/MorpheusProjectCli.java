package com.morpheus.cli.command;

import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.BoundedDiagnostics;
import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.ingestion.ProjectSnapshotImportResult;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.ProjectRegistration;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.sync.IncrementalSyncService;
import com.morpheus.application.sync.LocalSourceInventoryScanner;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/**
 * The project family of the CLI: {@code projects list|add} and {@code sync}, which reads a workspace through the
 * provider port and publishes it.
 */
public final class MorpheusProjectCli {
    private static final String OPT_PROJECT = "project";
    private static final String OPT_FORCE = "force";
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
                    List<ProjectView> projects = runtime.snapshots().listProjects().stream()
                            .map(item -> new ProjectView(
                                    item.id().toString(), item.rootLocator().value(), item.providerId().value()))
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
                    RegisteredView view = new RegisteredView(
                            registered.project().id().toString(),
                            registered.project().rootLocator().value(),
                            registered.project().providerId().value(),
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
                CommandOptions.Declared.values(OPT_PROJECT, "revision").andFlags(OPT_FORCE));
        CliProjectSelection project = run.project(options);
        Optional<String> revision = options.optional("revision");
        boolean force = options.flag(OPT_FORCE);

        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = project.in(runtime);
            PublishableProvider provider = ProjectWorkspace.providerOf(runtime, providers, projectId);
            Path workspace = ProjectWorkspace.of(runtime, projectId);
            Instant attemptedAt = Instant.now();
            var scan = new LocalSourceInventoryScanner(recorder).scan(
                    workspace,
                    projectId,
                    revision,
                    attemptedAt,
                    provider.sourceDirectories());
            IncrementalSyncService syncService = new IncrementalSyncService(runtime.syncState(), recorder);
            SyncPlan.Trigger trigger = SyncPlan.Trigger.manual().withoutIncrementalExecutor();
            if (force || runtime.snapshots().activeSnapshot(projectId).isEmpty()) {
                trigger = trigger.forced();
            }
            SyncPlan plan = syncService.prepare(scan, trigger, attemptedAt);
            if (!scan.complete()) {
                throw CliFailure.state("source scan is incomplete: " + scan.failures());
            }

            if (!force && plan.mode() == SyncPlan.SyncMode.INCREMENTAL && !plan.hasSourceChanges()
                    && runtime.snapshots().activeSnapshot(projectId).isPresent()) {
                Instant completedAt = Instant.now();
                syncService.complete(plan, completedAt);
                var active = runtime.snapshots().activeSnapshot(projectId).orElseThrow();
                SyncView view = new SyncView(
                        projectId.toString(),
                        active.id().toString(),
                        plan.mode().name(),
                        plan.fullRebuildReason().map(Enum::name),
                        scan.inventory().orElseThrow().entries().size(),
                        0,
                        0,
                        0,
                        false,
                        BoundedDiagnostics.local(List.of()));
                printSync(run, view);
                return CliExitCode.SUCCESS.code();
            }

            try {
                var normalized = new ProjectContentIngestion(provider.reader()).read(
                        workspace, projectId, new PersistentEntityIdentityResolver(runtime.identities()));
                ProjectSnapshotImportResult imported = new ObservedProjectSnapshotPublisher(
                        new ProjectSnapshotImportService(
                                runtime.snapshots(),
                                runtime.requirements(),
                                runtime.content(),
                                runtime.traceability()),
                        recorder)
                        .publishFull(normalized, revision, Instant.now());
                syncService.complete(plan, Instant.now());
                SyncView view = new SyncView(
                        projectId.toString(),
                        imported.snapshot().id().toString(),
                        plan.mode().name(),
                        plan.fullRebuildReason().map(Enum::name),
                        scan.inventory().orElseThrow().entries().size(),
                        imported.requirementCount(),
                        imported.traceabilityLinkCount(),
                        imported.diagnostics().size(),
                        true,
                        BoundedDiagnostics.local(imported.diagnostics()));
                printSync(run, view);
                return CliExitCode.SUCCESS.code();
            } catch (RuntimeException failure) {
                syncService.fail(plan, Instant.now());
                throw failure;
            }
        }
    }

    private static void printSync(CliCommandRun run, SyncView view) {
        List<String> lines = new ArrayList<>(List.of(
                "projectId=" + view.projectId(),
                "snapshotId=" + view.snapshotId(),
                "mode=" + view.mode(),
                "fullRebuildReason=" + view.fullRebuildReason().orElse("none"),
                "sources=" + view.sourceCount(),
                "requirements=" + view.requirementCount(),
                "traceLinks=" + view.traceabilityLinkCount(),
                "diagnostics=" + view.diagnosticCount(),
                "published=" + view.published()));
        lines.addAll(CliDiagnosticLines.of(view.diagnostics()));
        run.print(view, String.join(System.lineSeparator(), lines));
    }

    private record ProjectView(String projectId, String workspace, String provider) {}
    private record RegisteredView(
            String projectId, String workspace, String provider, List<String> otherProviders) {}
    private record SyncView(
            String projectId,
            String snapshotId,
            String mode,
            Optional<String> fullRebuildReason,
            int sourceCount,
            int requirementCount,
            int traceabilityLinkCount,
            int diagnosticCount,
            boolean published,
            BoundedDiagnostics diagnostics) {}
}
