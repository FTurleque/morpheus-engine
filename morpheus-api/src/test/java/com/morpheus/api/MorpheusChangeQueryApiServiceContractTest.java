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

class MorpheusChangeQueryApiServiceContractTest {

    @TempDir
    Path tempDirectory;

    @Test
    void preservesChangeReadsSubresourcesContextValidationAndCompatibilityPagination() throws Exception {
        Path database = tempDirectory.resolve("change-query-service.db");
        Path fixture = RepositoryRoot.fixture("openspec-basic");
        MorpheusProjectRegistryApiService registry = new MorpheusProjectRegistryApiService(database, OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());
        String projectId = ((Map<?, ?>) registry.registerProject(fixture.toString()).project()).get("projectId").toString();
        MorpheusChangeQueryApiService service = new MorpheusChangeQueryApiService(database, OperationalRecorder.noop());

        KnowledgeStoreException noActiveSnapshot = assertThrows(
                KnowledgeStoreException.class,
                () -> service.listChanges(projectId, false, PageRequest.first(1)));
        assertEquals("project has no ACTIVE snapshot: " + projectId, noActiveSnapshot.getMessage());

        String missingProjectId = ProjectSpecificationId.generate().toString();
        ProjectEntityNotFoundException missingProject = assertThrows(
                ProjectEntityNotFoundException.class,
                () -> service.listChanges(missingProjectId, false, PageRequest.first(1)));
        assertEquals("project not found: " + missingProjectId, missingProject.getMessage());

        new MorpheusProjectSyncApiService(database, OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog()).sync(projectId, Optional.of("changes-r1"));

        Map<?, ?> changes = (Map<?, ?>) service.listChanges(projectId, false, PageRequest.first(1));
        assertEquals(1, changes.get("totalMatches"));
        assertEquals(1, ((List<?>) changes.get("items")).size());
        Map<?, ?> listedChange = (Map<?, ?>) ((List<?>) changes.get("items")).getFirst();
        String changeId = listedChange.get("id").toString();

        Map<?, ?> detail = (Map<?, ?>) service.change(projectId, changeId);
        assertEquals(changeId, ((Map<?, ?>) detail.get("change")).get("id"));

        Map<?, ?> constraints = (Map<?, ?>) service.constraints(projectId, changeId, PageRequest.first(1));
        assertEquals(2, constraints.get("totalMatches"));
        assertEquals(Boolean.TRUE, constraints.get("hasMore"));
        assertEquals(1, ((List<?>) constraints.get("items")).size());

        Map<?, ?> compatibilityAcceptance = (Map<?, ?>) service.acceptanceCriteria(projectId, changeId);
        assertEquals(MorpheusApiService.MAX_LIMIT, compatibilityAcceptance.get("limit"));
        Map<?, ?> pagedAcceptance = (Map<?, ?>) service.acceptanceCriteria(projectId, changeId, new PageRequest(1, 1));
        assertEquals(1, pagedAcceptance.get("offset"));
        assertEquals(1, pagedAcceptance.get("limit"));

        Map<?, ?> decisions = (Map<?, ?>) service.designDecisions(projectId, changeId, PageRequest.first(1));
        assertEquals(2, decisions.get("totalMatches"));
        assertEquals(Boolean.TRUE, decisions.get("hasMore"));
        assertEquals(1, ((List<?>) decisions.get("items")).size());

        Map<?, ?> tasks = (Map<?, ?>) service.implementationTasks(projectId, changeId, PageRequest.first(1));
        assertEquals(8, tasks.get("totalMatches"));
        assertEquals(Boolean.TRUE, tasks.get("hasMore"));
        assertEquals(1, ((List<?>) tasks.get("items")).size());

        assertNotNull(service.changeContext(projectId, changeId, 1));
        assertNotNull(service.changeContext(projectId, changeId, MorpheusApiService.MAX_DEPTH));

        ApiFailure tooShallow = assertThrows(
                ApiFailure.class,
                () -> service.changeContext(projectId, changeId, 0));
        assertEquals(400, tooShallow.status());
        assertTrue(tooShallow.getMessage().contains("depth must be between 1 and 20"));

        ApiFailure tooDeep = assertThrows(
                ApiFailure.class,
                () -> service.changeContext(projectId, changeId, MorpheusApiService.MAX_DEPTH + 1));
        assertEquals(400, tooDeep.status());
        assertTrue(tooDeep.getMessage().contains("depth must be between 1 and 20"));

        String missingChangeId = "00000000-0000-7000-8000-000000000000";
        ProjectEntityNotFoundException missingChange = assertThrows(
                ProjectEntityNotFoundException.class,
                () -> service.change(projectId, missingChangeId));
        assertEquals("change not found: " + missingChangeId, missingChange.getMessage());

        ProjectEntityNotFoundException missingContext = assertThrows(
                ProjectEntityNotFoundException.class,
                () -> service.changeContext(projectId, missingChangeId, 1));
        assertEquals("change not found: " + missingChangeId, missingContext.getMessage());

        Path unsyncedWorkspace = ApiTestProviders.openSpecWorkspace(Files.createDirectory(tempDirectory.resolve("unsynced-workspace")));
        String unsyncedProjectId = ((Map<?, ?>) registry.registerProject(unsyncedWorkspace.toString()).project())
                .get("projectId").toString();
        KnowledgeStoreException unsyncedDetail = assertThrows(
                KnowledgeStoreException.class,
                () -> service.change(unsyncedProjectId, changeId));
        assertEquals("project has no ACTIVE snapshot: " + unsyncedProjectId, unsyncedDetail.getMessage());
    }
}
