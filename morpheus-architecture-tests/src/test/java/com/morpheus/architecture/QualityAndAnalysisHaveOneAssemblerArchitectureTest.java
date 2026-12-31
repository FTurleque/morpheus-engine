package com.morpheus.architecture;

import com.morpheus.application.analysis.ChangeAnalysisService;
import com.morpheus.application.analysis.WorkspaceChangeAnalysis;
import com.morpheus.application.quality.QualityReportService;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The quality report and the analysis of a change are each assembled once, in the application: a surface asks
 * {@link QualityReportService#fromStores} or {@link WorkspaceChangeAnalysis} and builds neither service itself.
 */
class QualityAndAnalysisHaveOneAssemblerArchitectureTest {
    private static final String[] TRANSPORTS = {"com.morpheus.cli", "com.morpheus.api", "com.morpheus.mcp"};

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(TRANSPORTS);

    /**
     * The rule forbids a construction, which bytecode always shows, so it needs no textual twin; a constructor
     * reference counts as one. Violations planted on 26 December 2026 and withdrawn: a {@code new QualityReportService}
     * in {@code MorpheusQualityCli} and a {@code new ChangeAnalysisService} in {@code MorpheusChangeAnalysisMcpTools}
     * failed this rule, which named both classes.
     */
    @Test
    void noTransportConstructsTheQualityReportOrTheChangeAnalysis() {
        noClasses()
                .that().resideInAnyPackage("com.morpheus.cli..", "com.morpheus.api..", "com.morpheus.mcp..")
                .should().accessTargetWhere(constructs(QualityReportService.class)
                        .or(constructs(ChangeAnalysisService.class)))
                .because("a surface that wires a report itself decides alone which stores it reads and which identities "
                        + "it records, and two surfaces then answer two reports of one snapshot; it calls "
                        + "QualityReportService.fromStores or WorkspaceChangeAnalysis")
                .check(PRODUCTION);
    }

    @Test
    void theRuleExaminesTheThreeTransportsAndTheClassesThatServeTheTwoReadings() {
        for (String transport : TRANSPORTS) {
            assertTrue(PRODUCTION.stream().anyMatch(type -> type.getPackageName().startsWith(transport)),
                    "no production class of " + transport + " is imported");
        }
        assertEquals(Set.of("com.morpheus.api.MorpheusDiagnosticsApiService",
                "com.morpheus.cli.command.MorpheusQualityCli",
                "com.morpheus.mcp.MorpheusQualityMcpTools"), dependingOn(QualityReportService.class));
        assertEquals(Set.of("com.morpheus.api.MorpheusChangeAnalysisApiService",
                "com.morpheus.cli.command.MorpheusChangeCli",
                "com.morpheus.mcp.MorpheusChangeAnalysisMcpTools"), dependingOn(WorkspaceChangeAnalysis.class));
    }

    private static DescribedPredicate<JavaAccess<?>> constructs(Class<?> service) {
        return DescribedPredicate.describe("constructs " + service.getSimpleName(),
                access -> access.getTargetOwner().isEquivalentTo(service)
                        && access.getName().equals(JavaConstructor.CONSTRUCTOR_NAME));
    }

    private static Set<String> dependingOn(Class<?> service) {
        return PRODUCTION.stream()
                .filter(type -> type.getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> dependency.getTargetClass().isEquivalentTo(service)))
                .map(JavaClass::getName)
                .collect(Collectors.toSet());
    }
}
