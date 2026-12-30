package com.morpheus.api;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.quality.ActiveChangeCompleteness;
import com.morpheus.application.quality.ChangeCompletenessPublicView;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.QualityReport;
import com.morpheus.application.quality.QualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportService;
import com.morpheus.application.quality.compact.CompactQualityReportView;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.lang.Object;
import java.lang.String;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/** Owns project quality diagnostics and change completeness API views. */
public final class MorpheusDiagnosticsApiService {
    private final Path databasePath;
    private final OperationalRecorder recorder;

    MorpheusDiagnosticsApiService(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public Map<String, Object> changeStatus(String projectIdValue, String changeIdValue) {
        return ChangeCompletenessPublicView.status(completeness(projectIdValue, changeIdValue));
    }

    public Map<String, Object> blockingConditions(String projectIdValue, String changeIdValue) {
        return ChangeCompletenessPublicView.blockingConditions(completeness(projectIdValue, changeIdValue));
    }

    public CompactQualityReportView diagnostics(String projectIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            runtime.projects().requireActiveSnapshot(projectId);
            QualityReport report = QualityReportService.fromStores(
                    runtime.snapshots(), runtime.requirements(), runtime.content(), runtime.traceability(),
                    runtime.externalReferences())
                    .assessActive(projectId)
                    .orElseThrow();
            return new CompactQualityReportService().view(report);
        }
    }

    private ActiveChangeCompleteness completeness(String projectIdValue, String changeIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        ChangeId changeId = ChangeId.parse(changeIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            return new ChangeCompletenessService(
                    runtime.snapshots(), runtime.content(), runtime.requirements(), runtime.traceability())
                    .assessActiveChange(projectId, changeId);
        }
    }
}
