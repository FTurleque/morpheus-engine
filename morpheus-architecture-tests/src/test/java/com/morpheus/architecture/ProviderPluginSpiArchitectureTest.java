package com.morpheus.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The provider SDK publishes to plugin authors the contract a plugin implements and reads, and nothing else: the host
 * that discovers, activates and probes plugins lives in {@code com.morpheus.sdk.provider.host}, which a plugin never
 * reaches.
 *
 * <p>The SPI package is {@code com.morpheus.sdk.provider} itself, without {@code ..}: the host and the testkit are
 * packages below it, and a pattern spelled {@code com.morpheus.sdk.provider..} would judge all three as one. The host
 * declares compile-time constants, which {@code javac} inlines, so the plugin-side rule has a textual twin; the SPI
 * enumeration reads the compiled types and the sources of the package, so a type of either kind is seen.</p>
 *
 * <p>Planted violations, seen failing before the rules were accepted (AUD-ARC-30): a public
 * {@code ProviderPluginServiceView} in the SPI package fails the enumeration and names the type; a reference to
 * {@code ProviderPluginService} from {@code ReferenceProviderPlugin} fails the ArchUnit rule and the textual twin and
 * names both classes.</p>
 */
class ProviderPluginSpiArchitectureTest {

    private static final String SPI_PACKAGE = "com.morpheus.sdk.provider";
    private static final String HOST_PACKAGE = "com.morpheus.sdk.provider.host";
    private static final String SDK_SPI_SOURCES = "morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider";
    private static final List<String> PLUGIN_SOURCES = List.of(
            "morpheus-provider-reference/src/main/java", "morpheus-provider-testkit/src/main/java");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    /**
     * The types of the SPI, each with the reason a plugin author needs it. The list is exact in both directions, by
     * top-level type: a type added to the package without being named fails, and so does a named type that is gone. It
     * does not promise to shrink, so it is a table of facts.
     */
    static final Map<String, String> SPI_TYPES = Map.of(
            "MorpheusProviderPlugin", "the service a plugin implements and ServiceLoader finds",
            "ProviderPluginMetadata", "what a plugin declares about itself, read by the host before activation",
            "ProviderSdk", "the SDK API version a plugin is built against and the path of its manifest");

    @Test
    void theSpiDeclaresExactlyTheTypesAPluginImplementsOrReads() {
        TreeSet<String> compiled = new TreeSet<>();
        for (JavaClass type : PRODUCTION) {
            if (type.getPackageName().equals(SPI_PACKAGE) && !type.isNestedClass()) {
                compiled.add(type.getSimpleName());
            }
        }

        assertEquals(new TreeSet<>(SPI_TYPES.keySet()), compiled,
                "the provider SDK package publishes a type a plugin neither implements nor reads, or lost one it "
                        + "names; host types go to " + HOST_PACKAGE);
    }

    @Test
    void theSpiSourcesDeclareExactlyTheTypesTheSpiNames() throws IOException {
        Path directory = RepositoryRoot.locate().resolve(SDK_SPI_SOURCES);
        TreeSet<String> declared = new TreeSet<>();
        try (Stream<Path> files = Files.list(directory)) {
            files.filter(path -> path.toString().endsWith(".java"))
                    .forEach(path -> declared.add(path.getFileName().toString().replace(".java", "")));
        }

        assertEquals(new TreeSet<>(SPI_TYPES.keySet()), declared,
                "a source file of the provider SDK package is not one of the SPI types: move it to " + HOST_PACKAGE);
    }

    @Test
    void everyNamedSpiTypeHasItsReason() {
        Map<String, String> blank = new TreeMap<>();
        SPI_TYPES.forEach((type, reason) -> {
            if (reason.isBlank()) {
                blank.put(type, reason);
            }
        });

        assertEquals(Map.of(), blank, "an SPI type is named without the reason a plugin author needs it");
    }

    @Test
    void theSpiDependsOnNoTypeOfThePluginHost() {
        noClasses().that().resideInAPackage(SPI_PACKAGE)
                .should().dependOnClassesThat().resideInAPackage(HOST_PACKAGE + "..")
                .because("the host depends on the SPI and never the reverse: a plugin compiles against the SPI "
                        + "alone")
                .check(PRODUCTION);
    }

    @Test
    void noPluginDependsOnTheHost() {
        noClasses().that().resideInAnyPackage("com.morpheus.provider.reference..",
                        "com.morpheus.sdk.provider.testkit..")
                .should().dependOnClassesThat().resideInAPackage(HOST_PACKAGE + "..")
                .because("a plugin compiles against the SPI alone: the discovery, activation and probe of plugins "
                        + "are the host's, run by the launcher")
                .check(PRODUCTION);
    }

    @Test
    void noPluginSourceNamesThePluginHost() throws IOException {
        Path root = RepositoryRoot.locate();
        List<String> offenders = new ArrayList<>();
        int scanned = 0;
        for (String sources : PLUGIN_SOURCES) {
            try (Stream<Path> tree = Files.walk(root.resolve(sources))) {
                for (Path source : tree.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                    scanned++;
                    if (Files.readString(source).contains(HOST_PACKAGE)) {
                        offenders.add(root.relativize(source).toString().replace('\\', '/'));
                    }
                }
            }
        }

        assertTrue(scanned > 0, "no plugin source scanned");
        assertEquals(List.of(), offenders, "a plugin source names the plugin host: a compile-time constant of the "
                + "host, read this way, leaves no dependency for noPluginDependsOnTheHost");
    }
}
