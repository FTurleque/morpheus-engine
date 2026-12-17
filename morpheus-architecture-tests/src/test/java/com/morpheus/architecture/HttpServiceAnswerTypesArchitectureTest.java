package com.morpheus.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.EvaluationResult;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A public method of an HTTP adapter service declares the type of the answer it returns, never {@code Object}.
 *
 * <p>The services are the {@code *ApiService} classes of {@code com.morpheus.api}; the routers carry what they return
 * to {@code ApiSuccess}, whose {@code data} stays an {@code Object} because it carries every answer. Erasing the type
 * at the service hides a change of shape from the compiler: a facade that delegated to a method of another shape
 * would still compile. The type is the static type of what the method already returns, so no response changes.</p>
 *
 * <p>The mechanism is the bytecode rule alone: the proposition is "no method returns {@code Object}", which the raw
 * return type states, a generic {@code <T> T} included; a text ban on {@code public Object} would miss it and would
 * read comments. The rule cannot be satisfied by a constant, so no text twin is kept (cf. {@code rules/architecture.md}).</p>
 *
 * <p>Broken before acceptance, 18/12/2026: {@code public Object health()} planted in {@code MorpheusApiService}
 * failed {@link #aPublicServiceMethodDeclaresTheTypeOfItsAnswer()} with {@code Method <com.morpheus.api.MorpheusApiService.health()>
 * has raw return type java.lang.Object}, then the tree was restored. Before the typing, {@code grep "public Object "}
 * counted 91 such methods in fifteen of the nineteen services.</p>
 */
class HttpServiceAnswerTypesArchitectureTest {

    private static final String SERVICES_PACKAGE = "com.morpheus.api";
    private static final String SERVICE_SUFFIX = "ApiService";
    private static final String FIXTURES_PACKAGE = "com.morpheus.architecture";

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(SERVICES_PACKAGE);

    private static ArchRule answersAreTyped(String servicesPackage) {
        return methods()
                .that().arePublic()
                .and().areDeclaredInClassesThat(resideInAPackage(servicesPackage)
                        .and(describe("have a simple name ending in " + SERVICE_SUFFIX,
                                javaClass -> javaClass.getSimpleName().endsWith(SERVICE_SUFFIX))))
                .should().notHaveRawReturnType(Object.class)
                .because("a service that returns Object hides the shape of its answer from the compiler; "
                        + "declare the type the method already returns (a payload map, a public view, a page, "
                        + "a result record)");
    }

    @Test
    void aPublicServiceMethodDeclaresTheTypeOfItsAnswer() {
        answersAreTyped(SERVICES_PACKAGE).check(PRODUCTION);
    }

    @Test
    void aServiceThatReturnsObjectIsRefusedByNameWithTheRemedy() {
        EvaluationResult result = answersAreTyped(FIXTURES_PACKAGE)
                .evaluate(new ClassFileImporter().importClasses(PlantedApiService.class));

        assertTrue(result.hasViolation(), "a public method that returns Object must be refused");
        String report = String.join("\n", result.getFailureReport().getDetails());
        assertTrue(report.contains("PlantedApiService.summary()"), report);
        assertTrue(report.contains("PlantedApiService.generic()"),
                () -> "a generic method erased to Object is refused too: " + report);
        assertEquals(2, result.getFailureReport().getDetails().size(), report);
    }

    @Test
    void aMethodThatIsNotPublicIsNotJudged() {
        EvaluationResult result = answersAreTyped(FIXTURES_PACKAGE)
                .evaluate(new ClassFileImporter().importClasses(PlantedApiService.class));

        assertFalse(String.join("\n", result.getFailureReport().getDetails()).contains("hidden()"),
                "a private method that returns Object is not an answer a router receives");
    }

    @Test
    void theRuleHasServicesToJudge() {
        long judged = PRODUCTION.stream()
                .filter(javaClass -> javaClass.getPackageName().equals(SERVICES_PACKAGE))
                .filter(javaClass -> !javaClass.isNestedClass() && javaClass.getSimpleName().endsWith(SERVICE_SUFFIX))
                .flatMap(javaClass -> javaClass.getMethods().stream())
                .filter(method -> method.getModifiers().contains(JavaModifier.PUBLIC))
                .count();
        assertTrue(judged > 0, "no public service method is selected: the rule would pass on nothing");
    }

    /** Plants the violations the rule must refuse; it is judged under {@link #FIXTURES_PACKAGE}, never in production. */
    public static final class PlantedApiService {
        public Object summary() {
            return "summary";
        }

        public <T> T generic() {
            return null;
        }

        @SuppressWarnings("unused")
        private Object hidden() {
            return "hidden";
        }
    }
}
