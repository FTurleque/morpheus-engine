package com.morpheus.architecture.m26;

import com.morpheus.architecture.AccessRules;
import com.morpheus.architecture.ProductionSources;
import com.morpheus.architecture.RepositoryRoot;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.morpheus.architecture.ClassesOfASource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameContaining;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RemoteServerArchitectureTest {

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus.api");

    @Test
    void domainAndApplicationDoNotDependOnRemoteServerAdapters() {
        var classes = new ClassFileImporter().importPackages("com.morpheus");
        noClasses()
                .that().resideInAnyPackage("..domain..", "..application..")
                .should().dependOnClassesThat().resideInAnyPackage("..cli..", "..api..")
                .check(classes);
    }

    /**
     * The remote backup response identifies the backup; it does not locate it.
     *
     * <p>The backup directory is server-configured and restore is {@code EXPLICITLY_OFFLINE_ONLY}, so a remote
     * ADMIN has no use for the absolute pathname. The local CLI keeps it, because an operator passes it straight
     * back to {@code server backup verify --file}.</p>
     */
    @Test
    void remoteBackupResponseNamesTheFileWhileTheLocalCliKeepsThePathname() throws IOException {
        Path root = RepositoryRoot.locate();
        String remoteServer = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteHttpServer"));
        String cli = Files.readString(ProductionSources.mainSource("morpheus-cli", "MorpheusServerCli"));
        String openApi = Files.readString(root.resolve("docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml"));

        assertTrue(remoteServer.contains("view.put(\"fileName\", fileNameOf(backup.path()))"),
                "the remote backup view must project the backup to its file name");
        assertFalse(remoteServer.contains("view.put(\"path\", backup.path().toString())"),
                "the remote backup view must not expose the server's absolute backup pathname");
        assertTrue(cli.contains("view.put(\"path\", backup.path().toString())"),
                "the local CLI backup view must keep the pathname an operator passes back to --file");
        assertTrue(openApi.contains("required: [fileName, bytes, sha256, schemaVersion, integrityOk]"),
                "the remote OpenAPI backup schema must require fileName rather than path");
    }

    /**
     * Every HTTP surface that reports a server-side location must name it rather than locate it.
     *
     * <p>These three were found one after another and share a cause: an internal model carrying an absolute
     * pathname was rendered straight onto a response that a remote role can read. The CLI keeps the pathname in
     * each case, which is where an operator acts on it.</p>
     */
    @Test
    void httpSurfacesNameServerSideLocationsWhileTheCliKeepsThem() throws IOException {
        Path root = RepositoryRoot.locate();
        String projects = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusProjectRegistryApiService"));
        String integrations = Files.readString(ProductionSources.mainSource("morpheus-api", "IntegrationStatusViews"));
        String cli = Files.readString(ProductionSources.mainSource("morpheus-cli", "MorpheusProjectCli"));
        String integrationProjection = Files.readString(root.resolve(
                "morpheus-application/src/main/java/com/morpheus/application/context/IntegrationStatusDisclosure.java"));

        assertTrue(projects.contains("result.put(\"workspaceName\", workspaceName(entry.rootLocator()))"),
                "the HTTP project view must name the workspace");
        assertFalse(projects.contains("result.put(\"workspace\", entry.rootLocator().value())"),
                "the HTTP project view must not expose the absolute workspace pathname");
        assertTrue(projects.contains("PublicPayloads.projectWithoutLocation("),
                "the HTTP project view must start from the shape that names no location");
        assertFalse(projects.contains("PublicPayloads.project("),
                "the HTTP project view must not use the shape that names the workspace pathname");
        String payloads = Files.readString(ProductionSources.mainSource("morpheus-application", "PublicPayloads"));
        assertTrue(cli.contains("PublicPayloads.project(project.id(), project.rootLocator(), project.providerId())")
                        && payloads.contains("new ProjectPayload(id.toString(), root.value(), provider.value())"),
                "the local CLI must keep the workspace pathname an operator passes back to --workspace");

        assertTrue(integrations.contains("IntegrationStatusDisclosure.project("),
                "the integration view must go through the shared status projection");
        assertTrue(integrationProjection.contains("LOCATION_KEYS"),
                "integration launch locations must be reported as configured rather than named");
        assertTrue(integrationProjection.contains("ServerLocationDisclosure.namesAServerLocation"),
                "the integration projection must consult the shared boundary predicate");

        String policy = Files.readString(root.resolve(
                "morpheus-application/src/main/java/com/morpheus/application/security/ServerLocationDisclosure.java"));
        assertTrue(policy.contains("public static boolean isSafeToRelay("),
                "the boundary predicate must stay shared rather than duplicated per adapter");
    }

    /**
     * A response bound equal to the current schema version silently rots into rejecting valid responses at the
     * next migration, so the published ceiling must stay strictly above the normative constant.
     */
    @Test
    void remoteBackupSchemaCeilingCannotRotBelowTheSupportedSchemaVersion() throws IOException {
        Path root = RepositoryRoot.locate();
        String manager = Files.readString(root.resolve(
                "morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteSchemaManager.java"));
        Matcher declaration = Pattern.compile("SUPPORTED_SCHEMA_VERSION\\s*=\\s*(\\d+)").matcher(manager);
        assertTrue(declaration.find(), "SqliteSchemaManager must declare SUPPORTED_SCHEMA_VERSION");
        int supported = Integer.parseInt(declaration.group(1));

        String openApi = Files.readString(root.resolve("docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml"));
        Matcher ceiling = Pattern.compile("schemaVersion:\\s*\\R\\s*type: integer\\s*\\R\\s*minimum: \\d+\\s*\\R\\s*maximum: (\\d+)")
                .matcher(openApi);
        assertTrue(ceiling.find(), "the remote OpenAPI must bound the reported schemaVersion");
        assertTrue(Integer.parseInt(ceiling.group(1)) > supported,
                () -> "the published schemaVersion ceiling " + ceiling.group(1)
                        + " must stay above SUPPORTED_SCHEMA_VERSION " + supported);
    }

    @Test
    void remoteSurfaceManifestKeepsAdministrativeAndRemoteBoundariesExplicit() throws IOException {
        String manifest = Files.readString(RepositoryRoot.locate().resolve("contracts/public-surfaces.tsv"));

        assertTrue(manifest.contains("server.status\tREAD\tEXPLICITLY_REMOTE_ONLY\tEXPLICITLY_NOT_EXPOSED\tGET /api/v1/server/status"));
        assertTrue(manifest.contains("server.identity.revoke\tWRITE\tserver identity revoke\tEXPLICITLY_NOT_EXPOSED\tEXPLICITLY_LOCAL_ONLY"));
        assertTrue(manifest.contains("server.backup.create\tWRITE\tserver backup create\tEXPLICITLY_NOT_EXPOSED\tPOST /api/v1/server/backups"));
        assertTrue(manifest.contains("server.restore\tWRITE\tserver restore --confirm\tEXPLICITLY_NOT_EXPOSED\tEXPLICITLY_OFFLINE_ONLY"));
        assertTrue(manifest.contains("provider.plugins.probe\tWRITE\tprovider-plugins probe\tEXPLICITLY_NOT_EXPOSED\tPOST /api/v1/provider-plugins/probe"));
        assertTrue(manifest.contains(
                "server.identity.migrate-legacy\tWRITE\tserver identity migrate-legacy\tEXPLICITLY_NOT_EXPOSED\tEXPLICITLY_LOCAL_ONLY"));
    }

    /**
     * The three-field identity entry stays valid input, and leaving it behind stays an explicit operator act.
     *
     * <p>Expiring a credential nobody asked to change is how a remote server locks its own administrators out,
     * so the compatibility must not decay into an implicit conversion -- and the way out must not decay into
     * something that rotates tokens, which would break every client at once instead of giving them a deadline.</p>
     */
    @Test
    void leavingTheNonExpiringIdentityFormatStaysExplicitAndNeverRotatesTokens() throws IOException {
        Path root = RepositoryRoot.locate();
        String identityFile = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteIdentityFile"));
        String serverCli = Files.readString(ProductionSources.mainSource("morpheus-cli", "MorpheusServerCli"));
        String guide = Files.readString(root.resolve("docs/user/TEAM_REMOTE_SERVER.md"));

        assertTrue(identityFile.contains("public static LegacyMigration migrateLegacyExpiry("),
                "an operable way out of non-expiring identities must exist");
        assertTrue(identityFile.contains("requireAdministratorOutliving(updated, expiry)"),
                "the migration must refuse to schedule an ADMIN lockout");
        assertTrue(identityFile.contains("Mutation.EXPIRY_MIGRATED"),
                "the migration must leave secret-free audit evidence");
        assertFalse(identityFile.contains("newCredential(normalizedPrincipal, identity.role()"),
                "the migration must never rotate token material");

        assertTrue(serverCli.contains("\"migrate-legacy\" -> identityMigrateLegacy(parsed, out)"));
        assertTrue(serverCli.contains("view.put(\"nonExpiringIdentities\", nonExpiring);"),
                "the listing must keep non-expiring identities visible to an operator");
        assertTrue(serverCli.contains("view.put(\"tokensRotated\", false);"));

        assertTrue(guide.contains("server identity migrate-legacy"),
                "the operator guide must document the way out");
        assertTrue(guide.contains("**Le format à trois champs reste supporté.** Le retirer est une évolution explicitement incompatible"),
                "the guide must keep saying the historical format is still supported, and that removing it is a break");
    }

    @Test
    void remoteOpenApiRequiresBearerAuthenticationAndPluginIntegrityPin() throws IOException {
        String openApi = Files.readString(RepositoryRoot.locate().resolve("docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml"));

        assertTrue(openApi.contains("scheme: bearer"));
        assertTrue(openApi.contains("/server/status:"));
        assertTrue(openApi.contains("/server/backups:"));
        assertTrue(openApi.contains("/provider-plugins/probe:"));
        assertTrue(openApi.contains("name: sha256"));
        assertTrue(openApi.contains("required: true"));
    }

    @Test
    void remoteOpenApiKeepsOfflineRestorePrivateAndPublicLimitsBounded() throws IOException {
        String openApi = Files.readString(RepositoryRoot.locate().resolve("docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml"));

        assertFalse(openApi.contains("/server/restore"));
        assertTrue(openApi.contains("maximum: 512"));
        assertTrue(openApi.contains("maxProxyResponseBytes"));
        assertTrue(openApi.contains("maxProxyInFlightBytes"));
        assertTrue(openApi.contains("maxConcurrentBufferedProxyResponses"));
    }

    @Test
    void remoteRuntimeStateStaysExtractedAndPolicyFree() throws IOException {
        String server = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteHttpServer"));
        String runtime = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteRuntimeState"));

        assertTrue(server.contains("private final MorpheusRemoteRuntimeState runtime;"));
        assertFalse(server.contains("class RuntimeState"));
        assertTrue(runtime.contains("final class MorpheusRemoteRuntimeState"));
        assertFalse(runtime.contains("MorpheusRemoteIdentityFile"),
                "the remote runtime state names no identity file: it holds no credential, and a constant of the "
                + "file would be inlined where no rule sees it");
    }

    /**
     * A remote mutation holds its privileged slot for as long as the facade waits for it, up to the writes'
     * upstream deadline. An operator must be able to see that: the privileged gauge and the age of the oldest
     * privileged operation are the difference between a busy facade and a slow one, and they must not rot back into
     * an aggregate request count that also moves with ordinary read traffic.
     */
    @Test
    void remoteStatusExposesPrivilegedOccupancyAndIsServedOutsideTheRequestBudget() throws IOException {
        String server = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteHttpServer"));
        String runtime = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteRuntimeState"));

        assertTrue(runtime.contains("activePrivilegedRequests"),
                "remote status must expose how many privileged operations are in flight");
        assertTrue(runtime.contains("maxConcurrentPrivilegedRequests"));
        assertTrue(runtime.contains("oldestActivePrivilegedRequestMillis"),
                "remote status must expose the age of the longest-running privileged operation");
        assertTrue(runtime.contains("throttledPrivilegedRequests"));

        assertTrue(server.contains("private final Semaphore observabilityConcurrency;"),
                "the status lane must be bounded on its own semaphore");
        assertTrue(server.contains("static int observabilityConcurrencyLimit(int maxConcurrentRequests)"));
        // The gauge entry is still created exactly when the slot is taken and returned exactly when it is given
        // back; acquisition simply moved into a method that returns the ticket. The flag that used to sit beside
        // the ticket is now forbidden outright, because a boolean and a semaphore can disagree and a ticket that
        // is only ever zero or issued cannot.
        assertTrue(server.contains("privilegedTicket = acquirePrivilegedTicket("));
        assertTrue(server.contains("return runtime.privilegedRequestStarted();"));
        assertTrue(server.contains("runtime.privilegedRequestFinished(privilegedTicket);"),
                "every privileged slot must be given back with its gauge entry");
        assertFalse(server.contains("boolean privilegedSlot"),
                "the privileged slot must be tracked by its ticket alone, never by a parallel flag");
        assertTrue(server.contains("recordThrottledPrivilegedRequest()"));
    }

    @Test
    void remoteResponseRenderingStaysExtractedAndPolicyFree() throws IOException {
        String server = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteHttpServer"));
        String responses = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteResponseWriter"));

        assertTrue(server.contains("private final MorpheusRemoteResponseWriter responses"));
        assertFalse(server.contains("CanonicalJsonSerializer"),
                "the remote server names no canonical serializer: MorpheusRemoteResponseWriter renders every "
                + "remote response");
        assertFalse(server.contains("private void sendJson("));
        assertFalse(server.contains("private static void applySecurityHeaders("));
        assertTrue(responses.contains("final class MorpheusRemoteResponseWriter"));
        assertTrue(responses.contains("Content-Security-Policy"));
        assertTrue(responses.contains("\"Strict-Transport-Security\", \"max-age=31536000\""),
                "the HTTPS-only facade must pin HTTPS for the host it is exposed on, and for that host only");
        assertFalse(responses.contains("MorpheusRemoteIdentityFile"),
                "the remote response writer names no identity file: it holds no credential, and a constant of the"
                + " file would be inlined where no rule sees it");
    }

    @Test
    void remoteProxyTargetResolutionStaysExtractedAndTransportFree() throws IOException {
        String server = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteHttpServer"));
        String resolver = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteProxyTargetResolver"));

        assertTrue(server.contains("private final MorpheusRemoteProxyTargetResolver proxyTargets;"));
        assertFalse(server.contains("private URI localTarget("));
        assertFalse(server.contains("private static Map<String, String> parseQuery("));
        assertFalse(server.contains("private static String encodeQuery("));
        assertTrue(resolver.contains("final class MorpheusRemoteProxyTargetResolver"));
        assertTrue(resolver.contains("SERVER_CONFIGURED_PLUGIN_DIRECTORY"));
        assertTrue(resolver.contains("PLUGIN_SHA256_REQUIRED"));
        assertFalse(resolver.contains("MorpheusRemoteIdentityFile"),
                "the proxy target resolver names no identity file: it holds no credential, and a constant of the "
                + "file would be inlined where no rule sees it");
    }

    @Test
    void remoteProxyTransportStaysExtractedBoundedAndPolicyFree() throws IOException {
        String server = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteHttpServer"));
        String transport = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusRemoteProxyTransport"));

        assertTrue(server.contains("private final MorpheusRemoteProxyTransport proxyTransport;"));
        assertFalse(server.contains("private void copyBounded("));
        assertFalse(server.contains("proxyResponses"));
        assertTrue(transport.contains("final class MorpheusRemoteProxyTransport"));
        assertTrue(transport.contains("RESPONSE_BUDGET_EXHAUSTED"));
        assertTrue(transport.contains("UPSTREAM_LENGTH_REQUIRED"));
        assertTrue(transport.contains("UPSTREAM_RESPONSE_TOO_LARGE"));
        assertTrue(transport.contains("UPSTREAM_TIMEOUT"));
        assertTrue(transport.contains("UPSTREAM_WRITE_TIMEOUT"),
                "a write that outlives its upstream deadline must be told apart from a read that does");
        assertTrue(transport.contains("copyBounded("));
        assertFalse(transport.contains("MorpheusRemoteIdentityFile"),
                "the proxy transport names no identity file: it holds no credential, and a constant of the file "
                + "would be inlined where no rule sees it");
    }

    /**
     * {@code MorpheusRemoteRuntimeState} counts what the server is doing and knows no role. The rule bans a dependency
     * on any class whose simple name contains {@code MorpheusRemoteRole}, as the text ban it replaces matched the name.
     *
     * <p>None of these types declares a compile-time constant, so the rule alone covers them. Broken before acceptance,
     * 30/10/2026: a {@code MorpheusRemoteRole} field added to {@code MorpheusRemoteRuntimeState} failed this rule.</p>
     */
    @Test
    void theRemoteRuntimeStateKnowsNoRole() {
        noClasses()
                .that(ClassesOfASource.declaredIn("MorpheusRemoteRuntimeState"))
                .should().dependOnClassesThat(simpleNameContaining("MorpheusRemoteRole"))
                .because("the runtime state is shared by every request; a role in it would let one caller's rights shape "
                + "another's")
                .check(PRODUCTION);
    }

    /**
     * {@code MorpheusRemoteResponseWriter} renders a response it is given and applies no route policy and no role. The
     * rule bans a dependency on any class whose simple name contains {@code MorpheusRemoteRole},
     * {@code MorpheusRemoteRoutePolicy}, as the text ban it replaces matched the name.
     *
     * <p>None of these types declares a compile-time constant, so the rule alone covers them. Broken before acceptance,
     * 30/10/2026: a {@code MorpheusRemoteRole} field added to {@code MorpheusRemoteResponseWriter} failed this
     * rule.</p>
     */
    @Test
    void theRemoteResponseWriterAppliesNoPolicy() {
        noClasses()
                .that(ClassesOfASource.declaredIn("MorpheusRemoteResponseWriter"))
                .should().dependOnClassesThat(simpleNameContaining("MorpheusRemoteRole")
                        .or(simpleNameContaining("MorpheusRemoteRoutePolicy")))
                .because("authorization is decided once, by the route policy, before a response is rendered")
                .check(PRODUCTION);
    }

    /**
     * {@code MorpheusRemoteHttpServer} neither encodes nor decodes a proxy target:
     * {@code MorpheusRemoteProxyTargetResolver} builds it. The rule bans a dependency on any class whose simple name
     * contains {@code URLDecoder}, {@code URLEncoder}, as the text ban it replaces matched the name.
     *
     * <p>None of these types declares a compile-time constant, so the rule alone covers them. Broken before acceptance,
     * 30/10/2026: a {@code URLDecoder} field added to {@code MorpheusRemoteHttpServer} failed this rule.</p>
     */
    @Test
    void theRemoteServerEncodesAndDecodesNoProxyTarget() {
        noClasses()
                .that(ClassesOfASource.declaredIn("MorpheusRemoteHttpServer"))
                .should().dependOnClassesThat(simpleNameContaining("URLDecoder")
                        .or(simpleNameContaining("URLEncoder")))
                .because("the proxy target is built once, by the resolver, from the path the policy authorized")
                .check(PRODUCTION);
    }

    /**
     * {@code MorpheusRemoteProxyTargetResolver} builds a target and neither sends it nor authorizes it. The rule bans a
     * dependency on any class whose simple name contains {@code HttpClient}, {@code MorpheusRemoteRole},
     * {@code MorpheusRemoteRoutePolicy}, as the text ban it replaces matched the name.
     *
     * <p>None of these types declares a compile-time constant, so the rule alone covers them. Broken before acceptance,
     * 30/10/2026: a {@code HttpClient} field added to {@code MorpheusRemoteProxyTargetResolver} failed this rule.</p>
     */
    @Test
    void theProxyTargetResolverNeitherSendsNorAuthorizes() {
        noClasses()
                .that(ClassesOfASource.declaredIn("MorpheusRemoteProxyTargetResolver"))
                .should().dependOnClassesThat(simpleNameContaining("HttpClient")
                        .or(simpleNameContaining("MorpheusRemoteRole"))
                        .or(simpleNameContaining("MorpheusRemoteRoutePolicy")))
                .because("resolving a target, authorizing the request and sending it upstream are three steps, each with "
                + "one owner")
                .check(PRODUCTION);
    }

    /**
     * {@code MorpheusRemoteHttpServer} sends nothing upstream itself: {@code MorpheusRemoteProxyTransport} does,
     * bounded. The rule bans a dependency on any class whose simple name contains {@code HttpClient},
     * {@code HttpResponse}, {@code HttpTimeoutException}, as the text ban it replaces matched the name.
     *
     * <p>None of these types declares a compile-time constant, so the rule alone covers them. Broken before acceptance,
     * 30/10/2026: a {@code HttpClient} field added to {@code MorpheusRemoteHttpServer} failed this rule.</p>
     */
    @Test
    void theRemoteServerSendsNothingUpstreamItself() {
        noClasses()
                .that(ClassesOfASource.declaredIn("MorpheusRemoteHttpServer"))
                .should().dependOnClassesThat(simpleNameContaining("HttpClient")
                        .or(simpleNameContaining("HttpResponse"))
                        .or(simpleNameContaining("HttpTimeoutException")))
                .because("the upstream call is made once, by the proxy transport, under its bounds")
                .check(PRODUCTION);
    }

    /**
     * {@code MorpheusRemoteProxyTransport} sends a resolved, authorized request and neither authorizes nor resolves
     * one. The rule bans a dependency on any class whose simple name contains {@code MorpheusRemoteRole},
     * {@code MorpheusRemoteRoutePolicy}, {@code MorpheusRemoteProxyTargetResolver}, as the text ban it replaces matched
     * the name.
     *
     * <p>None of these types declares a compile-time constant, so the rule alone covers them. Broken before acceptance,
     * 30/10/2026: a {@code MorpheusRemoteRole} field added to {@code MorpheusRemoteProxyTransport} failed this
     * rule.</p>
     */
    @Test
    void theProxyTransportNeitherAuthorizesNorResolves() {
        noClasses()
                .that(ClassesOfASource.declaredIn("MorpheusRemoteProxyTransport"))
                .should().dependOnClassesThat(simpleNameContaining("MorpheusRemoteRole")
                        .or(simpleNameContaining("MorpheusRemoteRoutePolicy"))
                        .or(simpleNameContaining("MorpheusRemoteProxyTargetResolver")))
                .because("the transport receives a target the policy authorized and the resolver built; deciding either "
                + "again would let two readings disagree")
                .check(PRODUCTION);
    }

    /**
     * No class of the HTTP adapter waits on a semaphore without a deadline: a wait goes through {@code tryAcquire},
     * with or without a timeout, so every caller that queues for a slot is answered within a bound it can be told.
     *
     * <p>A compiled call, which the bytecode sees and no inlined constant hides, so the rule alone covers it, with no
     * list of exceptions. Broken before acceptance, 06/11/2026: the unbounded {@code responseSlots.acquire()} of
     * {@code MorpheusRemoteProxyTransport} failed this rule, naming the class and the method.</p>
     */
    @Test
    void noClassOfTheHttpAdapterWaitsOnASemaphoreWithoutADeadline() {
        noClasses()
                .that().resideInAPackage("com.morpheus.api..")
                .should().accessTargetWhere(AccessRules.method(Semaphore.class, "acquire"))
                .orShould().accessTargetWhere(AccessRules.method(Semaphore.class, "acquire", int.class))
                .orShould().accessTargetWhere(AccessRules.method(Semaphore.class, "acquireUninterruptibly"))
                .orShould().accessTargetWhere(AccessRules.method(Semaphore.class, "acquireUninterruptibly", int.class))
                .because("remote-proxy-upstream-bounds: the HTTP adapter waits on no semaphore without a deadline, so "
                        + "a caller queued for a slot is answered before the deadline it was told")
                .check(PRODUCTION);
    }
}
