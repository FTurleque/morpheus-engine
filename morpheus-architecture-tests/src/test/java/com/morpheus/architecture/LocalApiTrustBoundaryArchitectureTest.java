package com.morpheus.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The local API answers the account that runs it: the capability it requires is created and published in one place. */
class LocalApiTrustBoundaryArchitectureTest {
    private static final String BOOTSTRAP = "com.morpheus.api.local.MorpheusLocalHttpServerBootstrap";

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus.api");

    /**
     * The intention is textual: which overload {@code morpheus api} calls is wiring, which no rule on the bytecode
     * reads as an argument. The overloads without a capability file serve every process that reaches the loopback
     * address, and belong to an embedder or a test.
     */
    @Test
    void theApiLaunchStartsTheLocalServerOnlyThroughTheCapabilityOverload() throws IOException {
        String main = Files.readString(ProductionSources.mainSource("morpheus-cli", "MorpheusMain"));
        int start = main.indexOf("static int runApi(");
        assertTrue(start > 0, "MorpheusMain declares runApi");
        int end = main.indexOf("\n    static ", start + 1);
        String launch = end > start ? main.substring(start, end) : main.substring(start);

        assertTrue(launch.contains("MorpheusHttpServer.startForLocalClients("),
                "morpheus api starts the local server with the capability file of its data directory");
        assertFalse(launch.contains("MorpheusHttpServer.start("),
                "morpheus api never starts a local server that serves every process of the host");
        assertTrue(launch.contains("MorpheusHttpServer.LOCAL_CAPABILITY_FILE_NAME"),
                "the capability file lives in the data directory under its one declared name");
    }

    /**
     * The capability of the local clients and the file that publishes it are made together, by the bootstrap that owns
     * the server and its startup ownership: a second creator could publish a file no running server honours, or start a
     * server whose file is never retired. Both targets are package-private, so the rule on the bytecode sees every
     * caller and no compile-time constant hides one.
     *
     * <p>Broken before acceptance: a call to {@code LocalApiCapabilityFile.publish} added to
     * {@code MorpheusHttpServer} failed this rule.</p>
     */
    @Test
    void onlyTheLocalBootstrapCreatesTheLocalCapabilityAndPublishesItsFile() {
        noClasses()
                .that().doNotHaveFullyQualifiedName(BOOTSTRAP)
                .should().callMethod("com.morpheus.api.local.MorpheusInternalCapability", "generateForLocalClients")
                .orShould().callMethod("com.morpheus.api.local.LocalApiCapabilityFile", "publish",
                        java.nio.file.Path.class.getName(), "com.morpheus.api.local.MorpheusInternalCapability")
                .because("the capability and its file are created, published and retired together")
                .check(PRODUCTION);
    }
}
