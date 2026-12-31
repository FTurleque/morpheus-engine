package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.PagedEnvelope;
import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.RequirementHistoryPublicView;
import com.morpheus.application.query.RequirementHistoryQueryService;
import com.morpheus.application.query.RequirementQueryService;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.application.query.TraceRequirementQueryService;
import com.morpheus.application.query.compact.CompactQueryViewService;
import com.morpheus.application.query.compact.CompactTraceRequirementView;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Owns active requirement search, detail, trace and history API views. */
public final class MorpheusRequirementQueryApiService {
    private final Path databasePath;
    private final OperationalRecorder recorder;

    MorpheusRequirementQueryApiService(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public Map<String, Object> requirements(String projectIdValue, String query, PageRequest pageRequest) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        String queryText = query == null ? "" : query.trim();
        RequirementSearchQuery search = new RequirementSearchQuery(queryText);
        Objects.requireNonNull(pageRequest, "pageRequest");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            runtime.projects().requireActiveSnapshot(projectId);
            var result = new RequirementQueryService(runtime.snapshots(), runtime.requirements())
                    .findActive(projectId, search, pageRequest)
                    .orElseThrow();
            return PagedEnvelope.following(
                    PayloadMap.of("snapshotId", result.snapshot().id().toString(), "query", queryText),
                    PagedEnvelope.page(result.pageRequest(), result.totalMatches(), result.hasMore(),
                            result.items().stream().map(record -> PublicPayloads.requirementVersion(record.entityVersion())).toList()));
        }
    }

    public Map<String, Object> requirement(String projectIdValue, String requirementIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        RequirementId requirementId = RequirementId.parse(requirementIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            KnowledgeSnapshotMetadata snapshot = runtime.projects().requireActiveSnapshot(projectId);
            RequirementVersionRecord record = runtime.requirements().currentRequirement(snapshot.id(), requirementId.value())
                    .orElseThrow(() -> ProjectEntityNotFoundException.requirement(requirementId));
            return PayloadMap.of("snapshotId", snapshot.id().toString(), "requirement", PublicPayloads.requirementVersion(record.entityVersion()));
        }
    }

    public CompactTraceRequirementView traceRequirement(String projectIdValue, String requirementIdValue, int depth) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        RequirementId requirementId = RequirementId.parse(requirementIdValue);
        requireRange("depth", depth, 1, MorpheusApiService.MAX_DEPTH);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            runtime.projects().requireActiveSnapshot(projectId);
            var result = new TraceRequirementQueryService(
                    runtime.snapshots(), runtime.requirements(), runtime.traceability(), runtime.externalReferences())
                    .active(projectId, requirementId, depth, Set.of())
                    .orElseThrow(() -> ProjectEntityNotFoundException.requirement(requirementId));
            return new CompactQueryViewService(runtime.content()).traceRequirement(result);
        }
    }

    public Map<String, Object> requirementHistory(
            String projectIdValue, String requirementIdValue, PageRequest pageRequest) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        RequirementId requirementId = RequirementId.parse(requirementIdValue);
        Objects.requireNonNull(pageRequest, "pageRequest");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            runtime.projects().requireActiveSnapshot(projectId);
            var history = new RequirementHistoryQueryService(
                    runtime.snapshots(), runtime.requirements(), runtime.content())
                    .active(projectId, requirementId, pageRequest)
                    .orElseThrow(() -> ProjectEntityNotFoundException.requirement(requirementId));
            return PagedEnvelope.following(
                    RequirementHistoryPublicView.header(history),
                    PagedEnvelope.page(pageRequest, history.totalMatches(), history.hasMore(),
                            RequirementHistoryPublicView.items(history)));
        }
    }

    private void requireRange(String name, long value, long minimum, long maximum) {
        if (value < minimum || value > maximum) {
            throw ApiFailure.badRequest(name + " must be between " + minimum + " and " + maximum);
        }
    }
}
