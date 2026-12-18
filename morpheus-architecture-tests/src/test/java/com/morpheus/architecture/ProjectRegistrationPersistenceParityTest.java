package com.morpheus.architecture;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemorySpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The provider a project was registered with, read back through the port, on the memory store and on the SQLite store:
 * both keep it, both leave it as it was when the same project is put again, both refuse another root for an identity
 * and another identity for a root.
 */
class ProjectRegistrationPersistenceParityTest {
    private static final ProviderId REGISTERED = new ProviderId("structured-markdown");
    private static final ProviderId ANOTHER = new ProviderId("openspec");

    @TempDir
    Path tempDir;

    @Test
    void bothStoresKeepTheRegisteredProviderAndReadItBackByIdentityByRootAndInTheList() throws Exception {
        onBothStores(store -> {
            ProjectStoreEntry project = entry("one", REGISTERED);
            store.putProject(project);

            assertEquals(Optional.of(project), store.findProject(project.id()));
            assertEquals(Optional.of(project), store.findProjectByRoot(project.rootLocator()));
            assertEquals(List.of(project), store.listProjects());
            assertEquals(REGISTERED, store.findProject(project.id()).orElseThrow().providerId());
        });
    }

    @Test
    void bothStoresLeaveTheProviderAsItWasWhenTheSameProjectIsPutAgainWithAnother() throws Exception {
        onBothStores(store -> {
            ProjectStoreEntry project = entry("two", REGISTERED);
            store.putProject(project);

            store.putProject(new ProjectStoreEntry(project.id(), project.rootLocator(), ANOTHER));

            assertEquals(REGISTERED, store.findProject(project.id()).orElseThrow().providerId());
        });
    }

    @Test
    void bothStoresRefuseAnotherRootForAnIdentityAndAnotherIdentityForARoot() throws Exception {
        onBothStores(store -> {
            ProjectStoreEntry project = entry("three", REGISTERED);
            store.putProject(project);

            assertThrows(KnowledgeStoreException.class, () -> store.putProject(new ProjectStoreEntry(
                    project.id(), SourceLocator.file("elsewhere"), REGISTERED)));
            assertThrows(KnowledgeStoreException.class, () -> store.putProject(new ProjectStoreEntry(
                    ProjectSpecificationId.generate(), project.rootLocator(), REGISTERED)));
            assertEquals(List.of(project), store.listProjects());
        });
    }

    private void onBothStores(Consumer<SpecificationKnowledgeStore> check) throws Exception {
        check.accept(new MemorySpecificationKnowledgeStore());
        try (SqliteSpecificationKnowledgeStore sqlite = new SqliteSpecificationKnowledgeStore(
                tempDir.resolve("registration-parity.db"))) {
            check.accept(sqlite);
        }
    }

    private static ProjectStoreEntry entry(String name, ProviderId provider) {
        return new ProjectStoreEntry(ProjectSpecificationId.generate(), SourceLocator.file(name), provider);
    }
}
