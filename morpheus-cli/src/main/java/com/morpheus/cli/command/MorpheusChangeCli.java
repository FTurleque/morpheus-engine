package com.morpheus.cli.command;

import com.morpheus.application.analysis.ChangeAnalysisWarning;
import com.morpheus.application.analysis.UnknownChangeException;
import com.morpheus.application.analysis.WorkspaceChangeAnalysis;
import com.morpheus.application.analysis.compact.CompactChangeAnalysisViewService;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.query.BusinessContentQueryService;
import com.morpheus.application.query.ChangeContextQueryService;
import com.morpheus.application.query.SnapshotItemResult;
import com.morpheus.application.query.SnapshotPage;
import com.morpheus.application.query.compact.CompactQueryViewService;
import com.morpheus.application.store.AbsentChange;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.task.ImplementationTask;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The change family of the CLI: {@code changes list|get}, {@code constraints list}, {@code decisions list},
 * {@code tasks list}, {@code change-context} and {@code analyze-change}, which reads the proposal from the workspace
 * through the provider port.
 *
 * <p>{@code constraints evaluate} belongs to {@link MorpheusConstraintSemanticsCli}; every other path that starts with
 * {@code constraints} is this class's, so that {@code constraints} alone is answered here with the action it lacks.</p>
 */
public final class MorpheusChangeCli {
    private static final String OPT_PROJECT = "project";
    private static final String OPT_CHANGE = "change";
    private static final String OPT_OFFSET = "offset";
    private static final String OPT_LIMIT = "limit";
    private static final String FLAG_ARCHIVED = "archived";
    private static final String MSG_PROJECT_NO_ACTIVE_SNAPSHOT = "project has no ACTIVE snapshot: ";
    private static final Set<String> COMMANDS = Set.of(
            "changes", "constraints", "decisions", "tasks", "change-context", "analyze-change");

    private final OperationalRecorder recorder;

    private final PublishableProviderCatalog providers;

    /**
     * Every command counts what it puts on the database on {@code recorder}, the one the launcher handed, and reads a
     * workspace through the provider its project was registered with, which {@code providers} packages.
     */
    public MorpheusChangeCli(OperationalRecorder recorder, PublishableProviderCatalog providers) {
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public static boolean handles(String[] args) {
        return COMMANDS.contains(GlobalArgs.command(args)) && !MorpheusConstraintSemanticsCli.handles(args);
    }

    public int run(
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        return CliCommandRun.run(args, out, err, environment, properties, recorder, (tokens, run) -> {
            List<String> commandTokens = tokens.subList(1, tokens.size());
            return switch (tokens.getFirst()) {
                case "changes" -> changes(commandTokens, run);
                case "constraints" -> constraints(commandTokens, run);
                case "decisions" -> decisions(commandTokens, run);
                case "tasks" -> tasks(commandTokens, run);
                case "analyze-change" -> analyzeChange(commandTokens, run);
                default -> changeContext(commandTokens, run);
            };
        });
    }

    private int changes(List<String> tokens, CliCommandRun run) {
        if (tokens.isEmpty()) {
            throw CliFailure.usage("changes requires subcommand: list | get");
        }
        String subcommand = tokens.getFirst();
        CommandOptions options = CommandOptions.parse(tokens.subList(1, tokens.size()), switch (subcommand) {
            case "list" -> CommandOptions.Declared.values(OPT_PROJECT, OPT_OFFSET, OPT_LIMIT).andFlags(FLAG_ARCHIVED);
            case "get" -> CommandOptions.Declared.values(OPT_PROJECT, OPT_CHANGE);
            default -> throw CliFailure.usage("unknown changes subcommand: " + subcommand);
        });
        CliProjectSelection project = run.project(options);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = project.in(runtime);
            BusinessContentQueryService service = new BusinessContentQueryService(runtime.snapshots(), runtime.content());
            if (subcommand.equals("list")) {
                SnapshotPage<ChangeProposal> page = service
                        .listActiveChanges(projectId, options.flag(FLAG_ARCHIVED), options.page())
                        .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
                String snapshotId = page.snapshot().id().toString();
                List<ChangeView> items = page.items().stream().map(MorpheusChangeCli::changeView).toList();
                Function<ChangeView, String> row =
                        item -> item.id() + "\t" + item.key().orElse("") + "\t" + item.title() + archivedColumn(item);
                if (options.flag(FLAG_ARCHIVED)) {
                    int leftOut = runtime.content().findArchivedChangesLeftOut(page.snapshot().id());
                    run.printPage(CliCommandRun.pageLine(snapshotId, page.totalMatches(), page.hasMore())
                                    + " archivedChangesLeftOut=" + leftOut,
                            items,
                            new ArchivePageView<>(snapshotId, leftOut, page.totalMatches(), page.hasMore(), items),
                            row);
                } else {
                    run.printPage(snapshotId, page.totalMatches(), page.hasMore(), items,
                            new PageView<>(snapshotId, page.totalMatches(), page.hasMore(), items), row);
                }
                return CliExitCode.SUCCESS.code();
            }
            if (subcommand.equals("get")) {
                ChangeId changeId = ChangeId.parse(options.required(OPT_CHANGE));
                var result = service.activeChange(projectId, changeId)
                        .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
                ChangeProposal change = result.item()
                        .orElseThrow(() -> changeNotFound(runtime, changeId, result.snapshot().id()));
                ChangeView view = changeView(change);
                run.print(view, String.join(System.lineSeparator(),
                        "id=" + view.id(), "key=" + view.key().orElse(""), "title=" + view.title(), "intent=" + view.intent(),
                        "archived=" + view.archived(), "archivedOn=" + view.archivedOn().orElse("")));
                return CliExitCode.SUCCESS.code();
            }
            throw CliFailure.usage("unknown changes subcommand: " + subcommand);
        }
    }

