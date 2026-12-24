package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.PagedEnvelope;
import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.RequirementQueryService;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.application.query.TraceRequirementQueryService;
import com.morpheus.application.query.compact.CompactQueryViewService;
import com.morpheus.application.query.compact.CompactTraceRequirementView;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.lang.Object;
import java.lang.String;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Owns active requirement search, detail and trace API views. */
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
            requireProject(runtime, projectId);
            var result = new RequirementQueryService(runtime.snapshots(), runtime.requirements())
                    .findActive(projectId, search, pageRequest)
                    .orElseThrow(() -> ApiFailure.conflict("project has no ACTIVE snapshot: " + projectId));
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
            KnowledgeSnapshotMetadata snapshot = activeSnapshot(runtime, projectId);
            RequirementVersionRecord record = runtime.requirements().currentRequirement(snapshot.id(), requirementId.value())
                    .orElseThrow(() -> ApiFailure.notFound("requirement not found: " + requirementId));
            return PayloadMap.of("snapshotId", snapshot.id().toString(), "requirement", PublicPayloads.requirementVersion(record.entityVersion()));
        }
    }

    public CompactTraceRequirementView traceRequirement(String projectIdValue, String requirementIdValue, int depth) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        RequirementId requirementId = RequirementId.parse(requirementIdValue);
        requireRange("depth", depth, 1, MorpheusApiService.MAX_DEPTH);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            activeSnapshot(runtime, projectId);
            var result = new TraceRequirementQueryService(
                    runtime.snapshots(), runtime.requirements(), runtime.traceability(), runtime.externalReferences())
                    .active(projectId, requirementId, depth, Set.of())
                    .orElseThrow(() -> ApiFailure.notFound("requirement not found: " + requirementId));
            return new CompactQueryViewService(runtime.content()).traceRequirement(result);
        }
    }

    private void requireProject(ApiRuntime runtime, ProjectSpecificationId projectId) {
        if (runtime.snapshots().findProject(projectId).isEmpty()) {
            throw ApiFailure.notFound("project not found: " + projectId);
        }
    }

    private KnowledgeSnapshotMetadata activeSnapshot(ApiRuntime runtime, ProjectSpecificationId projectId) {
        requireProject(runtime, projectId);
        return runtime.snapshots().activeSnapshot(projectId)
                .orElseThrow(() -> ApiFailure.conflict("project has no ACTIVE snapshot: " + projectId));
    }

    private void requireRange(String name, long value, long minimum, long maximum) {
        if (value < minimum || value > maximum) {
            throw ApiFailure.badRequest(name + " must be between " + minimum + " and " + maximum);
        }
    }
}
