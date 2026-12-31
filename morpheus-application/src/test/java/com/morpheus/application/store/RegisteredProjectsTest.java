package com.morpheus.application.store;

import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** An absent project is an entity not found; a registered project that published nothing is a state. */
class RegisteredProjectsTest {
    private final InMemorySnapshotStores stores = new InMemorySnapshotStores();
    private final RegisteredProjects projects = new RegisteredProjects(stores);
    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final ProjectStoreEntry project =
            new ProjectStoreEntry(projectId, SourceLocator.file("workspace"), new ProviderId("openspec"));

    @Test
    void anAbsentProjectIsNotFoundWhateverIsAskedOfIt() {
        ProjectEntityNotFoundException asked =
                assertThrows(ProjectEntityNotFoundException.class, () -> projects.requireProject(projectId));
        ProjectEntityNotFoundException read =
                assertThrows(ProjectEntityNotFoundException.class, () -> projects.requireActiveSnapshot(projectId));

        assertEquals("project not found: " + projectId, asked.getMessage());
        assertEquals("project not found: " + projectId, read.getMessage());
        assertInstanceOf(EntityNotFoundException.class, asked);
    }

    @Test
    void aRegisteredProjectWithoutAnActiveSnapshotIsAStateRefusal() {
        stores.putProject(project);
        stores.putSnapshot(snapshot(KnowledgeSnapshotState.READY));

        assertEquals(project, projects.requireProject(projectId));
        KnowledgeStoreException refused =
                assertThrows(KnowledgeStoreException.class, () -> projects.requireActiveSnapshot(projectId));
        assertEquals("project has no ACTIVE snapshot: " + projectId, refused.getMessage());
    }

    @Test
    void aPublishedProjectAnswersItsActiveSnapshot() {
        stores.putProject(project);
        KnowledgeSnapshotMetadata active = snapshot(KnowledgeSnapshotState.ACTIVE);
        stores.putSnapshot(active);

        assertEquals(active, projects.requireActiveSnapshot(projectId));
    }

    private KnowledgeSnapshotMetadata snapshot(KnowledgeSnapshotState state) {
        return new KnowledgeSnapshotMetadata(KnowledgeSnapshotId.generate(), projectId, Optional.empty(), state,
                Optional.empty(), Instant.parse("2026-12-30T08:00:00Z"));
    }
}
