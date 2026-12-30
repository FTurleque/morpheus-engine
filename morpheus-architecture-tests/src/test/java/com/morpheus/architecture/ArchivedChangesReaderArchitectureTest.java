package com.morpheus.architecture;

import com.morpheus.application.query.BusinessContentQueryService;
import com.morpheus.application.query.ChangeContextQueryService;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code findSnapshotContent} returns the changes the source archived with the current ones; every reader starts from
 * {@code findUnarchivedContent}, so that no reader decides on its own what an archived change is worth.
 *
 * <p>The classes that read the whole content are listed by name with their reason, and a listed class that stops
 * calling or referencing the method is refused, so the list cannot outlive its reasons.</p>
 *
 * <p>The rule and the check of the list examine accesses: a call and a method reference alike. Violation planted on 30
 * December 2026 and withdrawn: {@code store::findSnapshotContent} written in an unnamed class of
 * {@code com.morpheus.application.query} failed the rule, naming that class.</p>
 */
class ArchivedChangesReaderArchitectureTest {

    private static final DescribedPredicate<JavaAccess<?>> THE_WHOLE_CONTENT_READ =
            AccessRules.methodNamed("findSnapshotContent");

    private static final Map<Class<?>, String> WHOLE_CONTENT_READERS = Map.of(
            BusinessContentQueryService.class,
            "serves the archived filter and the content of a change the caller names",
            ChangeContextQueryService.class,
            "gives the context of a change the caller names");

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void onlyTheNamedReadersSeeTheArchivedChangesOfASnapshot() {
        noClasses()
                .that().doNotBelongToAnyOf(WHOLE_CONTENT_READERS.keySet().toArray(Class<?>[]::new))
                .and().areNotAssignableTo(SnapshotBusinessContentStore.class)
                .should().accessTargetWhere(THE_WHOLE_CONTENT_READ)
                .because("a reader starts from findUnarchivedContent, which leaves out the archived changes and what "
                        + "they own; a reader asked for an archived change is added to WHOLE_CONTENT_READERS with its reason")
                .check(classes);
    }

    @Test
    void everyNamedReaderStillReadsTheWholeContent() {
        Set<String> expected = new TreeSet<>();
        Set<String> actual = new TreeSet<>();
        for (Class<?> type : WHOLE_CONTENT_READERS.keySet()) {
            expected.add(type.getName());
            if (classes.get(type).getAccessesFromSelf().stream().anyMatch(THE_WHOLE_CONTENT_READ)) {
                actual.add(type.getName());
            }
        }

        assertEquals(expected, actual,
                "a class listed in WHOLE_CONTENT_READERS no longer reads the whole content; remove it from the list");
    }
}
