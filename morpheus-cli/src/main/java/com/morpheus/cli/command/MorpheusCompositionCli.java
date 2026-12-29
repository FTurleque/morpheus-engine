package com.morpheus.cli.command;

import com.morpheus.application.composition.CompositionQueryService;
import com.morpheus.application.composition.CompositionSnapshotState;
import com.morpheus.application.composition.CompositionStateView;
import com.morpheus.application.composition.MultiProviderCompositionService;
import com.morpheus.application.composition.MultiProviderReadService;
import com.morpheus.application.composition.ProviderCompositionSource;
import com.morpheus.application.identity.PersistentEntityIdentityResolver;
import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.operability.OperationalExecution;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.query.compact.CanonicalJsonSerializer;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderProbeStatus;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/** M18 CLI surface for explicit multi-provider synchronization and composition diagnostics. */
public final class MorpheusCompositionCli {
    private final CanonicalJsonSerializer json = new CanonicalJsonSerializer();
    private final OperationalRecorder recorder;
    private final PublishableProviderCatalog providers;

    public MorpheusCompositionCli(OperationalRecorder recorder, PublishableProviderCatalog providers) {
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public static boolean handles(String[] args) {
        return "composition".equals(GlobalArgs.command(args));
    }

    public int run(
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        try {
            Parsed parsed = Parsed.parse(args, environment, properties);
            if (parsed.tokens().isEmpty()) {
                throw new IllegalArgumentException("composition requires action: sync | status | conflicts");
            }
            String action = parsed.tokens().getFirst();
            List<String> optionTokens = parsed.tokens().subList(1, parsed.tokens().size());
            CommandOptions options = CommandOptions.parse(optionTokens, switch (action) {
                case "sync" -> CommandOptions.Declared.values("project", "revision");
                case "status", "conflicts" -> CommandOptions.Declared.values("project");
                default -> throw new IllegalArgumentException("unknown composition action: " + action);
            });
            return switch (action) {
                case "sync" -> sync(ProjectSpecificationId.parse(options.required("project")), parsed, options, out);
                case "status" -> status(CliProjectSelection.of(options, properties), parsed, out, false);
                case "conflicts" -> status(CliProjectSelection.of(options, properties), parsed, out, true);
                default -> throw new IllegalArgumentException("unknown composition action: " + action);
            };
        } catch (IllegalArgumentException failure) {
            return CliErrorLine.refuse(args, err, CliExitCode.USAGE, failure);
        } catch (RuntimeException failure) {
            return CliCommandRun.refuse(args, err, recorder, failure);
        }
    }

    private int sync(
            ProjectSpecificationId projectId,
            Parsed parsed,
            CommandOptions options,
            PrintStream out) {
        try (CliRuntime runtime = CliRuntime.recovering(parsed.layout().databasePath(), recorder)) {
            var project = runtime.snapshots().findProject(projectId)
                    .orElseThrow(() -> new IllegalStateException("project not found: " + projectId));
            Path workspace = Path.of(project.rootLocator().value()).toAbsolutePath().normalize();
            List<ProviderCompositionSource> sources = new ArrayList<>();
            for (PublishableProvider candidate : providers.providers()) {
                if (candidate.provider().probe(workspace).status() == ProviderProbeStatus.SUPPORTED) {
                    sources.add(new ProviderCompositionSource(candidate.id(), candidate.priority(), true));
                }
            }
            if (sources.isEmpty()) {
                throw new IllegalStateException("no supported real provider detected in workspace: " + workspace);
            }

            var identityResolver = new PersistentEntityIdentityResolver(runtime.identities());
            var result = new MultiProviderReadService(
                    providers.providers().stream().map(PublishableProvider::reader).toList(),
                    new MultiProviderCompositionService(),
                    new OperationalExecution(recorder))
                    .read(ProviderReadRequest.all(workspace, projectId), identityResolver, sources);

            var imported = new ObservedProjectSnapshotPublisher(
                    new ProjectSnapshotImportService(
                            runtime.snapshots(),
                            runtime.requirements(),
                            runtime.content(),
                            runtime.traceability()),
                    recorder)
                    .publishFull(result.content(), options.optional("revision"), Instant.now());
            CompositionSnapshotState state = CompositionSnapshotState.from(imported.snapshot().id(), result);
            runtime.compositions().save(state);
            CompositionStateView view = CompositionStateView.from(state, result.content().archivedChangesLeftOut());
            write(view, parsed.json(), out, false);
            return CliExitCode.SUCCESS.code();
        }
    }

    private int status(
            CliProjectSelection project,
            Parsed parsed,
            PrintStream out,
            boolean conflictsOnly) {
        try (CliRuntime runtime = CliRuntime.recovering(parsed.layout().databasePath(), recorder)) {
            ProjectSpecificationId projectId = project.in(runtime);
            CompositionStateView view = new CompositionQueryService(
                    runtime.snapshots(), runtime.content(), runtime.compositions())
                    .findActive(projectId)
                    .orElseThrow(() -> new IllegalStateException(
                            "project has no ACTIVE snapshot with composition state: " + projectId));
            write(view, parsed.json(), out, conflictsOnly);
            return CliExitCode.SUCCESS.code();
        }
    }

    private void write(CompositionStateView view, boolean jsonOutput, PrintStream out, boolean conflictsOnly) {
        if (jsonOutput) {
            out.println(json.toJson(conflictsOnly ? view.conflicts() : view));
            return;
        }
        if (conflictsOnly) {
            out.println("snapshotId=" + view.snapshotId() + " conflicts=" + view.conflicts().size());
            view.conflicts().forEach(item -> out.println(
                    item.entityType() + "\t" + item.logicalKey() + "\t" + item.field()
                            + "\t" + item.resolution() + "\t" + item.selectedProviderId().orElse("none")));
            return;
        }
        out.println("snapshotId=" + view.snapshotId());
        out.println("primaryProvider=" + view.primaryProviderId());
        out.println("archivedChangesLeftOut=" + view.archivedChangesLeftOut());
        out.println("providers=" + view.providers().size());
        out.println("conflicts=" + view.conflicts().size());
        view.providers().forEach(item -> out.println(
                item.providerId() + "\tpriority=" + item.priority()
                        + "\trequired=" + item.required() + "\tavailable=" + item.available()));
    }

    private record Parsed(boolean json, CliLayout layout, List<String> tokens) {
        private static Parsed parse(String[] args, Map<String, String> environment, Properties properties) {
            GlobalArgs.Parsed global = GlobalArgs.parse(args);
            List<String> remaining = global.remaining();
            if (remaining.isEmpty() || !"composition".equals(remaining.getFirst())) {
                throw new IllegalArgumentException("composition command is required");
            }
            return new Parsed(
                    global.json(),
                    CliLayout.resolve(global.dataDirectory(), global.configDirectory(), global.databasePath(),
                            environment, properties),
                    List.copyOf(remaining.subList(1, remaining.size())));
        }
    }
}
