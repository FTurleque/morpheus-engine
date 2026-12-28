package com.morpheus.application.provider;

import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProjectRegistrationTest {
    private static final Path WORKSPACE = Path.of("workspace").toAbsolutePath().normalize();
    private final Projects projects = new Projects();

    @Test
    void aWorkspaceOnlyOneProviderSupportsIsRegisteredWithThatProvider() {
        ProjectRegistration registration = registration(
                FixedPublishableProvider.supporting("structured-markdown").publishedAt(50),
                FixedPublishableProvider.unsupported("openspec").publishedAt(100));

        ProjectRegistration.Registered registered = registration.register(WORKSPACE);

        assertTrue(registered.created());
        assertEquals(new ProviderId("structured-markdown"), registered.project().providerId());
        assertEquals(List.of(), registered.otherProviders());
        assertEquals(List.of(registered.project()), projects.stored);
    }

    @Test
    void severalSupportingProvidersRegisterTheOneOfHighestPriorityAndNameTheOthers() {
        ProjectRegistration registration = registration(
                FixedPublishableProvider.supporting("structured-markdown").publishedAt(50),
                FixedPublishableProvider.supporting("openspec").publishedAt(100));

        ProjectRegistration.Registered registered = registration.register(WORKSPACE);

        assertEquals(new ProviderId("openspec"), registered.project().providerId());
        assertEquals(List.of(new ProviderId("structured-markdown")), registered.otherProviders());
    }

    @Test
    void theHighestPriorityDecidesNotTheOrderOfTheIdentifiers() {
        ProjectRegistration registration = registration(
                FixedPublishableProvider.supporting("a-low").publishedAt(1),
                FixedPublishableProvider.supporting("z-high").publishedAt(9));

        assertEquals(new ProviderId("z-high"), registration.register(WORKSPACE).project().providerId());
    }

    @Test
    void theHighestPriorityDecidesNotTheCapabilitiesAProviderDeclares() {
        ProjectRegistration registration = registration(
                FixedPublishableProvider.writer("more-capable").publishedAt(50),
                FixedPublishableProvider.supporting("higher-priority").publishedAt(100));

        ProjectRegistration.Registered registered = registration.register(WORKSPACE);

        assertEquals(new ProviderId("higher-priority"), registered.project().providerId());
        assertEquals(List.of(new ProviderId("more-capable")), registered.otherProviders());
    }

    @Test
    void aWorkspaceNoProviderSupportsIsRefusedUnderItsCodeAndNothingIsPersisted() {
        ProjectRegistration registration = registration(
                FixedPublishableProvider.unsupported("structured-markdown").publishedAt(50),
                FixedPublishableProvider.unsupported("openspec").publishedAt(100));

        ProviderRegistrationRefusedException refused = assertThrows(
                ProviderRegistrationRefusedException.class, () -> registration.register(WORKSPACE));

        assertEquals("NO_PROVIDER_FOUND: no packaged provider supports this workspace"
                + "; packaged providers: openspec, structured-markdown",
                refused.getMessage());
        assertEquals(List.of(), projects.stored);
    }

    @Test
    void aCatalogThatPackagesNoProviderRefusesEveryWorkspace() {
        ProjectRegistration registration = new ProjectRegistration(projects, PublishableProviderCatalog.none());

        ProviderRegistrationRefusedException refused = assertThrows(
                ProviderRegistrationRefusedException.class, () -> registration.register(WORKSPACE));

        assertEquals("NO_PROVIDER_FOUND: no packaged provider supports this workspace; packaged providers: none",
                refused.getMessage());
        assertEquals(List.of(), projects.stored);
    }

    @Test
    void providersOfTheSameHighestPriorityAreRefusedNamedAndNothingIsPersisted() {
        ProjectRegistration registration = registration(
                FixedPublishableProvider.supporting("alpha").publishedAt(70),
                FixedPublishableProvider.supporting("beta").publishedAt(70),
                FixedPublishableProvider.supporting("gamma").publishedAt(10));

        ProviderRegistrationRefusedException refused = assertThrows(
                ProviderRegistrationRefusedException.class, () -> registration.register(WORKSPACE));

        assertTrue(refused.getMessage().startsWith(DiagnosticCode.MULTIPLE_PROVIDER_MATCHES.name()),
                refused.getMessage());
        assertTrue(refused.getMessage().contains("alpha, beta"), refused.getMessage());
        assertFalse(refused.getMessage().contains("gamma"), refused.getMessage());
        assertEquals(List.of(), projects.stored);
    }

    @Test
    void aRootThatIsAlreadyRegisteredAnswersItsProjectAndItsProviderWhateverTheCatalogSaysNow() {
        registration(FixedPublishableProvider.supporting("structured-markdown").publishedAt(50)).register(WORKSPACE);
        ProjectStoreEntry first = projects.stored.getFirst();

        ProjectRegistration.Registered again = registration(
                FixedPublishableProvider.supporting("openspec").publishedAt(100),
                FixedPublishableProvider.supporting("structured-markdown").publishedAt(50)).register(WORKSPACE);

        assertFalse(again.created());
        assertEquals(first, again.project());
        assertEquals(List.of(new ProviderId("openspec")), again.otherProviders());
        assertEquals(List.of(first), projects.stored);
    }

    @Test
    void aRootThatIsAlreadyRegisteredIsNeverRefusedForWhatTheCatalogSupportsNow() {
        registration(FixedPublishableProvider.supporting("openspec").publishedAt(100)).register(WORKSPACE);
        ProjectStoreEntry first = projects.stored.getFirst();

        ProjectRegistration.Registered again = registration(
                FixedPublishableProvider.unsupported("openspec").publishedAt(100)).register(WORKSPACE);

        assertFalse(again.created());
        assertEquals(first, again.project());
        assertEquals(List.of(), again.otherProviders());
    }

    private ProjectRegistration registration(PublishableProvider... providers) {
        return new ProjectRegistration(projects, new PublishableProviderCatalog(List.of(providers)));
    }

    private static final class Projects implements SpecificationKnowledgeStore {
        private final List<ProjectStoreEntry> stored = new ArrayList<>();

        @Override public void putProject(ProjectStoreEntry project) { stored.add(project); }

        @Override public Optional<ProjectStoreEntry> findProject(ProjectSpecificationId id) {
            return stored.stream().filter(project -> project.id().equals(id)).findFirst();
        }

        @Override public Optional<ProjectStoreEntry> findProjectByRoot(SourceLocator rootLocator) {
            return stored.stream().filter(project -> project.rootLocator().equals(rootLocator)).findFirst();
        }

        @Override public List<ProjectStoreEntry> listProjects() { return List.copyOf(stored); }
        @Override public void putSnapshot(KnowledgeSnapshotMetadata snapshot) { throw new KnowledgeStoreException("unused"); }
        @Override public Optional<KnowledgeSnapshotMetadata> findSnapshot(KnowledgeSnapshotId id) { throw new UnsupportedOperationException(); }
        @Override public Optional<KnowledgeSnapshotMetadata> activeSnapshot(ProjectSpecificationId id) { throw new UnsupportedOperationException(); }
        @Override public KnowledgeSnapshotMetadata transitionSnapshotState(
                KnowledgeSnapshotId id, KnowledgeSnapshotState from, KnowledgeSnapshotState to) {
            throw new UnsupportedOperationException();
        }
        @Override public KnowledgeSnapshotMetadata activateSnapshot(
                KnowledgeSnapshotId id, Optional<KnowledgeSnapshotId> expected) {
            throw new UnsupportedOperationException();
        }
    }
}
