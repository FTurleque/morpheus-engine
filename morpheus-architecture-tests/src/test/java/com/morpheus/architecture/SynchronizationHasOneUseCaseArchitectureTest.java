package com.morpheus.architecture;

import com.morpheus.application.ingestion.ObservedProjectSnapshotPublisher;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.sync.IncrementalSyncService;
import com.morpheus.application.sync.ProjectCompositionSynchronization;
import com.morpheus.application.sync.ProjectSynchronization;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongToAnyOf;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A project is synchronized by a use case of the application, whatever surface asks for it: through its provider alone
 * by {@link ProjectSynchronization}, through every provider by {@link ProjectCompositionSynchronization}. No class of a
 * transport depends on the planner {@link IncrementalSyncService}, whose plan has to be closed on every outcome, nor
 * on the publication of a snapshot, whose states have to be written in their order.
 */
class SynchronizationHasOneUseCaseArchitectureTest {
    private static final String[] TRANSPORTS = {"com.morpheus.cli", "com.morpheus.api", "com.morpheus.mcp"};

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(TRANSPORTS);

    /**
     * The planner declares no compile-time constant, so the rule alone covers it. Violation planted on 26 December
     * 2026 and withdrawn: a field typed {@code IncrementalSyncService} in {@code MorpheusProjectCli} and one in
     * {@code MorpheusMcpRuntime} failed this rule, naming both classes.
     */
    @Test
    void noTransportDependsOnTheSynchronizationPlanner() {
        noClasses()
                .that().resideInAnyPackage("com.morpheus.cli..", "com.morpheus.api..", "com.morpheus.mcp..")
                .should().dependOnClassesThat().areAssignableTo(IncrementalSyncService.class)
                .because("a surface that prepares a plan itself decides alone how a failed synchronization is "
                        + "closed, and two surfaces then leave two states for one outcome; it calls "
                        + "ProjectSynchronization")
                .check(PRODUCTION);
    }

    /**
     * Neither service declares a compile-time constant, so the rule alone covers them. Violation planted on 30
     * December 2026 and withdrawn: a field typed {@code ProjectSnapshotImportService} in {@code MorpheusCompositionCli}
     * and one typed {@code ObservedProjectSnapshotPublisher} in {@code MorpheusProjectSyncApiService} failed this rule,
     * naming both classes.
     */
    @Test
    void noTransportPublishesASnapshotItself() {
        noClasses()
                .that().resideInAnyPackage("com.morpheus.cli..", "com.morpheus.api..", "com.morpheus.mcp..")
                .should().dependOnClassesThat(belongToAnyOf(
                        ProjectSnapshotImportService.class, ObservedProjectSnapshotPublisher.class))
                .because("a surface that publishes by itself leaves out the composition state or the synchronization "
                        + "state; it calls ProjectSynchronization or ProjectCompositionSynchronization")
                .check(PRODUCTION);
    }

    /**
     * Replacing a composition removes the content of the other providers: only the user, at the command line, asks for
     * it. Violation planted on 30 December 2026 and withdrawn: calls to {@code replaceComposition} in {@code
     * MorpheusProjectSyncApiService} and in {@code MorpheusProjectMcpTools} made this test name both classes.
     */
    @Test
    void onlyTheCommandLineReplacesAComposition() {
        Set<String> replacing = PRODUCTION.stream()
                .filter(type -> type.getMethodCallsFromSelf().stream()
                        .anyMatch(call -> call.getTargetOwner().isEquivalentTo(ProjectSynchronization.class)
                                && call.getName().equals("replaceComposition")))
                .map(JavaClass::getName)
                .collect(Collectors.toSet());

        assertEquals(Set.of("com.morpheus.cli.command.MorpheusProjectCli"), replacing);
    }

    @Test
    void theRuleExaminesTheThreeTransportsAndTheClassOfEachThatSynchronizes() {
        for (String transport : TRANSPORTS) {
            assertTrue(PRODUCTION.stream().anyMatch(type -> type.getPackageName().startsWith(transport)),
                    "no production class of " + transport + " is imported");
        }
        assertEquals(Set.of("com.morpheus.api.MorpheusProjectSyncApiService",
                "com.morpheus.cli.command.MorpheusProjectCli",
                "com.morpheus.mcp.MorpheusProjectMcpTools"), dependingOn(ProjectSynchronization.class));
        assertEquals(Set.of("com.morpheus.cli.command.MorpheusCompositionCli"),
                dependingOn(ProjectCompositionSynchronization.class));
    }

    private static Set<String> dependingOn(Class<?> useCase) {
        return PRODUCTION.stream()
                .filter(type -> type.getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> dependency.getTargetClass().isEquivalentTo(useCase)))
                .map(JavaClass::getName)
                .collect(Collectors.toSet());
    }
}
