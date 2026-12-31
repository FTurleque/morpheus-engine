package com.morpheus.api;

import com.morpheus.application.foundation.PayloadMap;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.product.ProductMetadata;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.quality.compact.CompactQualityReportView;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.query.compact.CompactChangeContextView;
import com.morpheus.application.query.compact.CompactTraceRequirementView;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Headless M11 application adapter facade.
 *
 * <p>This class performs adapter composition and compatibility delegation only. Business semantics
 * remain in MORPHEUS application/domain services.</p>
 */
public final class MorpheusApiService {
    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = PageRequest.MAX_LIMIT;
    public static final int DEFAULT_DEPTH = 2;
    public static final int MAX_DEPTH = 20;
    public static final long DEFAULT_MAX_AGE_MINUTES = 60L;
    public static final long MAX_MAX_AGE_MINUTES = 525_600L;

    private final Path databasePath;
    private final MorpheusProjectRegistryApiService projectRegistryService;
    private final MorpheusProjectSyncApiService projectSyncService;
    private final MorpheusDiagnosticsApiService diagnosticsService;
    private final MorpheusHistoryApiService historyService;
    private final MorpheusRequirementQueryApiService requirementQueryService;
    private final MorpheusSpecificationQueryApiService specificationQueryService;
    private final MorpheusChangeQueryApiService changeQueryService;
    private final MorpheusChangeAnalysisApiService changeAnalysisService;

    public MorpheusApiService(Path databasePath, OperationalRecorder recorder, PublishableProviderCatalog providers) {
        this(databasePath, recorder, Optional.empty(), providers);
    }

    public MorpheusApiService(
            Path databasePath,
            OperationalRecorder recorder,
            AllowedWorkspaceRoots allowedWorkspaceRoots,
            PublishableProviderCatalog providers) {
        this(databasePath, recorder,
                Optional.of(Objects.requireNonNull(allowedWorkspaceRoots, "allowedWorkspaceRoots")), providers);
    }

    private MorpheusApiService(
            Path databasePath,
            OperationalRecorder recorder,
            Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots,
            PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        Objects.requireNonNull(recorder, "recorder");
        Optional<AllowedWorkspaceRoots> workspaceRoots = Objects.requireNonNull(allowedWorkspaceRoots, "allowedWorkspaceRoots");
        this.projectRegistryService = new MorpheusProjectRegistryApiService(
                this.databasePath, recorder, workspaceRoots, providers);
        this.projectSyncService = new MorpheusProjectSyncApiService(
                this.databasePath, recorder, workspaceRoots, providers);
        this.diagnosticsService = new MorpheusDiagnosticsApiService(this.databasePath, recorder);
        this.historyService = new MorpheusHistoryApiService(this.databasePath, recorder);
        this.requirementQueryService = new MorpheusRequirementQueryApiService(this.databasePath, recorder);
        this.specificationQueryService = new MorpheusSpecificationQueryApiService(this.databasePath, recorder);
        this.changeQueryService = new MorpheusChangeQueryApiService(this.databasePath, recorder);
        this.changeAnalysisService = new MorpheusChangeAnalysisApiService(
                this.databasePath, recorder, workspaceRoots, providers);
    }

    public Map<String, Object> health() {
        return PayloadMap.of("status", "UP", "service", "morpheus", "apiVersion", ProductMetadata.API_VERSION);
    }

    public Map<String, Object> version() {
        return PayloadMap.of("version", ProductMetadata.version());
    }

    public List<Map<String, Object>> listProjects() {
        return projectRegistryService.listProjects();
    }

    public RegistrationResult registerProject(String workspace) {
        MorpheusProjectRegistryApiService.RegistrationResult result = projectRegistryService.registerProject(workspace);
        return new RegistrationResult(result.project(), result.created());
    }

    public Map<String, Object> project(String projectIdValue) {
        return projectRegistryService.project(projectIdValue);
    }

    public MorpheusProjectRegistryApiService projectRegistryService() {
        return projectRegistryService;
    }

    public MorpheusProjectSyncApiService projectSyncService() {
        return projectSyncService;
    }

    public MorpheusDiagnosticsApiService diagnosticsService() {
        return diagnosticsService;
    }

    public MorpheusHistoryApiService historyService() {
        return historyService;
    }

    public MorpheusRequirementQueryApiService requirementQueryService() {
        return requirementQueryService;
    }

    public MorpheusSpecificationQueryApiService specificationQueryService() {
        return specificationQueryService;
    }

