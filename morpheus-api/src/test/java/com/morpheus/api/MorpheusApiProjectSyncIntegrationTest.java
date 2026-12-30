package com.morpheus.api;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.operability.OperationalLogMode;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.operability.OperationalRuntime;
import com.morpheus.application.operability.SuppressedFailureFamily;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.sync.ProjectSyncState;
import com.morpheus.application.sync.SyncPlan;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;
import com.morpheus.store.sqlite.runtime.SqliteOperationRuntime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusApiProjectSyncIntegrationTest {

    @TempDir
    Path tempDirectory;

    private final ApiTestSupport http = new ApiTestSupport();

    @Test
    void registersSyncsQueriesAndReopensEntireHeadlessSurface() {
        Path database = tempDirectory.resolve("morpheus.db");
        Path fixture = RepositoryRoot.fixture("openspec-basic");
        String projectId;
        String requirementId;

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            String registrationBody = "{\"workspace\":" + http.jsonString(fixture.toString()) + "}";
            ApiTestSupport.Response created = http.postJson(server, "/projects", registrationBody);
            assertEquals(201, created.status(), created.body());
            projectId = http.field(created.body(), "projectId");

            ApiTestSupport.Response idempotent = http.postJson(server, "/projects", registrationBody);
            assertEquals(200, idempotent.status(), idempotent.body());
            assertTrue(idempotent.body().contains(projectId));

            ApiTestSupport.Response project = http.get(server, "/projects/" + projectId);
            assertEquals(200, project.status(), project.body());
            assertTrue(project.body().contains("\"activeSnapshotId\":\"none\""));

            ApiTestSupport.Response sync = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(200, sync.status(), sync.body());
            assertTrue(sync.body().contains("\"mode\":\"FULL_REBUILD\""), sync.body());
            assertTrue(sync.body().contains("\"published\":true"), sync.body());
            assertTrue(sync.body().contains("\"requirementCount\":2"), sync.body());

            ApiTestSupport.Response status = http.get(server, "/projects/" + projectId + "/sync-status");
            assertEquals(200, status.status(), status.body());
            assertTrue(status.body().contains("\"state\":\"FRESH\""), status.body());
            assertTrue(status.body().contains("\"lastSuccessfulMode\":\"FULL_REBUILD\""), status.body());

            ApiTestSupport.Response specifications = http.get(server, "/projects/" + projectId + "/specifications");
            assertEquals(200, specifications.status(), specifications.body());
            String specificationId = http.field(specifications.body(), "id");

            ApiTestSupport.Response specification = http.get(
                    server, "/projects/" + projectId + "/specifications/" + specificationId);
            assertEquals(200, specification.status(), specification.body());

            ApiTestSupport.Response specificationContext = http.get(
                    server, "/projects/" + projectId + "/specifications/" + specificationId + "/context");
            assertEquals(200, specificationContext.status(), specificationContext.body());
            assertTrue(specificationContext.body().contains("scenarios"), specificationContext.body());

            ApiTestSupport.Response requirements = http.get(
                    server, "/projects/" + projectId + "/requirements?query=session&limit=50");
            assertEquals(200, requirements.status(), requirements.body());
            assertTrue(requirements.body().contains("session-expiration"), requirements.body());
            requirementId = http.field(requirements.body(), "id");

            ApiTestSupport.Response requirement = http.get(
                    server, "/projects/" + projectId + "/requirements/" + requirementId);
            assertEquals(200, requirement.status(), requirement.body());

            ApiTestSupport.Response trace = http.get(
                    server, "/projects/" + projectId + "/requirements/" + requirementId + "/trace?depth=2");
            assertEquals(200, trace.status(), trace.body());
            assertTrue(trace.body().contains(requirementId), trace.body());

            ApiTestSupport.Response changes = http.get(server, "/projects/" + projectId + "/changes");
            assertEquals(200, changes.status(), changes.body());
            String changeId = http.field(changes.body(), "id");

            assertEquals(200, http.get(server, "/projects/" + projectId + "/changes/" + changeId).status());
            assertEquals(200, http.get(server, "/projects/" + projectId + "/changes/" + changeId + "/constraints").status());
            assertEquals(200, http.get(server, "/projects/" + projectId + "/changes/" + changeId + "/design-decisions").status());
            assertEquals(200, http.get(server, "/projects/" + projectId + "/changes/" + changeId + "/implementation-tasks").status());

            ApiTestSupport.Response acceptance = http.get(
                    server, "/projects/" + projectId + "/changes/" + changeId + "/acceptance-criteria");
            assertEquals(200, acceptance.status(), acceptance.body());
            assertTrue(acceptance.body().contains("\"totalMatches\":0"), acceptance.body());
            assertTrue(acceptance.body().contains("\"items\":[]"), acceptance.body());
            assertTrue(acceptance.body().contains("\"hasMore\":false"), acceptance.body());
            assertFalse(acceptance.body().contains("UNAVAILABLE_IN_NORMALIZED_MODEL"), acceptance.body());

            ApiTestSupport.Response context = http.get(
                    server, "/projects/" + projectId + "/changes/" + changeId + "/context?depth=2");
            assertEquals(200, context.status(), context.body());

            ApiTestSupport.Response lifecycle = http.get(
                    server, "/projects/" + projectId + "/changes/" + changeId + "/status");
            assertEquals(200, lifecycle.status(), lifecycle.body());
            assertTrue(lifecycle.body().contains("UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT"), lifecycle.body());

            ApiTestSupport.Response blockers = http.get(
                    server, "/projects/" + projectId + "/changes/" + changeId + "/blocking-conditions");
            assertEquals(200, blockers.status(), blockers.body());
            assertTrue(blockers.body().contains("unavailableFacts"), blockers.body());

            ApiTestSupport.Response diagnostics = http.get(server, "/projects/" + projectId + "/diagnostics");
            assertEquals(200, diagnostics.status(), diagnostics.body());
            assertTrue(diagnostics.body().contains("get_quality_report"), diagnostics.body());
            assertTrue(diagnostics.body().contains("\"requirementCoverageStatus\":\"MEASURED\""), diagnostics.body());
            assertTrue(diagnostics.body().contains("\"taskCoverageStatus\":"), diagnostics.body());
        }

        try (MorpheusHttpServer reopened = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response projects = http.get(reopened, "/projects");
            assertEquals(200, projects.status(), projects.body());
            assertTrue(projects.body().contains(projectId), projects.body());

            ApiTestSupport.Response requirement = http.get(
                    reopened, "/projects/" + projectId + "/requirements/" + requirementId);
            assertEquals(200, requirement.status(), requirement.body());
            assertTrue(requirement.body().contains(requirementId), requirement.body());
        }
    }

    @Test
    void theDiagnosticsNameTheRequirementWithoutAScenarioAndTheShareThatHasOne() throws IOException {
        Path workspace = Files.createDirectories(tempDirectory.resolve("bare-requirement"));
        Files.createDirectories(workspace.resolve("openspec/specs/session"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n", StandardCharsets.UTF_8);
        Files.writeString(workspace.resolve("openspec/specs/session/spec.md"), """
                # Session Specification

                ## Requirements

                ### Requirement: Expiration
                The system SHALL expire a session.

                #### Scenario: Expire
                - **WHEN** the user is inactive
                - **THEN** the session expires

                ### Requirement: Revocation
                The system SHALL revoke a session.
                """, StandardCharsets.UTF_8);

        try (MorpheusHttpServer server = MorpheusHttpServer.start(
                tempDirectory.resolve("bare-requirement.db"), "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            assertEquals(201, created.status(), created.body());
            String projectId = http.field(created.body(), "projectId");
            ApiTestSupport.Response synced = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(200, synced.status(), synced.body());

            ApiTestSupport.Response diagnostics = http.get(server, "/projects/" + projectId + "/diagnostics");

            assertEquals(200, diagnostics.status(), diagnostics.body());
            assertTrue(diagnostics.body().contains("\"totalScenarios\":1,\"requirementsWithScenario\":1,"
                    + "\"scenarioCoverageRatio\":0.5,\"scenarioCoverageStatus\":\"MEASURED\""), diagnostics.body());
            assertTrue(diagnostics.body().contains("\"REQUIREMENT_WITHOUT_SCENARIO\":1"), diagnostics.body());
            assertTrue(diagnostics.body().contains("\"requirementTitle\":\"Revocation\""), diagnostics.body());
            assertFalse(diagnostics.body().contains("\"requirementTitle\":\"Expiration\""), diagnostics.body());
        }
    }

    @Test
    void aSyncRefusedForInvalidContentIsTheDeclaredConflictThatNamesTheFileRelativeToTheWorkspace()throws IOException {
        Path database = tempDirectory.resolve("invalid-content.db");
        Path workspace = Files.createDirectories(tempDirectory.resolve("untitled-openspec"));
        Files.createDirectories(workspace.resolve("openspec/specs/broken"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n", StandardCharsets.UTF_8);
        Files.writeString(
                workspace.resolve("openspec/specs/broken/spec.md"),
                "## Requirements\n\n### Requirement: Untitled\nThe system SHALL reject an untitled specification.\n",
                StandardCharsets.UTF_8);

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            assertEquals(201, created.status(), created.body());
            String projectId = http.field(created.body(), "projectId");

            ApiTestSupport.Response refused = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, refused.status(), refused.body());
            assertTrue(refused.body().contains("\"code\":\"STATE_CONFLICT\""), refused.body());
            assertTrue(refused.body().contains("provider openspec did not read CURRENT_SPECIFICATIONS=FAILED, "
                    + "REQUIREMENTS=FAILED, SCENARIOS=FAILED"), refused.body());
            assertTrue(refused.body().contains(
                    "openspec/specs/broken/spec.md: OpenSpec specification has no title"), refused.body());
            assertFalse(refused.body().contains(workspace.toString()), refused.body());
        }
    }

    @Test
    void aRegistrationRefusedForAnUnsupportedSchemaSaysWhatWouldMakeItReadable() throws IOException {
        Path database = tempDirectory.resolve("undeclared-parent.db");
        Path workspace = Files.createDirectories(tempDirectory.resolve("undeclared-parent"));
        Files.createDirectories(workspace.resolve("openspec/schemas/detailed-uml"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: detailed-uml\n", StandardCharsets.UTF_8);
        Files.writeString(workspace.resolve("openspec/schemas/detailed-uml/schema.yaml"), "name: detailed-uml\n",
                StandardCharsets.UTF_8);

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response refused = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");

            assertEquals(400, refused.status(), refused.body());
            assertTrue(refused.body().contains("\"code\":\"BAD_REQUEST\""), refused.body());
            assertTrue(refused.body().contains("NO_PROVIDER_FOUND: no packaged provider supports this workspace"),
                    refused.body());
            assertTrue(refused.body().contains("OpenSpec schema 'detailed-uml' is not supported: "
                    + "openspec/schemas/detailed-uml/schema.yaml must declare 'derives: spec-driven'."), refused.body());
            assertFalse(refused.body().contains(workspace.toString()), refused.body());
            assertFalse(http.get(server, "/projects").body().contains("projectId"),
                    "a refused registration persists nothing");
        }
    }

    @Test
    void aSyncRefusedForASchemaThatBecameUnsupportedSaysWhatWouldMakeItReadable() throws IOException {
        Path database = tempDirectory.resolve("became-unsupported.db");
        Path workspace = ApiTestProviders.openSpecWorkspace(
                Files.createDirectories(tempDirectory.resolve("became-unsupported")));

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            assertEquals(201, created.status(), created.body());
            String projectId = http.field(created.body(), "projectId");
            Files.createDirectories(workspace.resolve("openspec/schemas/detailed-uml"));
            Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: detailed-uml\n", StandardCharsets.UTF_8);
            Files.writeString(workspace.resolve("openspec/schemas/detailed-uml/schema.yaml"), "name: detailed-uml\n",
                    StandardCharsets.UTF_8);

            ApiTestSupport.Response refused = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, refused.status(), refused.body());
            assertTrue(refused.body().contains("\"code\":\"STATE_CONFLICT\""), refused.body());
            assertTrue(refused.body().contains("provider openspec returned no content; unread categories "
                    + "CURRENT_SPECIFICATIONS=FAILED"), refused.body());
            assertTrue(refused.body().contains("OpenSpec schema 'detailed-uml' is not supported: "
                    + "openspec/schemas/detailed-uml/schema.yaml must declare 'derives: spec-driven'."), refused.body());
            assertFalse(refused.body().contains(workspace.toString()), refused.body());
        }
    }

    @Test
    void aSyncWhoseChangesCannotBeReadIsRefusedByNameAndLeavesTheActiveSnapshot() throws IOException {
        Path database = tempDirectory.resolve("unreadable-changes.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("unreadable-changes"));
        deleteTree(workspace.resolve("openspec/changes/archive"));

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            String projectId = http.field(created.body(), "projectId");
            ApiTestSupport.Response published = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(200, published.status(), published.body());
            String activeSnapshotId = http.field(published.body(), "snapshotId");

            Files.delete(workspace.resolve("openspec/changes/add-remember-me/proposal.md"));
            ApiTestSupport.Response refused = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, refused.status(), refused.body());
            assertTrue(refused.body().contains("project read is incomplete, nothing was published: provider openspec "
                    + "did not read CHANGES=FAILED, REQUIREMENT_DELTAS=FAILED, CONSTRAINTS=FAILED, "
                    + "DESIGN_DECISIONS=FAILED, IMPLEMENTATION_TASKS=FAILED"), refused.body());
            assertFalse(refused.body().contains(workspace.toString()), refused.body());
            ApiTestSupport.Response project = http.get(server, "/projects/" + projectId);
            assertTrue(project.body().contains(activeSnapshotId), project.body());
        }
    }

    @Test
    void aSyncWhoseArchivedChangeCannotBeReadIsRefusedByNameAndLeavesTheActiveSnapshot() throws IOException {
        Path database = tempDirectory.resolve("unreadable-archive.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("unreadable-archive"));

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            String projectId = http.field(created.body(), "projectId");
            ApiTestSupport.Response published = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(200, published.status(), published.body());
            String activeSnapshotId = http.field(published.body(), "snapshotId");

            Files.delete(workspace.resolve("openspec/changes/archive/legacy-session-warning/proposal.md"));
            ApiTestSupport.Response refused = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, refused.status(), refused.body());
            assertTrue(refused.body().contains("openspec/changes/archive/legacy-session-warning/proposal.md"),
                    refused.body());
            assertFalse(refused.body().contains(workspace.toString()), refused.body());
            ApiTestSupport.Response project = http.get(server, "/projects/" + projectId);
            assertTrue(project.body().contains(activeSnapshotId), project.body());
        }
    }

    private static void deleteTree(Path root) throws IOException {
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    /** The plan of the refused sync is closed: its attempt is recorded once when it is planned, once when it fails. */
    @Test
    void aSyncWhoseScanIsIncompleteClosesItsPlanInFailureAndNamesNoServerLocation() throws IOException {
        Path database = tempDirectory.resolve("incomplete-scan.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("incomplete-scan"));

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            String projectId = http.field(created.body(), "projectId");
            ApiTestSupport.Response published = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(200, published.status(), published.body());
            ProjectSyncState before = syncState(database, projectId);

            Files.move(workspace.resolve("openspec"), workspace.resolve("moved-away"));
            ApiTestSupport.Response refused = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, refused.status(), refused.body());
            assertTrue(refused.body().contains("\"code\":\"STATE_CONFLICT\""), refused.body());
            assertTrue(refused.body().contains("source scan is incomplete: "), refused.body());
            assertTrue(refused.body().contains("SOURCE_ROOT_MISSING"), refused.body());
            assertFalse(refused.body().contains(tempDirectory.getFileName().toString()), refused.body());
            ProjectSyncState after = syncState(database, projectId);
            assertEquals(Optional.of(SyncPlan.FullRebuildReason.SCAN_INCOMPLETE), after.pendingFullRebuildReason());
            assertEquals(before.lastSuccessfulSyncAt(), after.lastSuccessfulSyncAt());
            assertEquals(before.revision() + 2, after.revision(), "the plan of a refused sync is closed in failure");
            ApiTestSupport.Response project = http.get(server, "/projects/" + projectId);
            assertTrue(project.body().contains(http.field(published.body(), "snapshotId")), project.body());
        }
    }

    /**
     * A provider that asks for the continuity of an identity towards a key another identity holds. The refusal is the
     * one of the application, so the answer is the declared conflict and nothing is counted as an internal error.
     */
    @Test
    void aSyncRefusedForAnIdentityCollisionIsTheDeclaredConflictAndLeavesTheActiveSnapshot() throws IOException {
        Path database = tempDirectory.resolve("identity-collision.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("identity-collision"));
        OperationalRuntime runtime = OperationalRuntime.of(OperationalLogMode.OFF);
        AtomicBoolean colliding = new AtomicBoolean();
        SpecificationContentReader openSpec = new OpenSpecSpecificationContentReader();
        SpecificationContentReader claiming = new SpecificationContentReader() {
            @Override
            public ProviderId providerId() {
                return openSpec.providerId();
            }

            @Override
            public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identities) {
                if (colliding.get()) {
                    identities.resolve(providerId(), "requirement", "claimed:first");
                    identities.resolve(providerId(), "requirement", "claimed:second");
                    identities.continueIdentity(providerId(), "requirement", "claimed:first", "claimed:second");
                }
                return openSpec.read(request, identities);
            }
        };
        PublishableProviderCatalog providers = new PublishableProviderCatalog(List.of(new PublishableProvider(
                new OpenSpecSpecificationProvider(), claiming, OpenSpecSpecificationProvider.SOURCE_DIRECTORIES, 0)));

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, runtime, providers)) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            String projectId = http.field(created.body(), "projectId");
            ApiTestSupport.Response published = http.post(server, "/projects/" + projectId + "/sync");
            assertEquals(200, published.status(), published.body());
            colliding.set(true);

            ApiTestSupport.Response refused = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(409, refused.status(), refused.body());
            assertTrue(refused.body().contains("\"code\":\"STATE_CONFLICT\""), refused.body());
            assertTrue(refused.body().contains("external identity key already belongs to another MORPHEUS identity: "),
                    refused.body());
            assertFalse(refused.body().contains(tempDirectory.getFileName().toString()), refused.body());
            assertEquals(0L, runtime.metrics().snapshot().counters()
                    .getOrDefault(SuppressedFailureFamily.HTTP_INTERNAL_ERROR.counter(), 0L));
            ApiTestSupport.Response project = http.get(server, "/projects/" + projectId);
            assertTrue(project.body().contains(http.field(published.body(), "snapshotId")), project.body());
        }
    }

    private static ProjectSyncState syncState(Path database, String projectId) {
        try (SqliteOperationRuntime runtime = SqliteOperationRuntime.open(database, OperationalRecorder.noop())) {
            return runtime.syncState().findSyncState(ProjectSpecificationId.parse(projectId)).orElseThrow();
        }
    }

    @Test
    void aSyncOfAWorkspaceWithoutAnyChangePublishesItsSpecifications() throws IOException {
        Path database = tempDirectory.resolve("no-change.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("no-change"));
        try (var paths = Files.walk(workspace.resolve("openspec/changes"))) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            String projectId = http.field(created.body(), "projectId");

            ApiTestSupport.Response sync = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(200, sync.status(), sync.body());
            assertTrue(sync.body().contains("\"published\":true"), sync.body());
            assertTrue(sync.body().contains("\"requirementCount\":2"), sync.body());
        }
    }

    @Test
    void failedSyncNeverReplacesPreviouslyPublishedActiveSnapshot() throws IOException {
        Path database = tempDirectory.resolve("failure-preservation.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("mutable-openspec"));

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            String registrationBody = "{\"workspace\":" + http.jsonString(workspace.toString()) + "}";
            ApiTestSupport.Response created = http.postJson(server, "/projects", registrationBody);
            assertEquals(201, created.status(), created.body());
            String projectId = http.field(created.body(), "projectId");

            ApiTestSupport.Response firstSync = http.postJson(
                    server, "/projects/" + projectId + "/sync", "{\"revision\":\"good\"}");
            assertEquals(200, firstSync.status(), firstSync.body());
            String activeSnapshotId = http.field(firstSync.body(), "snapshotId");

            Path specificationFile;
            try (var files = Files.walk(workspace.resolve("openspec/specs"))) {
                specificationFile = files
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".md"))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("mutable fixture contains no specification markdown"));
            }
            Files.writeString(
                    specificationFile,
                    "# Broken specification\n\n### Requirement: Missing statement\n",
                    StandardCharsets.UTF_8);

            ApiTestSupport.Response failed = http.postJson(
                    server, "/projects/" + projectId + "/sync", "{\"revision\":\"broken\"}");
            assertTrue(failed.status() >= 400, failed.body());

            ApiTestSupport.Response projectAfterFailure = http.get(server, "/projects/" + projectId);
            assertEquals(200, projectAfterFailure.status(), projectAfterFailure.body());
            assertTrue(projectAfterFailure.body().contains(activeSnapshotId), projectAfterFailure.body());

            ApiTestSupport.Response requirements = http.get(server, "/projects/" + projectId + "/requirements");
            assertEquals(200, requirements.status(), requirements.body());
            assertTrue(requirements.body().contains("\"totalMatches\":2"), requirements.body());

            ApiTestSupport.Response versions = http.get(server, "/projects/" + projectId + "/versions");
            assertEquals(200, versions.status(), versions.body());
            assertTrue(versions.body().contains(activeSnapshotId), versions.body());
            assertTrue(!versions.body().contains("\"snapshotState\":\"RETIRED\""), versions.body());
        }
    }

    /**
     * The sync answer names the requirement a delta file could not normalize, and the fence that was never closed,
     * through the remote-safe projection: this route is reachable by a remote WRITE caller. A title the location
     * predicate refuses ({@code Support TCP / UDP}) is therefore absent from this answer, while the CLI shows it
     * ({@code MorpheusCliTest}); the local projection wired here instead would relay it. Unlike
     * {@code MorpheusProjectSyncDisclosureTest}, nothing here depends on POSIX permissions, so it runs on every platform.
     * The keys of {@code data} are also held to the {@code required} list the contract publishes for {@code SyncResult},
     * which declares {@code additionalProperties: false}.
     */
    @Test
    void aSyncNamesTheRequirementItSkippedWithoutNamingTheServerWorkspace() throws IOException {
        Path database = tempDirectory.resolve("skipped-requirement.db");
        Path workspace = http.copyFixture("openspec-basic", tempDirectory.resolve("unclosed-openspec"));
        Path change = Files.createDirectories(workspace.resolve("openspec/changes/unclosed/specs/auth-session"))
                .getParent().getParent();
        Files.writeString(change.resolve("proposal.md"), """
                # Proposal: Unclosed example

                ## Intent

                Show that a requirement after a fence that is never closed is named.
                """, StandardCharsets.UTF_8);
        Files.writeString(change.resolve("specs/auth-session/spec.md"), """
                # Delta

                ## REMOVED Requirements

                ### Requirement: Legacy session warning

                ```inline``` markers are gone

                ## Notes

                ### Requirement: Keep the audit trail
                The system SHALL keep the audit trail.

                ### Requirement: Support TCP / UDP
                The system SHALL support both transports.
                """, StandardCharsets.UTF_8);

        try (MorpheusHttpServer server = MorpheusHttpServer.start(database, "127.0.0.1", 0, ApiTestProviders.catalog())) {
            ApiTestSupport.Response created = http.postJson(
                    server, "/projects", "{\"workspace\":" + http.jsonString(workspace.toString()) + "}");
            assertEquals(201, created.status(), created.body());
            String projectId = http.field(created.body(), "projectId");

            ApiTestSupport.Response sync = http.post(server, "/projects/" + projectId + "/sync");

            assertEquals(200, sync.status(), sync.body());
            String body = sync.body();
            JsonNode data = JsonMapper.builder().build().readTree(body).get("data");
            List<String> keys = new ArrayList<>();
            data.propertyNames().forEach(keys::add);
            assertEquals(new TreeSet<>(publishedRequired("SyncResult")), new TreeSet<>(keys), body);
            assertEquals(4, data.get("diagnostics").get("items").size(), body);
            assertTrue(body.contains("\"diagnosticCount\":4"), body);
            assertTrue(body.contains("\"message\":\"Requested content was only partially normalized\""), body);
            assertFalse(body.contains("TCP"), "the remote projection must drop a title that reads as a path: " + body);
            assertTrue(body.contains("\"code\":\"PARTIAL_INGESTION\""), body);
            assertTrue(body.contains("\"requirement\":\"Keep the audit trail\""), body);
            assertTrue(body.contains("\"code\":\"UNCLOSED_CODE_FENCE\""), body);
            assertTrue(body.contains("\"source\":\"openspec/changes/unclosed/specs/auth-session/spec.md\""), body);
            assertTrue(body.contains("\"truncated\":false,\"truncationReason\":null"), body);
            assertFalse(body.contains(workspace.toString()), body);
            assertFalse(body.contains(tempDirectory.toString()), body);
        }
    }

    private static List<String> publishedRequired(String schema) throws IOException {
        Path root = RepositoryRoot.locate();
        List<String> lines = Files.readAllLines(root.resolve("docs/developer/reference/openapi/morpheus-v1.yaml"), StandardCharsets.UTF_8);
        int start = lines.indexOf("    " + schema + ":");
        assertTrue(start >= 0, "docs/developer/reference/openapi/morpheus-v1.yaml has no schema " + schema);
        for (int index = start + 1; index < lines.size() && lines.get(index).startsWith("      "); index++) {
            String line = lines.get(index).trim();
            if (line.startsWith("required: [")) {
                return Arrays.stream(line.substring(line.indexOf('[') + 1, line.indexOf(']')).split(","))
                        .map(String::trim)
                        .toList();
            }
        }
        throw new AssertionError(schema + " publishes no required list");
    }
}
