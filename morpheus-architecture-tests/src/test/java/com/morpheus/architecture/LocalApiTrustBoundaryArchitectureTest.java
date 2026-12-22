package com.morpheus.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.type;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.nameStartingWith;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The local API answers the account that runs it: the capability it requires is created and published in one place. */
class LocalApiTrustBoundaryArchitectureTest {
    private static final String BOOTSTRAP = "com.morpheus.api.local.MorpheusLocalHttpServerBootstrap";
    private static final String CAPABILITY_FILE = "com.morpheus.api.local.LocalApiCapabilityFile";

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

    /**
     * The capability file is private from its creation, which {@code LocalWritePermissionHardener.createPrivateFile}
     * alone guarantees: a file created here and restricted afterwards can be opened by another account in between, and
     * the descriptor it keeps then reads the token. The rule sees the {@code create*} methods of {@code Files}; that the
     * write opens an existing file is the subject of the next test.
     *
     * <p>Broken before acceptance: {@code Files.createFile(target)} put back in {@code LocalApiCapabilityFile.publish}
     * failed this rule.</p>
     */
    @Test
    void theCapabilityFileIsCreatedOnlyByTheHardenerThatMakesItPrivateFromTheStart() {
        noClasses()
                .that().haveFullyQualifiedName(CAPABILITY_FILE)
                .should().callMethodWhere(target(owner(type(Files.class))).and(target(nameStartingWith("create"))))
                .because("a file created first and restricted afterwards is open to another account in between")
                .check(PRODUCTION);
    }

    /** The intention is textual: which options a write receives is wiring, which no rule on the bytecode reads. */
    @Test
    void writingTheCapabilityOpensThePrivateFileAndNeverCreatesOne() throws IOException {
        String source = Files.readString(ProductionSources.mainSource("morpheus-api", "LocalApiCapabilityFile"));
        assertTrue(source.contains(".createPrivateFile(target)"),
                "the capability file is created with its final permissions");
        assertTrue(source.contains("StandardOpenOption.WRITE"),
                "explicit options replace the defaults of Files.writeString, which create a missing file");
        assertFalse(source.contains("StandardOpenOption.CREATE"),
                "writing the capability never creates the file it writes to");
    }
}
