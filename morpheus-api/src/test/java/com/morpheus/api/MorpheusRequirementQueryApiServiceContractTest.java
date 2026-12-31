package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.PageRequest;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusRequirementQueryApiServiceContractTest {

    @TempDir
    Path tempDirectory;

    @Test
    void preservesSearchDetailTraceValidationAndActiveSnapshotContracts() throws Exception {
        Path database = tempDirectory.resolve("requirement-query-service.db");
        Path fixture = RepositoryRoot.fixture("openspec-basic");
        MorpheusProjectRegistryApiService registry = new MorpheusProjectRegistryApiService(database, OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());
        String projectId = ((Map<?, ?>) registry.registerProject(fixture.toString()).project()).get("projectId").toString();
        new MorpheusProjectSyncApiService(database, OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog()).sync(projectId, Optional.of("requirements-r1"));

        MorpheusRequirementQueryApiService service = new MorpheusRequirementQueryApiService(database, OperationalRecorder.noop());
        Map<?, ?> firstPage = (Map<?, ?>) service.requirements(projectId, null, PageRequest.first(1));
        List<?> items = (List<?>) firstPage.get("items");
        Map<?, ?> firstRecord = (Map<?, ?>) items.getFirst();
        Map<?, ?> firstRequirement = (Map<?, ?>) firstRecord.get("requirement");
        String requirementId = firstRequirement.get("id").toString();
        assertFirstPageOfRequirements(firstPage, items, firstRecord);

        Map<?, ?> trimmedSearch = (Map<?, ?>) service.requirements(
                projectId, "  definitely-not-a-requirement  ", PageRequest.first(10));
        assertTrimmedSearchHasNoMatches(trimmedSearch);

        Map<?, ?> detail = (Map<?, ?>) service.requirement(projectId, requirementId);
        Map<?, ?> detailRecord = (Map<?, ?>) detail.get("requirement");
        assertRequirementDetail(detail, detailRecord, requirementId);

        assertTraceRequirementDepthValidation(service, projectId, requirementId);

        String missingRequirementId = "00000000-0000-7000-8000-000000000000";
        Path unsyncedWorkspace = ApiTestProviders.openSpecWorkspace(Files.createDirectory(tempDirectory.resolve("unsynced-workspace")));
        String unsyncedProjectId = ((Map<?, ?>) registry.registerProject(unsyncedWorkspace.toString()).project())
                .get("projectId").toString();
        assertMissingResourceFailures(service, projectId, missingRequirementId, unsyncedProjectId);
    }

    private void assertFirstPageOfRequirements(Map<?, ?> firstPage, List<?> items, Map<?, ?> firstRecord) {
        assertEquals("", firstPage.get("query"));
        assertEquals(0, firstPage.get("offset"));
        assertEquals(1, firstPage.get("limit"));
        assertEquals(2, firstPage.get("totalMatches"));
        assertEquals(Boolean.TRUE, firstPage.get("hasMore"));
        assertEquals(1, items.size());
        assertEquals("CURRENT", firstRecord.get("temporalState"));
    }

    private void assertTrimmedSearchHasNoMatches(Map<?, ?> trimmedSearch) {
        assertEquals("definitely-not-a-requirement", trimmedSearch.get("query"));
        assertEquals(0, trimmedSearch.get("totalMatches"));
        assertEquals(Boolean.FALSE, trimmedSearch.get("hasMore"));
        assertEquals(List.of(), trimmedSearch.get("items"));
    }

    private void assertRequirementDetail(Map<?, ?> detail, Map<?, ?> detailRecord, String requirementId) {
        assertTrue(detail.containsKey("snapshotId"));
        assertEquals(requirementId, ((Map<?, ?>) detailRecord.get("requirement")).get("id"));
    }

    private void assertTraceRequirementDepthValidation(
            MorpheusRequirementQueryApiService service, String projectId, String requirementId) {
        assertNotNull(service.traceRequirement(projectId, requirementId, 1));
        assertNotNull(service.traceRequirement(projectId, requirementId, MorpheusApiService.MAX_DEPTH));

        ApiFailure tooShallow = assertThrows(
                ApiFailure.class,
                () -> service.traceRequirement(projectId, requirementId, 0));
        assertEquals(400, tooShallow.status());
        assertTrue(tooShallow.getMessage().contains("depth must be between 1 and 20"));

        ApiFailure tooDeep = assertThrows(
                ApiFailure.class,
                () -> service.traceRequirement(projectId, requirementId, MorpheusApiService.MAX_DEPTH + 1));
        assertEquals(400, tooDeep.status());
        assertTrue(tooDeep.getMessage().contains("depth must be between 1 and 20"));
    }

    private void assertMissingResourceFailures(
            MorpheusRequirementQueryApiService service,
            String projectId,
            String missingRequirementId,
            String unsyncedProjectId) {
        ProjectEntityNotFoundException missingRequirement = assertThrows(
                ProjectEntityNotFoundException.class,
                () -> service.requirement(projectId, missingRequirementId));
        assertEquals("requirement not found: " + missingRequirementId, missingRequirement.getMessage());

        String missingProjectId = ProjectSpecificationId.generate().toString();
        ProjectEntityNotFoundException missingProject = assertThrows(
                ProjectEntityNotFoundException.class,
                () -> service.requirements(missingProjectId, "", PageRequest.first(1)));
        assertEquals("project not found: " + missingProjectId, missingProject.getMessage());

        KnowledgeStoreException noActiveSnapshot = assertThrows(
                KnowledgeStoreException.class,
                () -> service.requirements(unsyncedProjectId, "", PageRequest.first(1)));
        assertEquals("project has no ACTIVE snapshot: " + unsyncedProjectId, noActiveSnapshot.getMessage());
    }
}