    public MorpheusChangeQueryApiService changeQueryService() {
        return changeQueryService;
    }

    public MorpheusChangeAnalysisApiService changeAnalysisService() {
        return changeAnalysisService;
    }

    public Map<String, Object> sync(String projectIdValue, Optional<String> revision) {
        return projectSyncService.sync(projectIdValue, revision);
    }

    public Map<String, Object> syncStatus(String projectIdValue, long maxAgeMinutes) {
        return projectSyncService.syncStatus(projectIdValue, maxAgeMinutes);
    }

    public Map<String, Object> listSpecifications(String projectIdValue, PageRequest pageRequest) {
        return specificationQueryService.listSpecifications(projectIdValue, pageRequest);
    }

    public Map<String, Object> specification(String projectIdValue, String specificationIdValue) {
        return specificationQueryService.specification(projectIdValue, specificationIdValue);
    }

    public Map<String, Object> specificationContext(
            String projectIdValue,
            String specificationIdValue,
            PageRequest pageRequest) {
        return specificationQueryService.specificationContext(projectIdValue, specificationIdValue, pageRequest);
    }

    public Map<String, Object> requirements(String projectIdValue, String query, PageRequest pageRequest) {
        return requirementQueryService.requirements(projectIdValue, query, pageRequest);
    }

    public Map<String, Object> requirement(String projectIdValue, String requirementIdValue) {
        return requirementQueryService.requirement(projectIdValue, requirementIdValue);
    }

    public CompactTraceRequirementView traceRequirement(String projectIdValue, String requirementIdValue, int depth) {
        return requirementQueryService.traceRequirement(projectIdValue, requirementIdValue, depth);
    }

    public Map<String, Object> listChanges(String projectIdValue, boolean archived, PageRequest pageRequest) {
        return changeQueryService.listChanges(projectIdValue, archived, pageRequest);
    }

    public Map<String, Object> change(String projectIdValue, String changeIdValue) {
        return changeQueryService.change(projectIdValue, changeIdValue);
    }

    public Map<String, Object> constraints(String projectIdValue, String changeIdValue, PageRequest pageRequest) {
        return changeQueryService.constraints(projectIdValue, changeIdValue, pageRequest);
    }

    public Map<String, Object> acceptanceCriteria(String projectIdValue, String changeIdValue) {
        return changeQueryService.acceptanceCriteria(projectIdValue, changeIdValue);
    }

    public Map<String, Object> acceptanceCriteria(
            String projectIdValue,
            String changeIdValue,
            PageRequest pageRequest) {
        return changeQueryService.acceptanceCriteria(projectIdValue, changeIdValue, pageRequest);
    }

    public Map<String, Object> designDecisions(String projectIdValue, String changeIdValue, PageRequest pageRequest) {
        return changeQueryService.designDecisions(projectIdValue, changeIdValue, pageRequest);
    }

    public Map<String, Object> implementationTasks(String projectIdValue, String changeIdValue, PageRequest pageRequest) {
        return changeQueryService.implementationTasks(projectIdValue, changeIdValue, pageRequest);
    }

    public CompactChangeContextView changeContext(String projectIdValue, String changeIdValue, int depth) {
        return changeQueryService.changeContext(projectIdValue, changeIdValue, depth);
    }

    public Map<String, Object> changeStatus(String projectIdValue, String changeIdValue) {
        return diagnosticsService.changeStatus(projectIdValue, changeIdValue);
    }

    public Map<String, Object> blockingConditions(String projectIdValue, String changeIdValue) {
        return diagnosticsService.blockingConditions(projectIdValue, changeIdValue);
    }

    public Map<String, Object> versions(String projectIdValue, PageRequest pageRequest) {
        return historyService.versions(projectIdValue, pageRequest);
    }

    public Map<String, Object> historicalRequirements(
            String projectIdValue,
            String snapshotIdValue,
            PageRequest pageRequest) {
        return historyService.historicalRequirements(projectIdValue, snapshotIdValue, pageRequest);
    }

    public Map<String, Object> compareVersions(String projectIdValue, String sourceIdValue, String targetIdValue) {
        return historyService.compareVersions(projectIdValue, sourceIdValue, targetIdValue);
    }

    public CompactQualityReportView diagnostics(String projectIdValue) {
        return diagnosticsService.diagnostics(projectIdValue);
    }

    public record RegistrationResult(Object project, boolean created) {
        public RegistrationResult {
            Objects.requireNonNull(project, "project");
        }
    }
}
