package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.store.ProjectEntityNotFoundException;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusProjectRegistryApiServiceContractTest {

    @TempDir
    Path tempDirectory;

    @Test
    void preservesRegistryViewsIdempotenceFailuresAndWorkspaceConfinement() throws Exception {
        Path database = tempDirectory.resolve("registry.db");
        Path workspace = ApiTestProviders.openSpecWorkspace(Files.createDirectory(tempDirectory.resolve("workspace")));
        MorpheusProjectRegistryApiService service = new MorpheusProjectRegistryApiService(database, OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());

        assertEquals(List.of(), service.listProjects());

        MorpheusProjectRegistryApiService.RegistrationResult created = service.registerProject(workspace.toString());
        assertTrue(created.created());
        Map<?, ?> createdProject = (Map<?, ?>) created.project();
        // GET /projects lists every registered project, including ones the operator registered locally, so the
        // HTTP view names the workspace instead of locating it. projectId remains the addressable identity.
        assertEquals("workspace", createdProject.get("workspaceName"));
        assertFalse(createdProject.containsKey("workspace"),
                "the HTTP project view must not carry the absolute workspace pathname");
        assertFalse(createdProject.toString().contains(tempDirectory.toString()),
                () -> "the HTTP project view leaked a server location: " + createdProject);
        assertEquals("none", createdProject.get("activeSnapshotId"));
        assertEquals("openspec", createdProject.get("provider"));
        assertEquals(List.of(), createdProject.get("otherProviders"),
                "the registration reports the other providers that support the workspace, none here");
        Map<String, Object> readView = new java.util.LinkedHashMap<>();
        createdProject.forEach((key, value) -> readView.put(key.toString(), value));
        readView.remove("otherProviders");

        MorpheusProjectRegistryApiService.RegistrationResult existing = service.registerProject(workspace.toString());
        assertFalse(existing.created());
        assertEquals(created.project(), existing.project());
        assertEquals(List.of(readView), service.listProjects());
        assertEquals(readView, service.project(createdProject.get("projectId").toString()));

        String missingProjectId = ProjectSpecificationId.generate().toString();
        ProjectEntityNotFoundException missing = assertThrows(
                ProjectEntityNotFoundException.class,
                () -> service.project(missingProjectId));
        assertEquals("project not found: " + missingProjectId, missing.getMessage());

        ApiFailure blank = assertThrows(ApiFailure.class, () -> service.registerProject("  "));
        assertEquals(400, blank.status());
        assertEquals("workspace is required", blank.getMessage());

        ApiFailure nullWorkspace = assertThrows(ApiFailure.class, () -> service.registerProject(null));
        assertEquals(400, nullWorkspace.status());
        assertEquals("workspace is required", nullWorkspace.getMessage());

        Path missingDirectory = tempDirectory.resolve("missing-directory");
        ApiFailure notDirectory = assertThrows(
                ApiFailure.class,
                () -> service.registerProject(missingDirectory.toString()));
        assertEquals(400, notDirectory.status());
        // The rejection echoes what the caller sent, not what the server resolved it to; a relative request would
        // otherwise report the server's working directory back.
        assertEquals(
                "workspace is not a directory: " + missingDirectory,
                notDirectory.getMessage());

        Path allowed = Files.createDirectory(tempDirectory.resolve("allowed"));
        Path outside = Files.createDirectory(tempDirectory.resolve("outside"));
        MorpheusProjectRegistryApiService confined = new MorpheusProjectRegistryApiService(
                tempDirectory.resolve("confined.db"), OperationalRecorder.noop(), Optional.of(AllowedWorkspaceRoots.of(List.of(allowed))), ApiTestProviders.catalog());
        IllegalArgumentException denied = assertThrows(
                IllegalArgumentException.class,
                () -> confined.registerProject(outside.toString()));
        assertTrue(denied.getMessage().contains("outside the server-configured allowed roots"));
    }

    /**
     * The HTTP surface names a workspace; it never locates one.
     *
     * <p>A workspace registered at a filesystem root has no last segment, and the projection used to fall back
     * to the locator itself for exactly those cases -- handing a remote READ caller the absolute pathname the
     * whole projection exists to withhold. The fallback names the shape instead.</p>
     */
    @Test
    void aWorkspaceAtAFilesystemRootIsNamedWithoutBeingLocated() throws Exception {
        Path database = tempDirectory.resolve("roots.db");
        MorpheusProjectRegistryApiService service = new MorpheusProjectRegistryApiService(database, OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("/", MorpheusProjectRegistryApiService.FILESYSTEM_ROOT_WORKSPACE_NAME);
        expected.put("C:\\", MorpheusProjectRegistryApiService.FILESYSTEM_ROOT_WORKSPACE_NAME);
        expected.put("C:/", MorpheusProjectRegistryApiService.FILESYSTEM_ROOT_WORKSPACE_NAME);
        expected.put("//", MorpheusProjectRegistryApiService.FILESYSTEM_ROOT_WORKSPACE_NAME);
        expected.put("/srv/morpheus/private/classified/", "classified");
        expected.put("/srv/morpheus/private/classified", "classified");
        expected.put("C:\\secret\\workspace\\classified", "classified");
        // A two-character last segment that is not a drive, and a colon that is not preceded by a
        // drive letter: neither locates a volume, so both stay names.
        expected.put("/srv/morpheus/ab", "ab");
        expected.put("/srv/morpheus/1:", "1:");

        for (Map.Entry<String, String> entry : expected.entrySet()) {
            String projected = service.workspaceName(new SourceLocator("file", entry.getKey()));
            assertEquals(entry.getValue(), projected,
                    () -> "unexpected workspace name for locator " + entry.getKey());
            assertFalse(projected.contains("/") || projected.contains("\\"),
                    () -> "the workspace name still locates the workspace: " + projected);
        }

        // A scheme that locates nothing is still relayed as it is; one that locates something never is.
        assertEquals("openspec", service.workspaceName(new SourceLocator("synthetic", "openspec")));
        assertEquals("synthetic",
                service.workspaceName(new SourceLocator("synthetic", "/srv/morpheus/private/spec")));
        assertTrue(Files.notExists(database), "naming a workspace must not open the store");
    }

    /**
     * A relative request must not be answered with the resolved absolute path.
     *
     * <p>The server resolves a relative workspace against its own working directory. Reporting the result back
     * would tell a caller where the server runs, which is something it did not supply and cannot reach.</p>
     */
    @Test
    void aRelativeWorkspaceRejectionDoesNotReportTheServersWorkingDirectory() {
        MorpheusProjectRegistryApiService service = new MorpheusProjectRegistryApiService(
                tempDirectory.resolve("relative.db"), OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());

        ApiFailure rejection = assertThrows(
                ApiFailure.class,
                () -> service.registerProject("no-such-relative-workspace"));

        assertEquals(400, rejection.status());
        assertEquals("workspace is not a directory: no-such-relative-workspace", rejection.getMessage());
        assertFalse(rejection.getMessage().contains(Path.of("").toAbsolutePath().toString()),
                () -> "the rejection leaked the server working directory: " + rejection.getMessage());
    }

    /** Windows raises an {@link java.io.IOError} when it resolves a path relative to a drive that is not mounted. */
    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "drive-relative paths exist only on Windows")
    void aWorkspaceRelativeToADriveThatIsNotMountedIsRefusedLikeAnAbsentDirectory() {
        MorpheusProjectRegistryApiService service = new MorpheusProjectRegistryApiService(
                tempDirectory.resolve("drive.db"), OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());
        String workspace = unmountedDrive() + "x";

        ApiFailure rejection = assertThrows(ApiFailure.class, () -> service.registerProject(workspace));

        assertEquals(400, rejection.status());
        assertEquals("workspace is not a directory: " + workspace, rejection.getMessage());
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "drive-relative paths exist only on Windows")
    void aWorkspaceRelativeToTheCurrentDriveIsTheDirectoryItLeadsTo() {
        MorpheusProjectRegistryApiService service = new MorpheusProjectRegistryApiService(
                tempDirectory.resolve("current-drive.db"), OperationalRecorder.noop(), Optional.empty(), ApiTestProviders.catalog());
        Path directory = RepositoryRoot.fixture("openspec-basic");
        Object registered = service.registerProject(directory.toString()).project();

        for (String workspace : relativeToTheCurrentDrive(directory)) {
            MorpheusProjectRegistryApiService.RegistrationResult again = service.registerProject(workspace);

            assertFalse(again.created(), workspace);
            assertEquals(registered, again.project(), workspace);
        }
    }

    /** The same directory, given relative to the current directory of the current drive, then to the root of that drive. */
    private static List<String> relativeToTheCurrentDrive(Path directory) {
        Path current = Path.of("").toAbsolutePath();
        String drive = current.toString().substring(0, 2);
        return List.of(drive + current.relativize(directory), directory.toString().substring(drive.length()));
    }

    /** A drive no volume is mounted on, whatever this machine has. */
    private static String unmountedDrive() {
        List<String> mounted = new ArrayList<>();
        FileSystems.getDefault().getRootDirectories().forEach(root -> mounted.add(root.toString().substring(0, 1)));
        return "ZYXWVUTSRQPONMLKJIHGFED".chars().mapToObj(Character::toString)
                .filter(letter -> !mounted.contains(letter))
                .findFirst().orElseThrow() + ":";
    }
}
