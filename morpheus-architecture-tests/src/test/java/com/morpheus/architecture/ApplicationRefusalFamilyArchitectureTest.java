package com.morpheus.architecture;

import com.morpheus.application.identity.IdentityCollisionException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.application.sync.SyncStateConflictException;
import com.morpheus.architecture.refusalfamily.fixture.RefusalFamilyFixtures;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An exception the application declares descends from one of the three families the CLI, the HTTP API and the MCP server
 * classify: an invalid input ({@link IllegalArgumentException}), a refusal of state ({@link IllegalStateException}) or a
 * failure of the store ({@link KnowledgeStoreException}).
 *
 * <p>A refusal outside them is an internal error for every transport that does not name it, and a list of names per
 * transport is as many places to forget it. The intention is an inheritance, so the rule reads the compiled hierarchy:
 * an exception that specializes another is judged by all its ancestors, and a checked one is judged too.</p>
 *
 * <p>The exceptions of {@link #OUTSIDE_THE_FAMILIES} are none of the three, each with its reason; the table is exact in
 * both directions. The rule does not say whether the family an exception chose is the right one, nor that a transport
 * names no refusal to give it the answer of its family: review reads both.</p>
 *
 * <p><b>Planted violation, besides the fixtures.</b> Broken before acceptance, 30/12/2026: {@code IdentityCollisionException}
 * put back under {@code RuntimeException} failed {@link #everyExceptionOfTheApplicationDescendsFromAFamily()}, which named
 * it and the three families; the class restored, the rule passed.</p>
 */
class ApplicationRefusalFamilyArchitectureTest {
    private static final String APPLICATION = "com.morpheus.application";
    private static final String FIXTURE_PACKAGE = RefusalFamilyFixtures.class.getPackageName();
    private static final String FAMILIES = "IllegalArgumentException (invalid input), IllegalStateException (refusal of "
            + "state) or KnowledgeStoreException (failure of the store)";

    /** The exceptions that are no refusal a transport classifies, each with why. */
    private static final Map<String, String> OUTSIDE_THE_FAMILIES = Map.of(
            "com.morpheus.application.operability.OperationalExecution$OperationalExecutionException",
            "wraps a checked failure of an observed operation nobody foresaw: an internal error, and counted as one",
            "com.morpheus.application.operability.OperationalLogFileException",
            "the machine refuses the log file: the launcher answers it before any command runs",
            "com.morpheus.application.files.LocalWritePermissionHardener$LocalWritePermissionException",
            "a failure of the machine: translated where a refusal is foreseen, an internal error elsewhere",
            "com.morpheus.application.files.LocalWritePermissionHardener$UnusableAccountException",
            "the same failure of the machine, when the account of the process is the cause",
            "com.morpheus.application.query.compact.Utf8BoundedTextBuilder$LimitExceededException",
            "tells the writer of a bounded text that it is full: the formatter that fills it catches it",
            "com.morpheus.application.security.StagedCopyUnavailableException",
            "the machine cannot hold a private copy of an external JAR: the gateway of a peer translates it, and the "
                    + "worker that probes a plugin reports it",
            "com.morpheus.application.sync.WorkspaceBoundaryEscapeException",
            "checked and package-private: the scanner turns it into a failure of its scan");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(APPLICATION);

    @Test
    void everyExceptionOfTheApplicationDescendsFromAFamily() {
        classes().that().resideInAPackage(APPLICATION + "..")
                .and().areAssignableTo(Throwable.class)
                .and(areNotNamedOutsideTheFamilies())
                .should(descendFromAFamily())
                .because("a transport answers a refusal by its family: one that has none is an internal error on every "
                        + "surface that does not name it")
                .check(PRODUCTION);
    }

    @Test
    void theExaminedExceptionsHoldTheRefusalsOfASynchronization() {
        Set<String> examined = PRODUCTION.stream()
                .filter(javaClass -> javaClass.isAssignableTo(Throwable.class))
                .map(JavaClass::getName)
                .collect(Collectors.toCollection(TreeSet::new));

        assertTrue(examined.containsAll(List.of(
                IdentityCollisionException.class.getName(), SyncStateConflictException.class.getName())),
                examined::toString);
        assertTrue(examined.size() > OUTSIDE_THE_FAMILIES.size(), examined::toString);
    }

    @Test
    void everyExceptionNamedOutsideTheFamiliesIsStillOutsideThemAndSaysWhy() {
        assertFalse(OUTSIDE_THE_FAMILIES.isEmpty());
        OUTSIDE_THE_FAMILIES.forEach((name, reason) -> {
            assertFalse(reason.isBlank(), name);
            assertTrue(PRODUCTION.contain(name), name + " is gone: remove it from OUTSIDE_THE_FAMILIES");
            assertTrue(isOutsideEveryFamily(PRODUCTION.get(name)),
                    name + " descends from a family: remove it from OUTSIDE_THE_FAMILIES");
        });
    }

    @Test
    void theRuleRefusesTheFixturesOutsideTheFamiliesAndNoOtherAndNamesTheFamilies() {
        ConditionEvents events = ConditionEvents.Factory.create();
        List<JavaClass> fixtures = new ClassFileImporter().importPackages(FIXTURE_PACKAGE).stream()
                .filter(javaClass -> javaClass.isAssignableTo(Throwable.class))
                .toList();
        fixtures.forEach(fixture -> descendFromAFamily().check(fixture, events));

        List<String> refusals = events.getViolating().stream()
                .flatMap(event -> event.getDescriptionLines().stream())
                .sorted()
                .toList();
        String fixture = RefusalFamilyFixtures.class.getName() + "$";
        assertEquals(List.of(
                        refusalOf(fixture + "ExtendsAnExceptionOutsideTheFamilies"),
                        refusalOf(fixture + "ExtendsRuntimeExceptionDirectly"),
                        refusalOf(fixture + "IsChecked")),
                refusals);
        assertEquals(7, fixtures.size(), fixtures::toString);
    }

    private static ArchCondition<JavaClass> descendFromAFamily() {
        return new ArchCondition<>("descend from " + FAMILIES) {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                if (isOutsideEveryFamily(javaClass)) {
                    events.add(SimpleConditionEvent.violated(javaClass, refusalOf(javaClass.getName())));
                }
            }
        };
    }

    private static String refusalOf(String exception) {
        return exception + " descends from no family a transport classifies: extend " + FAMILIES
                + ", or name it in OUTSIDE_THE_FAMILIES with its reason";
    }

    private static boolean isOutsideEveryFamily(JavaClass javaClass) {
        return !javaClass.isAssignableTo(IllegalArgumentException.class)
                && !javaClass.isAssignableTo(IllegalStateException.class)
                && !javaClass.isAssignableTo(KnowledgeStoreException.class);
    }

    private static DescribedPredicate<JavaClass> areNotNamedOutsideTheFamilies() {
        return DescribedPredicate.describe("are not named outside the families",
                javaClass -> !OUTSIDE_THE_FAMILIES.containsKey(javaClass.getName()));
    }
}
