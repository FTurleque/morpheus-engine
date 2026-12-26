package com.morpheus.architecture;

import com.morpheus.application.sync.IncrementalSyncService;
import com.morpheus.application.sync.ProjectSynchronization;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A project is synchronized by one use case, {@link ProjectSynchronization}, whatever surface asks for it: no class of
 * a transport depends on the planner {@link IncrementalSyncService}, whose plan has to be closed on every outcome.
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

    @Test
    void theRuleExaminesTheThreeTransportsAndTheClassOfEachThatSynchronizes() {
        for (String transport : TRANSPORTS) {
            assertTrue(PRODUCTION.stream().anyMatch(type -> type.getPackageName().startsWith(transport)),
                    "no production class of " + transport + " is imported");
        }
        Set<String> synchronizing = PRODUCTION.stream()
                .filter(type -> type.getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> dependency.getTargetClass().isEquivalentTo(ProjectSynchronization.class)))
                .map(JavaClass::getName)
                .collect(Collectors.toSet());
        assertEquals(Set.of("com.morpheus.api.MorpheusProjectSyncApiService",
                "com.morpheus.cli.command.MorpheusProjectCli",
                "com.morpheus.mcp.MorpheusProjectMcpTools"), synchronizing);
    }
}
