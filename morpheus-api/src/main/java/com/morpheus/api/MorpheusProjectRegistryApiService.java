package com.morpheus.api;

import com.morpheus.api.transport.ApiFailure;
import com.morpheus.api.transport.BoundaryFailureMessage;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.payload.PublicPayloads;
import com.morpheus.application.provider.ProjectRegistration;
import com.morpheus.application.provider.ProviderRegistrationRefusedException;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

import java.lang.Object;
import java.lang.String;
import java.io.IOError;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Owns project registry orchestration and project registry API views. */
public final class MorpheusProjectRegistryApiService {
    /** What a workspace registered at a filesystem root is called: it names the shape, and locates nothing. */
    static final String FILESYSTEM_ROOT_WORKSPACE_NAME = "filesystem-root";

    private final Path databasePath;
    private final OperationalRecorder recorder;
    private final Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots;
    private final PublishableProviderCatalog providers;

    MorpheusProjectRegistryApiService(
            Path databasePath,
            OperationalRecorder recorder,
            Optional<AllowedWorkspaceRoots> allowedWorkspaceRoots,
            PublishableProviderCatalog providers) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.allowedWorkspaceRoots = Objects.requireNonNull(allowedWorkspaceRoots, "allowedWorkspaceRoots");
        this.providers = Objects.requireNonNull(providers, "providers");
    }

    public List<Map<String, Object>> listProjects() {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            return runtime.snapshots().listProjects().stream()
                    .map(project -> project(runtime, project))
                    .toList();
        }
    }

    public RegistrationResult registerProject(String workspace) {
        Path path = allowedWorkspaceRoots
                .map(policy -> policy.requireAllowedDirectory(workspace))
                .orElseGet(() -> existingDirectory(workspace));
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            ProjectRegistration.Registered registered;
            try {
                registered = new ProjectRegistration(runtime.snapshots(), providers).register(path);
            } catch (ProviderRegistrationRefusedException refused) {
                throw ApiFailure.badRequest(BoundaryFailureMessage.safe(refused));
            }
            Map<String, Object> view = new LinkedHashMap<>(project(runtime, registered.project()));
            view.put("otherProviders", registered.otherProviders().stream().map(ProviderId::value).toList());
            return new RegistrationResult(Collections.unmodifiableMap(view), registered.created());
        }
    }

    public Map<String, Object> project(String projectIdValue) {
        ProjectSpecificationId projectId = ProjectSpecificationId.parse(projectIdValue);
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            ProjectStoreEntry entry = runtime.projects().requireProject(projectId);
            return project(runtime, entry);
        }
    }

    /**
     * The HTTP surface names a project's workspace; it does not locate it.
     *
     * <p>{@code GET /projects} lists every registered project, including ones registered locally by the operator,
     * so a remote READ caller would otherwise learn absolute pathnames it never supplied and cannot reach. The
     * workspace name is what distinguishes projects to a human, and {@code projectId} remains the identity every
     * other route is addressed by. The CLI renders its own view and keeps the full pathname, which is what an
     * operator passes back to {@code --workspace}.</p>
     */
    private Map<String, Object> project(ApiRuntime runtime, ProjectStoreEntry entry) {
        Map<String, Object> result = new LinkedHashMap<>(
                PublicPayloads.projectWithoutLocation(entry.id(), entry.providerId()));
        result.put("workspaceName", workspaceName(entry.rootLocator()));
        result.put(
                "activeSnapshotId",
                runtime.snapshots().activeSnapshot(entry.id()).map(snapshot -> snapshot.id().toString()).orElse("none"));
        return Collections.unmodifiableMap(result);
    }

    /**
     * The last segment of a file locator. Another scheme is relayed only when it locates nothing.
     *
     * <p>A workspace registered at a filesystem root has no last segment: {@code /} and a Windows drive root
     * leave nothing after the final separator. Falling back to the locator there handed a remote caller the
     * very pathname this projection exists to withhold, so the fallback is a name that locates nothing. The
     * result is checked before it leaves, because a locator shape nobody anticipated must fail closed too.</p>
     */
    String workspaceName(SourceLocator locator) {
        if (!"file".equals(locator.scheme())) {
            return ServerLocationDisclosure.isSafeToRelay(locator.value()) ? locator.value() : locator.scheme();
        }
        String normalized = locator.value().replace('\\', '/');
        while (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        int lastSeparator = normalized.lastIndexOf('/');
        String name = lastSeparator < 0 ? normalized : normalized.substring(lastSeparator + 1);
        if (name.isBlank() || isDriveDesignator(name) || !ServerLocationDisclosure.isSafeToRelay(name)) {
            return FILESYSTEM_ROOT_WORKSPACE_NAME;
        }
        return name;
    }

    /**
     * A drive root leaves a designator rather than nothing: {@code C:\} strips to {@code C:}, which passes a
     * blank check and still tells a caller which volume the server keeps the workspace on.
     */
    private static boolean isDriveDesignator(String candidate) {
        return candidate.length() == 2
                && candidate.charAt(1) == ':'
                && Character.isLetter(candidate.charAt(0));
    }

    private Path existingDirectory(String workspace) {
        if (workspace == null || workspace.isBlank()) {
            throw ApiFailure.badRequest("workspace is required");
        }
        Path path;
        try {
            path = Path.of(workspace).toAbsolutePath().normalize();
        } catch (RuntimeException failure) {
            throw ApiFailure.badRequest("workspace is not a valid path: " + workspace);
        } catch (IOError driveNotMounted) {
            // Windows resolves Q:x against the current directory of drive Q.
            throw ApiFailure.badRequest("workspace is not a directory: " + workspace);
        }
        if (!Files.isDirectory(path)) {
            // Echo what the caller sent, not what the server resolved it to: a relative request would otherwise
            // report the server's working directory back. This branch runs only when no allowed-roots policy is
            // configured, so it is not reachable from a remote caller today -- and stays safe if that changes.
            throw ApiFailure.badRequest("workspace is not a directory: " + workspace);
        }
        return path;
    }

    public record RegistrationResult(Object project, boolean created) {
        public RegistrationResult {
            Objects.requireNonNull(project, "project");
        }
    }
}