    private int constraints(List<String> tokens, CliCommandRun run) {
        Listing listing = listing("constraints", tokens, run);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = listing.project().in(runtime);
            SnapshotPage<Constraint> page = new BusinessContentQueryService(runtime.snapshots(), runtime.content())
                    .activeConstraints(projectId, listing.changeId(), listing.options().page())
                    .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
            refuseAChangeATruncatedHistoryLacks(runtime, projectId, listing.changeId(), page);
            PageView<ConstraintView> view = new PageView<>(page.snapshot().id().toString(), page.totalMatches(), page.hasMore(),
                    page.items().stream().map(item -> new ConstraintView(item.id().toString(), item.changeId().toString(), item.statement())).toList());
            run.printPage(view.snapshotId(), view.totalMatches(), view.hasMore(), view.items(), view,
                    item -> item.id() + "\t" + item.statement());
            return CliExitCode.SUCCESS.code();
        }
    }

    private int decisions(List<String> tokens, CliCommandRun run) {
        Listing listing = listing("decisions", tokens, run);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = listing.project().in(runtime);
            SnapshotPage<DesignDecision> page = new BusinessContentQueryService(runtime.snapshots(), runtime.content())
                    .activeDesignDecisions(projectId, listing.changeId(), listing.options().page())
                    .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
            refuseAChangeATruncatedHistoryLacks(runtime, projectId, listing.changeId(), page);
            PageView<DecisionView> view = new PageView<>(page.snapshot().id().toString(), page.totalMatches(), page.hasMore(),
                    page.items().stream().map(item -> new DecisionView(item.id().toString(), item.changeId().toString(), item.title(), item.decision())).toList());
            run.printPage(view.snapshotId(), view.totalMatches(), view.hasMore(), view.items(), view,
                    item -> item.id() + "\t" + item.title());
            return CliExitCode.SUCCESS.code();
        }
    }

    private int tasks(List<String> tokens, CliCommandRun run) {
        Listing listing = listing("tasks", tokens, run);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = listing.project().in(runtime);
            SnapshotPage<ImplementationTask> page = new BusinessContentQueryService(runtime.snapshots(), runtime.content())
                    .activeImplementationTasks(projectId, listing.changeId(), listing.options().page())
                    .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
            refuseAChangeATruncatedHistoryLacks(runtime, projectId, listing.changeId(), page);
            PageView<TaskView> view = new PageView<>(page.snapshot().id().toString(), page.totalMatches(), page.hasMore(),
                    page.items().stream().map(item -> new TaskView(
                            item.id().toString(), item.changeId().toString(), item.key(), item.title(), item.completed())).toList());
            run.printPage(view.snapshotId(), view.totalMatches(), view.hasMore(), view.items(), view,
                    item -> item.id() + "\t" + (item.completed() ? "done" : "todo") + "\t" + item.title());
            return CliExitCode.SUCCESS.code();
        }
    }

    /** The options of {@code <command> list}: a project, a change and a page, nothing else. */
    private static Listing listing(String command, List<String> tokens, CliCommandRun run) {
        if (tokens.isEmpty() || !tokens.getFirst().equals("list")) {
            throw CliFailure.usage(command + " requires subcommand: list");
        }
        CommandOptions options = CommandOptions.parse(tokens.subList(1, tokens.size()),
                CommandOptions.Declared.values(OPT_PROJECT, OPT_CHANGE, OPT_OFFSET, OPT_LIMIT));
        CliProjectSelection project = run.project(options);
        ChangeId changeId = ChangeId.parse(options.required(OPT_CHANGE));
        return new Listing(options, project, changeId);
    }

    private int changeContext(List<String> tokens, CliCommandRun run) {
        CommandOptions options = CommandOptions.parse(tokens, CommandOptions.Declared.values(OPT_PROJECT, OPT_CHANGE, "depth"));
        CliProjectSelection project = run.project(options);
        ChangeId changeId = ChangeId.parse(options.required(OPT_CHANGE));
        int depth = options.intValue("depth", 2, 1, 20);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = project.in(runtime);
            var result = new ChangeContextQueryService(
                    runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability(), runtime.externalReferences())
                    .active(projectId, changeId, depth, Set.of())
                    .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
            if (result.change().isEmpty()) {
                throw changeNotFound(runtime, changeId, result.snapshot().id());
            }
            var compact = new CompactQueryViewService(runtime.content()).changeContext(result);
            if (run.json()) {
                run.printJson(compact);
            } else {
                run.printLine("change=" + result.change().orElseThrow().title());
                run.printLine("affectedRequirements=" + result.affectedRequirements().size()
                        + " constraints=" + result.constraints().size()
                        + " decisions=" + result.designDecisions().size()
                        + " tasks=" + result.implementationTasks().size()
                        + " links=" + result.subgraph().links().size());
                result.subgraph().truncationReason()
                        .ifPresent(reason -> run.printLine("truncationReason=" + reason));
            }
            return CliExitCode.SUCCESS.code();
        }
    }

    private int analyzeChange(List<String> tokens, CliCommandRun run) {
        CommandOptions options = CommandOptions.parse(tokens, CommandOptions.Declared.values(OPT_PROJECT, OPT_CHANGE, "depth"));
        CliProjectSelection project = run.project(options);
        ChangeId changeId = ChangeId.parse(options.required(OPT_CHANGE));
        int depth = options.intValue("depth", 2, 1, 20);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = project.in(runtime);
            var provider = ProjectWorkspace.providerOf(runtime, providers, projectId);
            Path workspace = ProjectWorkspace.of(runtime, projectId);
            var result = new WorkspaceChangeAnalysis(
                    runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability(),
                    runtime.identities())
                    .analyze(projectId, provider, workspace, changeId, depth)
                    .orElseThrow(() -> CliFailure.notFound(MSG_PROJECT_NO_ACTIVE_SNAPSHOT + projectId));
            if (run.json()) {
                run.printLine(new CompactChangeAnalysisViewService().toJson(result));
            } else {
                var summary = result.summary();
                run.printLine("change=" + result.change().title());
                run.printLine("requirements=" + summary.affectedRequirements()
                        + " added=" + summary.addedRequirements()
                        + " modified=" + summary.modifiedRequirements()
                        + " removed=" + summary.removedRequirements());
                run.printLine("dependencies=" + summary.dependencies() + " dependents=" + summary.dependents()
                        + " warnings=" + summary.warnings());
                analysisWarningLines(result.warnings()).forEach(run::printLine);
            }
            return CliExitCode.SUCCESS.code();
        } catch (UnknownChangeException absent) {
            throw CliFailure.notFound(absent.getMessage());
        }
    }

    /**
     * Names what the warning count counts. The count alone never said which warnings it held -- and it is never below
     * one, since acceptance criteria are always reported unavailable -- while a truncated dependency traversal existed
     * only as one of them: the text output lost the truncation the JSON output carried. One code per warning, in the
     * result's order, then the distinct truncation reasons under the name the two sibling commands already print.
     */
    static List<String> analysisWarningLines(List<ChangeAnalysisWarning> warnings) {
        List<String> lines = new ArrayList<>();
        lines.add("warningCodes=" + warnings.stream().map(warning -> warning.code().name()).collect(Collectors.joining(",")));
        warnings.stream()
                .map(warning -> warning.details().get(ChangeAnalysisWarning.TRUNCATION_REASON))
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .forEach(reason -> lines.add("truncationReason=" + reason));
        return lines;
    }

    /**
     * A list of what an unknown change owns is empty. Of a snapshot that lacks archived changes it is refused instead:
     * the change may be one of them, and an empty list would say that it owns nothing.
     */
    static void refuseAChangeATruncatedHistoryLacks(
            CliRuntime runtime, ProjectSpecificationId projectId, ChangeId changeId, SnapshotPage<?> owned) {
        KnowledgeSnapshotId snapshotId = owned.snapshot().id();
        if (owned.totalMatches() == 0 && runtime.content().findArchivedChangesLeftOut(snapshotId) > 0
                && new BusinessContentQueryService(runtime.snapshots(), runtime.content())
                        .activeChange(projectId, changeId).flatMap(SnapshotItemResult::item).isEmpty()) {
            throw changeNotFound(runtime, changeId, snapshotId);
        }
    }

    private static CliFailure changeNotFound(CliRuntime runtime, ChangeId changeId, KnowledgeSnapshotId snapshotId) {
        return CliFailure.notFound(AbsentChange.refusal("change not found: " + changeId, runtime.content(), snapshotId));
    }

    private static ChangeView changeView(ChangeProposal change) {
        return new ChangeView(change.id().toString(), change.key(), change.title(), change.intent(), change.scope(),
                change.outOfScope(), change.risks(), change.filing().archived(),
                change.filing().archivedOn().map(LocalDate::toString));
    }

    /** What a row says of an archived change; the row of any other change ends with its title. */
    private static String archivedColumn(ChangeView change) {
        return change.archived() ? "\tarchived" + change.archivedOn().map(on -> "=" + on).orElse("") : "";
    }

    private record Listing(CommandOptions options, CliProjectSelection project, ChangeId changeId) {}
    private record ChangeView(
            String id,
            Optional<String> key,
            String title,
            String intent,
            List<String> scope,
            List<String> outOfScope,
            List<String> risks,
            boolean archived,
            Optional<String> archivedOn) {}
    private record ConstraintView(String id, String changeId, String statement) {}
    private record DecisionView(String id, String changeId, String title, String decision) {}
    private record TaskView(String id, String changeId, Optional<String> key, String title, boolean completed) {}
    private record PageView<T>(String snapshotId, int totalMatches, boolean hasMore, List<T> items) {}
    /** A page of archived changes, which says how many the snapshot lacks beside how many it holds. */
    private record ArchivePageView<T>(
            String snapshotId, int archivedChangesLeftOut, int totalMatches, boolean hasMore, List<T> items) {}
}
