package com.morpheus.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The SQLite store is two packages: {@code adapter} holds the implementations of the application ports, {@code runtime}
 * holds the connection, scope, lease, schema, transaction and maintenance machinery they run on. The stores call the
 * runtime across the package line, so part of the runtime is {@code public}; these rules say who may use it.
 *
 * <p>Two forms hold the first boundary, because they do not see the same thing
 * ({@code .claude/rules/architecture.md}): the bytecode rule sees a dependency however it is spelled, the text sees a
 * compile-time constant that {@code javac} inlines and leaves no dependency behind.</p>
 *
 * <p>The other direction is bounded too: the adapter depends on the runtime freely, but the runtime depends on the
 * adapter only through {@link #RUNTIME_TO_ADAPTER_EDGES}, an exact list. The rule on the bytecode and the scan of the
 * runtime sources, outside their comments, judge the same list: an edge that appears fails, and an edge that is gone
 * fails until the list and its key follow.</p>
 *
 * <p>The store's other dependency bounds - no other store, no provider, no transport - are held by
 * {@code AdapterSiblingArchitectureTest}, whose rules select {@code com.morpheus.store..} and its sub-packages.</p>
 */
class SqliteStorePackagesArchitectureTest {

    private static final String STORE = "com.morpheus.store.sqlite";
    private static final String ADAPTER = STORE + ".adapter";
    private static final String RUNTIME = STORE + ".runtime";
    private static final String STORE_MODULE = "morpheus-store-sqlite";
    private static final String RUNTIME_SOURCES = STORE_MODULE + "/src/main/java/com/morpheus/store/sqlite/runtime";

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    /**
     * The runtime classes a production class outside the store may depend on, with their nested types. The transports
     * build the stores of each operation through {@code SqliteOperationRuntime} and run the offline server operations
     * through {@code SqliteServerMaintenance}. A debt counter under ADR-0158: exact, and it only shrinks.
     */
    private static final Set<String> RUNTIME_ENTRY_POINTS = Set.of("SqliteOperationRuntime", "SqliteServerMaintenance");

    /**
     * The public types of the runtime package, nested ones by their binary name. They are public so that the adapter
     * package can call them, not for the other modules: the compiler no longer holds this boundary, the rules above
     * do. A debt counter under ADR-0158: exact, and it only shrinks.
     */
    private static final Set<String> RUNTIME_PUBLIC_TYPES = Set.of(
            "SqliteConnectionScope",
            "SqliteConnectionScope$NestedScopeException",
            "SqliteContentionMetrics",
            "SqliteFailureClassifier",
            "SqliteOperationRuntime",
            "SqliteServerMaintenance",
            "SqliteServerMaintenance$BackupVerification",
            "SqliteServerMaintenance$ServerLease",
            "SqliteStoreConnection",
            "SqliteStoreConnection$Preparation",
            "SqliteTransactionRunner",
            "SqliteTransactionRunner$SqlVoidWork",
            "SqliteTransactionRunner$SqlWork");

    /**
     * Every dependency of a class of the runtime on a class of the adapter, by top-level origin and top-level target.
     * {@code SqliteOperationRuntime} builds the stores of an operation (ADR-0162), and {@code SqliteServerMaintenance}
     * opens the snapshot store it restores into. The adapter depends on the runtime, which the packages allow; the
     * edges below are the runtime depending back, which makes the two packages a cycle that this list bounds. A debt
     * counter under ADR-0158, until the consolidated decision that replaces it is accepted: exact, and it only shrinks.
     */
    private static final Map<String, Set<String>> RUNTIME_TO_ADAPTER_EDGES = Map.of(
            "SqliteOperationRuntime", Set.of(
                    "SqliteChangeLifecycleMutationStore",
                    "SqliteCompositionStateStore",
                    "SqliteEntityIdentityStore",
                    "SqliteExternalReferenceStore",
                    "SqlitePolicyPackStore",
                    "SqlitePortfolioStore",
                    "SqliteSavedViewStore",
                    "SqliteSnapshotBusinessContentStore",
                    "SqliteSpecificationKnowledgeStore",
                    "SqliteSyncStateStore",
                    "SqliteTraceabilityStore",
                    "SqliteVersionedRequirementStore"),
            "SqliteServerMaintenance", Set.of("SqliteSpecificationKnowledgeStore"));

    /** The classes of the adapter package that implement no port: the reader and the writer of the snapshot content store. */
    private static final Set<String> ADAPTER_COLLABORATORS =
            Set.of("SqliteSnapshotBusinessContentReader", "SqliteSnapshotBusinessContentWriter");

    private static final Pattern RUNTIME_NAME =
            Pattern.compile("com\\.morpheus\\.store\\.sqlite\\.runtime\\.([A-Za-z0-9_]+|\\*)");
    private static final Pattern ADAPTER_NAME =
            Pattern.compile("com\\.morpheus\\.store\\.sqlite\\.adapter\\.([A-Za-z0-9_]+|\\*)");

    @Test
    void everyNamedEntryPointIsStillReachedFromOutsideTheStore() {
        Set<String> entryPointsReached = new TreeSet<>();
        for (JavaClass origin : PRODUCTION) {
            if (origin.getPackageName().equals(STORE) || origin.getPackageName().startsWith(STORE + ".")) {
                continue;
            }
            origin.getDirectDependenciesFromSelf().stream()
                    .map(dependency -> dependency.getTargetClass())
                    .filter(SqliteStorePackagesArchitectureTest::isInTheRuntime)
                    .map(SqliteStorePackagesArchitectureTest::topLevelSimpleName)
                    .filter(RUNTIME_ENTRY_POINTS::contains)
                    .forEach(entryPointsReached::add);
        }
        assertEquals(new TreeSet<>(RUNTIME_ENTRY_POINTS), entryPointsReached, "an entry point of RUNTIME_ENTRY_POINTS "
                + "that no class outside the store depends on any more leaves the list: remove it and lower its ratchet "
                + "in config/debt-counter-ratchets.properties (ADR-0158)");
    }

    @Test
    void onlyTheStoreDependsOnItsRuntimeBesideTheTwoNamedEntryPoints() {
        DescribedPredicate<JavaClass> runtimeBeyondTheEntryPoints = DescribedPredicate.describe(
                "are classes of " + RUNTIME + " other than " + new TreeSet<>(RUNTIME_ENTRY_POINTS),
                target -> isInTheRuntime(target) && !RUNTIME_ENTRY_POINTS.contains(topLevelSimpleName(target)));

        noClasses()
                .that().resideOutsideOfPackage(STORE + "..")
                .should().dependOnClassesThat(runtimeBeyondTheEntryPoints)
                .because("the runtime of the SQLite store is what its adapter runs on; a class outside the store "
                        + "reaches the store through the application ports, beside the two entry points ADR-0158 "
                        + "names")
                .check(PRODUCTION);
    }

    @Test
    void noMainSourceOutsideTheStoreNamesARuntimeClassBesideTheTwoNamedEntryPoints() throws IOException {
        Path root = RepositoryRoot.locate();
        List<String> offenders = new ArrayList<>();
        Set<String> entryPointsNamed = new TreeSet<>();
        int scanned = 0;
        for (Path sources : mainSourceRootsOutsideTheStore(root)) {
            try (Stream<Path> tree = Files.walk(sources)) {
                for (Path source : tree.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                    scanned++;
                    classifyRuntimeNames(root, source, entryPointsNamed, offenders);
                }
            }
        }

        assertTrue(scanned > 100, "too few main sources scanned outside " + STORE_MODULE + ": " + scanned);
        assertEquals(new TreeSet<>(RUNTIME_ENTRY_POINTS), entryPointsNamed,
                "the scan must see the two entry points it tolerates, or the pattern it reads with is vacant");
        assertEquals(List.of(), offenders, "a main source outside " + STORE_MODULE + " names a runtime class of the "
                + "SQLite store: a compile-time constant read this way leaves no dependency for the bytecode rule. "
                + "Reach the store through an application port");
    }

    private static void classifyRuntimeNames(Path root, Path source, Set<String> entryPointsNamed, List<String> offenders)
            throws IOException {
        Matcher named = RUNTIME_NAME.matcher(Files.readString(source));
        while (named.find()) {
            String name = named.group(1);
            if (RUNTIME_ENTRY_POINTS.contains(name)) {
                entryPointsNamed.add(name);
            } else {
                offenders.add(root.relativize(source).toString().replace('\\', '/') + " names " + name);
            }
        }
    }

    @Test
    void theRuntimeDeclaresExactlyTheNamedPublicTypes() {
        Set<String> declared = new TreeSet<>();
        for (JavaClass candidate : PRODUCTION) {
            if (isInTheRuntime(candidate) && !candidate.isAnonymousClass()
                    && candidate.getModifiers().contains(JavaModifier.PUBLIC)) {
                declared.add(candidate.getName().substring(candidate.getPackageName().length() + 1));
            }
        }
        assertTrue(declared.contains("SqliteOperationRuntime"), "the runtime package was not imported: " + declared);

        Set<String> added = new TreeSet<>(declared);
        added.removeAll(RUNTIME_PUBLIC_TYPES);
        Set<String> gone = new TreeSet<>(RUNTIME_PUBLIC_TYPES);
        gone.removeAll(declared);
        assertEquals(Set.of(), added, "a type of " + RUNTIME + " became public: the list of its public types only "
                + "shrinks (ADR-0158). Keep the type package-private, or move what the adapter needs behind a type "
                + "that is already public");
        assertEquals(Set.of(), gone, "a type of " + RUNTIME + " is no longer public: remove it from "
                + "RUNTIME_PUBLIC_TYPES and lower its ratchet in config/debt-counter-ratchets.properties");
    }

    @Test
    void everyTopLevelClassOfTheAdapterPackageImplementsAnApplicationPortBesideTheTwoNamedCollaborators() {
        classes()
                .that().resideInAPackage(ADAPTER)
                .and().areTopLevelClasses()
                .and(DescribedPredicate.describe("are not " + new TreeSet<>(ADAPTER_COLLABORATORS),
                        candidate -> !ADAPTER_COLLABORATORS.contains(candidate.getSimpleName())))
                .should().implement(JavaClass.Predicates.resideInAPackage("com.morpheus.application..")
                        .as("an interface of com.morpheus.application.."))
                .because("the adapter package holds the implementations of the application ports; a class that "
                        + "implements none is runtime machinery and belongs to " + RUNTIME)
                .check(PRODUCTION);
    }

    @Test
    void noClassOfTheStoreResidesDirectlyInItsParentPackage() {
        noClasses()
                .that().resideInAPackage(STORE + "..")
                .should().resideInAPackage(STORE)
                .because("every class of the SQLite store is either an adapter or its runtime, and a rule can name "
                        + "only a package")
                .check(PRODUCTION);
    }

    /**
     * The runtime depends on the adapter only through the listed edges. Proof that the rule holds, planted on the
     * production tree and removed: a static field {@code SqliteSavedViewStore.class} in {@code SqliteTransactionRunner}
     * (a class that is not an origin of the list) failed this method with "SqliteTransactionRunner -> SqliteSavedViewStore",
     * and a static field {@code SqliteSyncStateStore.class} in {@code SqliteServerMaintenance} (an origin whose list holds
     * one target) failed it with "SqliteServerMaintenance -> SqliteSyncStateStore"; the exactness test and the text scan
     * failed on both, naming them. Intention: no class of the runtime depends on a class of the adapter beside the
     * listed edges.
     */
    @Test
    void theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges() {
        runtimeDependsOnTheAdapterOnlyThrough(RUNTIME_TO_ADAPTER_EDGES).check(PRODUCTION);
    }

    @Test
    void theRuleRefusesAnEdgeOfTheRuntimeToTheAdapterThatTheListDoesNotName() {
        Map<String, Set<String>> withoutOneEdge = Map.of(
                "SqliteOperationRuntime", Set.of("SqliteSavedViewStore"),
                "SqliteServerMaintenance", Set.of("SqliteSpecificationKnowledgeStore"));

        AssertionError refused = assertThrows(AssertionError.class,
                () -> runtimeDependsOnTheAdapterOnlyThrough(withoutOneEdge).check(PRODUCTION));

        String message = refused.getMessage();
        assertTrue(message.contains("SqliteOperationRuntime -> SqliteSyncStateStore")
                        && message.contains("ADR-0158"),
                message);
    }

    @Test
    void theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes() throws IOException {
        SortedSet<String> measured = new TreeSet<>(bytecodeEdgesOfTheRuntimeToTheAdapter());
        measured.addAll(textEdgesOfTheRuntimeToTheAdapter(RepositoryRoot.locate().resolve(RUNTIME_SOURCES)));
        SortedSet<String> listed = arrows(RUNTIME_TO_ADAPTER_EDGES);

        assertTrue(measured.stream().anyMatch(arrow -> arrow.startsWith("SqliteOperationRuntime -> "))
                        && measured.stream().anyMatch(arrow -> arrow.startsWith("SqliteServerMaintenance -> ")),
                () -> "the edges were measured on " + RUNTIME_SOURCES + " and its classes: " + measured);
        SortedSet<String> appeared = new TreeSet<>(measured);
        appeared.removeAll(listed);
        SortedSet<String> disappeared = new TreeSet<>(listed);
        disappeared.removeAll(measured);
        assertEquals(new TreeSet<>(), appeared, "a class of " + RUNTIME + " depends on a class of " + ADAPTER
                + " that RUNTIME_TO_ADAPTER_EDGES does not list: the list only shrinks, so reach the store through a "
                + "class that is already an origin of the list, or replace the decision record that bounds it by a "
                + "consolidated one that names the edge");
        assertEquals(new TreeSet<>(), disappeared, "an edge of RUNTIME_TO_ADAPTER_EDGES is gone: remove it from the "
                + "list and lower its ratchet in config/debt-counter-ratchets.properties");
    }

    /**
     * The text sees what the bytecode does not: a class of the adapter that a runtime source names and that leaves no
     * dependency behind, such as a compile-time constant that {@code javac} inlined. Intention: this name must not
     * appear in a runtime source beside the listed edges.
     */
    @Test
    void noSourceOfTheRuntimeNamesAClassOfTheAdapterBesideTheListedEdges() throws IOException {
        SortedSet<String> named = textEdgesOfTheRuntimeToTheAdapter(RepositoryRoot.locate().resolve(RUNTIME_SOURCES));
        SortedSet<String> unlisted = new TreeSet<>(named);
        unlisted.removeAll(arrows(RUNTIME_TO_ADAPTER_EDGES));

        assertTrue(named.size() > 1, () -> "the runtime sources were read from " + RUNTIME_SOURCES + ": " + named);
        assertEquals(new TreeSet<>(), unlisted, "a source of " + RUNTIME + " names a class of " + ADAPTER
                + " beside the listed edges: a constant read this way leaves no dependency for the bytecode rule");
    }

    @Test
    void theTextScanOfTheRuntimeReadsNamesOutsideCommentsAndRefusesAWholePackage(@TempDir Path sources)
            throws IOException {
        Files.writeString(sources.resolve("Reads.java"), """
                package com.morpheus.store.sqlite.runtime;

                import com.morpheus.store.sqlite.adapter.SqliteSavedViewStore;

                /** Mentions com.morpheus.store.sqlite.adapter.SqlitePolicyPackStore in a comment. */
                class Reads {
                    // com.morpheus.store.sqlite.adapter.SqliteSyncStateStore
                    Object value = com.morpheus.store.sqlite.adapter.SqlitePortfolioStore.class;
                }
                """);
        Files.writeString(sources.resolve("Wide.java"), """
                package com.morpheus.store.sqlite.runtime;

                import com.morpheus.store.sqlite.adapter.*;

                class Wide {
                }
                """);

        assertEquals(new TreeSet<>(List.of("Reads -> SqlitePortfolioStore", "Reads -> SqliteSavedViewStore",
                        "Wide -> *")),
                textEdgesOfTheRuntimeToTheAdapter(sources));
    }

    private static ArchRule runtimeDependsOnTheAdapterOnlyThrough(Map<String, Set<String>> edges) {
        return classes()
                .that().resideInAPackage(RUNTIME + "..")
                .should(dependOnTheAdapterOnlyThrough(edges))
                .because("the adapter runs on the runtime, and the runtime builds the stores of an operation through "
                        + "the edges that RUNTIME_TO_ADAPTER_EDGES lists: a class that depends on a store beside them "
                        + "closes a cycle between the two packages that ADR-0158 does not bound");
    }

    private static ArchCondition<JavaClass> dependOnTheAdapterOnlyThrough(Map<String, Set<String>> edges) {
        return new ArchCondition<>("depend on a class of " + ADAPTER + " only through the listed edges") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass().getBaseComponentType();
                    String from = topLevelSimpleName(origin);
                    if (isInTheAdapter(target)
                            && !edges.getOrDefault(from, Set.of()).contains(topLevelSimpleName(target))) {
                        events.add(SimpleConditionEvent.violated(dependency,
                                from + " -> " + topLevelSimpleName(target) + " is not a listed edge of the runtime "
                                        + "to its adapter (ADR-0158): " + dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static SortedSet<String> bytecodeEdgesOfTheRuntimeToTheAdapter() {
        SortedSet<String> edges = new TreeSet<>();
        for (JavaClass origin : PRODUCTION) {
            if (!isInTheRuntime(origin)) {
                continue;
            }
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass().getBaseComponentType();
                if (isInTheAdapter(target)) {
                    edges.add(topLevelSimpleName(origin) + " -> " + topLevelSimpleName(target));
                }
            }
        }
        return edges;
    }

    /** The classes of the adapter that each runtime source names, outside its comments, by top-level origin. */
    private static SortedSet<String> textEdgesOfTheRuntimeToTheAdapter(Path sources) throws IOException {
        SortedSet<String> edges = new TreeSet<>();
        List<Path> files;
        try (Stream<Path> tree = Files.walk(sources)) {
            files = tree.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        for (Path file : files) {
            String origin = file.getFileName().toString().replace(".java", "");
            Matcher named = ADAPTER_NAME.matcher(RefusalPathTextArchitectureTest.withoutComments(Files.readString(file)));
            while (named.find()) {
                edges.add(origin + " -> " + named.group(1));
            }
        }
        return edges;
    }

    private static SortedSet<String> arrows(Map<String, Set<String>> edges) {
        SortedSet<String> arrows = new TreeSet<>();
        edges.forEach((origin, targets) -> targets.forEach(target -> arrows.add(origin + " -> " + target)));
        return arrows;
    }

    private static boolean isInTheAdapter(JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        return packageName.equals(ADAPTER) || packageName.startsWith(ADAPTER + ".");
    }

    private static boolean isInTheRuntime(JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        return packageName.equals(RUNTIME) || packageName.startsWith(RUNTIME + ".");
    }

    private static String topLevelSimpleName(JavaClass javaClass) {
        String name = javaClass.getName().substring(javaClass.getPackageName().length() + 1);
        int nested = name.indexOf('$');
        return nested < 0 ? name : name.substring(0, nested);
    }

    private static List<Path> mainSourceRootsOutsideTheStore(Path root) throws IOException {
        try (Stream<Path> modules = Files.list(root)) {
            return modules
                    .filter(Files::isDirectory)
                    .filter(module -> !module.getFileName().toString().equals(STORE_MODULE))
                    .map(module -> module.resolve("src/main/java"))
                    .filter(Files::isDirectory)
                    .sorted()
                    .toList();
        }
    }
}
