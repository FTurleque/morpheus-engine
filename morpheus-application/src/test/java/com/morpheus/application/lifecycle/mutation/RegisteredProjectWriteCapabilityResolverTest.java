package com.morpheus.application.lifecycle.mutation;

import com.morpheus.application.provider.FixedPublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;
import com.morpheus.domain.snapshot.KnowledgeSnapshotState;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** WRITE_CHANGE is granted only when the provider the project was registered with is packaged and declares it. */
class RegisteredProjectWriteCapabilityResolverTest {
    private final ProjectSpecificationId projectId = ProjectSpecificationId.generate();
    private final Projects projects = new Projects();

    @Test
    void anUnregisteredProjectIsDenied() {
        ChangeWriteCapabilityObservation observation = resolver().resolve(projectId);

        assertFalse(observation.writeAllowed());
        assertEquals("Project is not registered", observation.reason());
    }

    @Test
    void aRootThatIsNotAFileCannotBeProbed() {
        projects.entry = Optional.of(new ProjectStoreEntry(
                projectId, new SourceLocator("https", "example.org/repo"), new ProviderId("openspec")));

        ChangeWriteCapabilityObservation observation = resolver(FixedPublishableProvider.writer("openspec"))
                .resolve(projectId);

        assertFalse(observation.writeAllowed());
        assertEquals("WRITE_CHANGE capability cannot be probed for non-file project root: https",
                observation.reason());
    }

    /** A null character is a path on no platform. */
    @Test
    void aRootThatIsNoPathOfThisPlatformCannotBeProbedAndIsNotSaid() {
        projects.entry = Optional.of(new ProjectStoreEntry(
                projectId, new SourceLocator("file", "some\0where"), new ProviderId("openspec")));
        FixedPublishableProvider openspec = FixedPublishableProvider.writer("openspec");

        ChangeWriteCapabilityObservation observation = resolver(openspec).resolve(projectId);

        assertFalse(observation.writeAllowed());
        assertEquals("WRITE_CHANGE capability cannot be probed: the registered project root is not a path of this platform",
                observation.reason());
        assertEquals(List.of(), openspec.probedRoots());
    }

    @Test
    void aProjectWhoseProviderTheLauncherDoesNotPackageIsDeniedByName() {
        projects.entry = Optional.of(new ProjectStoreEntry(
                projectId, SourceLocator.file("workspace"), new ProviderId("gone")));

        ChangeWriteCapabilityObservation observation = resolver(
                FixedPublishableProvider.writer("structured-markdown"), FixedPublishableProvider.writer("openspec"))
                .resolve(projectId);

        assertFalse(observation.writeAllowed());
        assertEquals("WRITE_CHANGE is unavailable: the provider of this project is not packaged by this launcher: gone"
                + "; packaged providers: openspec, structured-markdown", observation.reason());
    }

    @Test
    void aRegisteredProviderThatDoesNotSupportTheWorkspaceAnymoreMeansNoWriteCapability() {
        projects.entry = Optional.of(new ProjectStoreEntry(
                projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));

        ChangeWriteCapabilityObservation observation = resolver(
                FixedPublishableProvider.unsupportedWriter("openspec")).resolve(projectId);

        assertFalse(observation.writeAllowed());
        assertEquals("The provider of this project does not explicitly expose WRITE_CHANGE: openspec",
                observation.reason());
    }

    @Test
    void aRegisteredProviderThatDeclaresNoWriteCapabilityMeansNoWriteCapability() {
        projects.entry = Optional.of(new ProjectStoreEntry(
                projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));

        ChangeWriteCapabilityObservation observation = resolver(FixedPublishableProvider.supporting("openspec"))
                .resolve(projectId);

        assertFalse(observation.writeAllowed());
        assertEquals("The provider of this project does not explicitly expose WRITE_CHANGE: openspec",
                observation.reason());
    }

    @Test
    void anotherWriterPackagedBesideTheRegisteredProviderIsNeitherProbedNorAnAmbiguity() {
        projects.entry = Optional.of(new ProjectStoreEntry(
                projectId, SourceLocator.file("workspace"), new ProviderId("openspec")));
        FixedPublishableProvider openspec = FixedPublishableProvider.writer("openspec");
        FixedPublishableProvider other = FixedPublishableProvider.writer("other");

        ChangeWriteCapabilityObservation observation = resolver(openspec, other).resolve(projectId);

        assertTrue(observation.writeAllowed());
        assertEquals(Optional.of(new ProviderId("openspec")), observation.providerId());
        assertEquals("Provider explicitly exposes WRITE_CHANGE: openspec", observation.reason());
        assertEquals(List.of(Path.of("workspace")), openspec.probedRoots());
        assertEquals(List.of(), other.probedRoots());
    }

    private RegisteredProjectWriteCapabilityResolver resolver(FixedPublishableProvider... providers) {
        return new RegisteredProjectWriteCapabilityResolver(projects, new PublishableProviderCatalog(
                java.util.Arrays.stream(providers).map(provider -> provider.publishedAt(100)).toList()));
    }

    private static final class Projects implements SpecificationKnowledgeStore {
        private Optional<ProjectStoreEntry> entry = Optional.empty();

        @Override public Optional<ProjectStoreEntry> findProject(ProjectSpecificationId id) {
            return entry.filter(project -> project.id().equals(id));
        }

        @Override public void putProject(ProjectStoreEntry project) { throw new UnsupportedOperationException(); }
        @Override public Optional<ProjectStoreEntry> findProjectByRoot(SourceLocator rootLocator) { throw new UnsupportedOperationException(); }
        @Override public List<ProjectStoreEntry> listProjects() { throw new UnsupportedOperationException(); }
        @Override public void putSnapshot(KnowledgeSnapshotMetadata snapshot) { throw new UnsupportedOperationException(); }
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
