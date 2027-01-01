package com.morpheus.application.provider;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegisteredWorkspaceTest {
    @TempDir
    Path temp;

    @Test
    void theDirectoryOfAProjectIsItsRootMadeAbsoluteAndNormalized() throws Exception {
        Path workspace = Files.createDirectory(temp.resolve("workspace"));

        assertEquals(workspace.toAbsolutePath().normalize(),
                RegisteredWorkspace.directoryOf(project(SourceLocator.file(temp + "/other/../workspace"))));
    }

    @Test
    void aRootThatIsGoneOrIsNoDirectoryIsRefusedWithoutItsPath() throws Exception {
        Path file = Files.writeString(temp.resolve("a-file"), "not a directory");
        for (Path root : List.of(temp.resolve("never-created"), file)) {
            ProjectStoreEntry project = project(SourceLocator.file(root.toString()));

            RegisteredWorkspaceUnavailableException refused = assertThrows(
                    RegisteredWorkspaceUnavailableException.class, () -> RegisteredWorkspace.directoryOf(project));

            assertEquals("project workspace is no longer a directory: " + project.id(), refused.getMessage());
            assertEquals(project.rootLocator(), refused.registeredRoot());
            assertTrue(refused.directoryGone());
        }
    }

    /** A null character is a path on no platform. */
    @Test
    void aRootThatIsNoPathOfThisPlatformIsGoneAndItsPathIsNotKeptAsTheCause() {
        ProjectStoreEntry project = project(new SourceLocator("file", "some\0where"));

        RegisteredWorkspaceUnavailableException refused = assertThrows(
                RegisteredWorkspaceUnavailableException.class, () -> RegisteredWorkspace.directoryOf(project));

        assertEquals("project workspace is no longer a directory: " + project.id(), refused.getMessage());
        assertNull(refused.getCause());
    }

    @Test
    void aRootThatIsNotLocalIsRefusedByItsSchemeWithoutBeingAdmitted() {
        ProjectStoreEntry project = project(new SourceLocator("git", temp.toString()));
        List<Path> admitted = new ArrayList<>();

        RegisteredWorkspaceUnavailableException refused = assertThrows(RegisteredWorkspaceUnavailableException.class,
                () -> RegisteredWorkspace.directoryOf(project, admitted::add));

        assertEquals("project workspace is not a local directory: " + project.id()
                + " is registered with the scheme git", refused.getMessage());
        assertEquals(project.rootLocator(), refused.registeredRoot());
        assertFalse(refused.directoryGone());
        assertEquals(List.of(), admitted);
    }

    @Test
    void theAdmissionOfTheSurfaceDecidesBeforeTheExistenceOfTheDirectory() throws Exception {
        for (Path root : List.of(Files.createDirectory(temp.resolve("workspace")), temp.resolve("never-created"))) {
            var registered = project(SourceLocator.file(root.toString()));
            Consumer<Path> refusingAll = directory -> {
                throw new IllegalArgumentException("not admitted: " + directory);
            };
            IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                    () -> RegisteredWorkspace.directoryOf(registered, refusingAll));

            assertEquals("not admitted: " + root.toAbsolutePath().normalize(), refused.getMessage());
        }
    }

    private static ProjectStoreEntry project(SourceLocator root) {
        return new ProjectStoreEntry(ProjectSpecificationId.generate(), root, new ProviderId("openspec"));
    }
}
