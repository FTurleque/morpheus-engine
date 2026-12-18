package com.morpheus.architecture.m22;

import com.morpheus.application.product.ProductMetadata;
import com.morpheus.architecture.ProductionSources;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.mcp.ProviderPluginToolDeclarations;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.sdk.provider.host.ProviderPluginCandidate;
import com.morpheus.sdk.provider.host.ProviderPluginDiscovery;
import com.morpheus.sdk.provider.host.ProviderPluginService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProviderPluginPlatformContractTest {
    private static final String SDK_ARTIFACT = "morpheus-provider-sdk";

    /**
     * The modules whose POM declares the provider SDK for compilation. The launcher ({@code morpheus-cli}) is one of
     * them: it runs the discovery, the probe and the worker. {@code morpheus-coverage-report} aggregates reports and
     * compiles nothing against the SDK; {@code morpheus-architecture-tests} declares it for tests only, so it is not
     * listed. The list is exact in both directions.
     */
    private static final Set<String> MODULES_COMPILING_AGAINST_THE_SDK = Set.of(
            "morpheus-api", "morpheus-cli", "morpheus-coverage-report", "morpheus-provider-reference",
            "morpheus-provider-testkit");

    /** The modules that never declare the SDK, whatever the list above says. */
    private static final Set<String> MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK = Set.of(
            "morpheus-domain", "morpheus-application", "morpheus-provider-openspec", "morpheus-provider-markdown",
            "morpheus-provider-synthetic");

    private static final Pattern DEPENDENCY = Pattern.compile("<dependency>(.*?)</dependency>", Pattern.DOTALL);
    private static final Pattern SCOPE = Pattern.compile("<scope>\\s*([^<\\s]+)\\s*</scope>");

    @TempDir
    Path tempDirectory;

    @Test
    void externalReferenceJarIsDiscoveredAsMetadataWithoutActivation() throws Exception {
        ProviderPluginCandidate candidate = referenceCandidate();
        assertEquals("reference-provider-plugin", candidate.metadata().orElseThrow().pluginId());
    }

    @Test
    void domainAndApplicationDoNotDependOnSdkOrReferencePlugin() throws IOException {
        Path root = RepositoryRoot.locate();
        String domain = readTree(root.resolve("morpheus-domain/src/main/java"));
        String application = readTree(root.resolve("morpheus-application/src/main/java"));
        String domainPom = Files.readString(root.resolve("morpheus-domain/pom.xml"));
        String applicationPom = Files.readString(root.resolve("morpheus-application/pom.xml"));

        assertFalse(domain.contains("com.morpheus.sdk.provider"));
        assertFalse(domain.contains("com.morpheus.provider.reference"));
        assertFalse(application.contains("com.morpheus.sdk.provider"));
        assertFalse(application.contains("com.morpheus.provider.reference"));
        assertFalse(domainPom.contains("morpheus-provider-sdk"));
        assertFalse(applicationPom.contains("morpheus-provider-sdk"));
        assertFalse(domainPom.contains("morpheus-provider-reference"));
        assertFalse(applicationPom.contains("morpheus-provider-reference"));
    }

    @Test
    void referenceProviderIsNotEmbeddedAndExecutableSurfacesAreFailClosed() throws IOException {
        Path root = RepositoryRoot.locate();
        String cliPom = Files.readString(root.resolve("morpheus-cli/pom.xml"));
        String surfaces = Files.readString(root.resolve("contracts/public-surfaces.tsv"));
        String embeddedHelp = Files.readString(ProductionSources.mainSource("morpheus-cli", "MorpheusCli"));
        String http = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusHttpServer"));
        String httpRoutes = Files.readString(ProductionSources.mainSource("morpheus-api", "MorpheusProviderPluginHttpRoutes"));

        assertFalse(cliPom.contains("morpheus-provider-reference"), "reference plugin must remain external to launcher runtime");
        assertTrue(surfaces.contains("provider.plugins.discover\tREAD\tprovider-plugins discover\tEXPLICITLY_NOT_EXPOSED\tGET /api/v1/provider-plugins/discover"));
        assertTrue(surfaces.contains("provider.plugins.probe\tWRITE\tprovider-plugins probe\tEXPLICITLY_NOT_EXPOSED\tPOST /api/v1/provider-plugins/probe"));
        assertTrue(embeddedHelp.contains("Provider plugins (M22, explicit only)"));
        ProviderPluginToolDeclarations.assertNoneDeclared();
        assertTrue(http.contains("new MorpheusProviderPluginHttpRoutes("));
        assertTrue(http.contains("providerPluginProbeEnabled, operabilityService.recorder());"),
                "the probe stays enabled by the server alone, and what its clean-up sets aside is counted where "
                        + "this server serves its metrics");
        assertTrue(httpRoutes.contains("if (!probeEnabled)"));
        assertTrue(httpRoutes.contains("provider-plugin probe is remote-only"));
        ProviderPluginCandidate reference = referenceCandidate();
        Path pluginDirectory = reference.jarPath().getParent();
        String pluginId = reference.metadata().orElseThrow().pluginId();
        ProviderPluginService service = new ProviderPluginService(OperationalRecorder.noop());
        for (String missingPin : Arrays.asList(null, "", "   ")) {
            IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                    () -> service.probe(pluginDirectory, pluginId, tempDirectory, missingPin),
                    "the reference plugin must not be probed without a trusted SHA-256 pin");
            assertEquals("provider plugin probe requires a trusted SHA-256 pin", refusal.getMessage());
        }
    }

    private ProviderPluginCandidate referenceCandidate() throws IOException {
        Path referenceJar = RepositoryRoot.locate().resolve(
                "morpheus-provider-reference/target/morpheus-provider-reference-"
                        + ProductMetadata.version()
                        + ".jar");
        assertTrue(Files.isRegularFile(referenceJar), "reference provider JAR must be built before architecture tests");

        Path pluginDirectory = Files.createDirectories(tempDirectory.resolve("plugins"));
        Path pluginJar = pluginDirectory.resolve("reference-provider.jar");
        Files.copy(referenceJar, pluginJar, StandardCopyOption.REPLACE_EXISTING);

        var discovery = new ProviderPluginDiscovery().discover(pluginDirectory);
        assertEquals(1, discovery.candidates().size());
        ProviderPluginCandidate candidate = discovery.candidates().getFirst();
        assertTrue(candidate.compatible(), candidate.diagnostics().toString());
        return candidate;
    }

    /**
     * The remote provider-plugin surface must stay a projection, not a filter.
     *
     * <p>A denylist of path-shaped key names protects only the disclosures already known by name; it admits the
     * ones arriving under an innocent name and every field added later. This pins the inverse: the remote records
     * enumerate what they carry, no internal type reaches a remote caller whole, and the values of the allowlisted
     * fields still pass the text policy because a probe result is authored by third-party plugin code.</p>
     */
    @Test
    void theRemoteProviderSurfaceIsAnAllowlistedProjectionRatherThanAFilteredInternalModel() throws IOException {
        Path sdk = RepositoryRoot.locate().resolve("morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/host");
        String views = Files.readString(sdk.resolve("ProviderPluginViews.java"));

        assertTrue(Files.isRegularFile(sdk.resolve("RemoteTextPolicy.java")),
                "the remote value gate must exist alongside the projections");
        assertTrue(views.contains("REMOTE_SAFE_DETAIL_KEYS"),
                "remote diagnostic details must be admitted by an allowlist");
        assertTrue(views.contains("REMOTE_SAFE_DETAIL_KEYS.contains(key) && RemoteTextPolicy.isRemoteSafe(value)"),
                "an allowlisted key must still carry a value the text policy accepts");
        assertFalse(views.contains("PATH_DETAIL_KEYS"),
                "remote details must not return to a denylist of path-shaped key names");
        assertFalse(views.contains("!PATH_DETAIL_KEYS.contains(key)"),
                "remote details must not be admitted by exclusion");

        assertTrue(views.contains("record RemoteProbeResultView("),
                "a probe result must be projected rather than relayed");
        assertTrue(views.contains("record RemoteProbeDiagnosticView("),
                "a plugin-authored diagnostic must be projected rather than relayed");
        assertTrue(views.contains("record RemoteSourceView("),
                "a source locator must be projected rather than relayed");
        assertFalse(views.contains("Optional<ProviderProbeResult> probe"),
                "the internal probe result must not cross the remote boundary whole");
        assertFalse(views.contains("List<ProviderPluginDiagnostic> diagnostics) {\n        public RemoteDiscoveryView"),
                "remote views must not carry the internal diagnostic type");

        String discovery = Files.readString(sdk.resolve("ProviderPluginDiscovery.java"));
        String service = Files.readString(sdk.resolve("ProviderPluginService.java"));
        for (String producer : java.util.List.of(discovery, service)) {
            assertTrue(producer.contains("\"reasonType\", failureType("),
                    "a producer relaying an exception message must also record the remote-safe failure type");
        }
    }

    @Test
    void theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes() throws IOException {
        Path root = RepositoryRoot.locate();
        Map<String, String> poms = new TreeMap<>();
        Matcher module = Pattern.compile("<module>([^<]+)</module>").matcher(Files.readString(root.resolve("pom.xml")));
        while (module.find()) {
            String name = module.group(1).trim();
            poms.put(name, Files.readString(root.resolve(name).resolve("pom.xml")));
        }
        assertFalse(poms.isEmpty(), "the root POM declares no module: the rule would pass on nothing");

        assertEquals(List.of(), sdkConsumerRefusals(poms, MODULES_COMPILING_AGAINST_THE_SDK,
                MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK));
        assertTrue(poms.get("morpheus-cli").contains(SDK_ARTIFACT),
                "the launcher runs discovery, probe and worker: it carries the SDK");
        assertFalse(poms.get("morpheus-cli").contains("morpheus-provider-reference"),
                "the reference plugin, third-party code by nature, is never embedded in the launcher");
    }

    @Test
    void aModuleThatAddsTheProviderSdkWithoutBeingNamedIsRefusedByName() {
        Map<String, String> poms = consumerPoms();
        poms.put("morpheus-store-sqlite", pomDeclaring(SDK_ARTIFACT, null));

        assertEquals(List.of("morpheus-store-sqlite compiles against " + SDK_ARTIFACT + " without being named"),
                sdkConsumerRefusals(poms, MODULES_COMPILING_AGAINST_THE_SDK, MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK));
    }

    @Test
    void aNamedModuleThatNoLongerDeclaresTheProviderSdkIsRefusedByName() {
        Map<String, String> poms = consumerPoms();
        poms.put("morpheus-api", pomDeclaring("morpheus-application", null));

        assertEquals(List.of("morpheus-api is named but no longer compiles against " + SDK_ARTIFACT),
                sdkConsumerRefusals(poms, MODULES_COMPILING_AGAINST_THE_SDK, MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK));
    }

    @Test
    void aBuiltInProviderNamedAsAConsumerIsRefused() {
        Set<String> named = new TreeSet<>(MODULES_COMPILING_AGAINST_THE_SDK);
        named.add("morpheus-provider-openspec");
        Map<String, String> poms = consumerPoms();
        poms.put("morpheus-provider-openspec", pomDeclaring(SDK_ARTIFACT, null));

        assertEquals(List.of("morpheus-provider-openspec is named as a consumer of " + SDK_ARTIFACT
                        + ", and a module that never compiles against it"),
                sdkConsumerRefusals(poms, named, MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK));
    }

    @Test
    void aTestScopedDeclarationOfTheProviderSdkIsNotACompilationConsumer() {
        Map<String, String> poms = consumerPoms();
        poms.put("morpheus-architecture-tests", pomDeclaring(SDK_ARTIFACT, "test"));

        assertEquals(List.of(), sdkConsumerRefusals(poms, MODULES_COMPILING_AGAINST_THE_SDK,
                MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK));
    }

    private static Map<String, String> consumerPoms() {
        Map<String, String> poms = new TreeMap<>();
        MODULES_COMPILING_AGAINST_THE_SDK.forEach(name -> poms.put(name, pomDeclaring(SDK_ARTIFACT, null)));
        MODULES_THAT_NEVER_COMPILE_AGAINST_THE_SDK.forEach(name -> poms.put(name, pomDeclaring("morpheus-domain", null)));
        return poms;
    }

    private static String pomDeclaring(String artifact, String scope) {
        return "<project><dependencies><dependency><groupId>io.github.fturleque</groupId><artifactId>" + artifact
                + "</artifactId>" + (scope == null ? "" : "<scope>" + scope + "</scope>")
                + "</dependency></dependencies></project>";
    }

    /** The refusals, each naming one module, of the declared consumers against what the POMs say. */
    private static List<String> sdkConsumerRefusals(Map<String, String> pomByModule, Set<String> named,
            Set<String> neverConsumers) {
        Set<String> declaring = new TreeSet<>();
        pomByModule.forEach((module, pom) -> {
            if (compilesAgainst(pom, SDK_ARTIFACT)) {
                declaring.add(module);
            }
        });
        List<String> refusals = new ArrayList<>();
        for (String module : new TreeSet<>(named)) {
            if (neverConsumers.contains(module)) {
                refusals.add(module + " is named as a consumer of " + SDK_ARTIFACT
                        + ", and a module that never compiles against it");
            } else if (!declaring.contains(module)) {
                refusals.add(module + " is named but no longer compiles against " + SDK_ARTIFACT);
            }
        }
        for (String module : declaring) {
            if (!named.contains(module)) {
                refusals.add(module + " compiles against " + SDK_ARTIFACT + " without being named");
            }
        }
        return refusals;
    }

    private static boolean compilesAgainst(String pom, String artifact) {
        Matcher dependency = DEPENDENCY.matcher(pom);
        while (dependency.find()) {
            String block = dependency.group(1);
            if (!block.contains("<artifactId>" + artifact + "</artifactId>")) {
                continue;
            }
            Matcher scope = SCOPE.matcher(block);
            if (!scope.find() || scope.group(1).equals("compile")) {
                return true;
            }
        }
        return false;
    }

    private String readTree(Path root) throws IOException {
        StringBuilder result = new StringBuilder();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                result.append(Files.readString(file)).append('\n');
            }
        }
        return result.toString();
    }
}
