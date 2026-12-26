package com.morpheus.cli.command;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.quality.CoverageRatioStatus;
import com.morpheus.application.quality.QualityReport;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportService;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/** The quality family of the CLI: {@code quality}, the report of the ACTIVE snapshot of one project. */
public final class MorpheusQualityCli {
    private static final String COMMAND = "quality";
    private static final String OPT_PROJECT = "project";

    private final OperationalRecorder recorder;

    /** Every command counts what it puts on the database on {@code recorder}, the one the launcher handed. */
    public MorpheusQualityCli(OperationalRecorder recorder) {
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public static boolean handles(String[] args) {
        return GlobalArgs.command(args).equals(COMMAND);
    }

    public int run(
            String[] args,
            PrintStream out,
            PrintStream err,
            Map<String, String> environment,
            Properties properties) {
        return CliCommandRun.run(args, out, err, environment, properties, recorder,
                (tokens, run) -> quality(tokens.subList(1, tokens.size()), run));
    }

    private int quality(List<String> tokens, CliCommandRun run) {
        CommandOptions options = CommandOptions.parse(tokens, CommandOptions.Declared.values(OPT_PROJECT));
        CliProjectSelection project = run.project(options);
        try (CliRuntime runtime = CliRuntime.recovering(run.databasePath(), recorder)) {
            ProjectSpecificationId projectId = project.in(runtime);
            QualityReport report = QualityReportService.fromStores(
                    runtime.snapshots(), runtime.requirements(), runtime.content(), runtime.traceability(),
                    runtime.externalReferences())
                    .assessActive(projectId)
                    .orElseThrow(() -> CliFailure.notFound("project has no ACTIVE snapshot: " + projectId));
            if (run.json()) {
                run.printLine(new CompactQualityReportService().toJson(report));
            } else {
                var metrics = report.metrics();
                run.printLine("snapshotId=" + report.snapshot().id());
                run.printLine("findings=" + metrics.totalFindings()
                        + " requirements=" + metrics.totalRequirements()
                        + " requirementCoverage="
                        + coverage(metrics.requirementCoverageStatus(), metrics.requirementCoverageRatio())
                        + " tasks=" + metrics.totalTasks()
                        + " taskCoverage=" + coverage(metrics.taskCoverageStatus(), metrics.taskCoverageRatio())
                        + " acceptance=" + metrics.acceptanceCoverageStatus()
                        + " scenarioCoverage=" + metrics.scenarioCoverageRatio().map(Object::toString)
                                .orElse(metrics.scenarioCoverageStatus().name()));
            }
            return CliExitCode.SUCCESS.code();
        }
    }

    /** A ratio over an empty population is not a measurement, so it is not printed as a number. */
    private static String coverage(CoverageRatioStatus status, double ratio) {
        return status == CoverageRatioStatus.MEASURED ? Double.toString(ratio) : status.name();
    }
}
