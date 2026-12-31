package com.morpheus.architecture;

import com.morpheus.application.history.RequirementSnapshotComparisonService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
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
 * {@code listRequirementVersions} loads every temporal state of a snapshot; a reader that only keeps CURRENT rows
 * must ask the store for CURRENT rows, so the temporal predicate runs in the persistence backend.
 *
 * <p>No class outside the stores loads the whole history: the two services that needed a non-CURRENT row, the delta
 * application and the promotion, were removed, and a new caller of {@code listRequirementVersions} is refused.</p>
 *
 * <p>The unbounded {@code listCurrentRequirementVersions(KnowledgeSnapshotId)} hands every CURRENT requirement of a
 * snapshot to its caller. A reader that returns part of them asks the store for a page, and a reader that needs their
 * number asks for a count; the classes that compute over every one of them are listed by name with that reason, and a
 * listed class that stops calling or referencing the method is refused, so the list cannot outlive its reasons.</p>
 *
 * <p>The two rules and the check of the list examine accesses: a call and a method reference alike. Violations planted
 * on 30 December 2026 and withdrawn: {@code store::listCurrentRequirementVersions} and
 * {@code store::listRequirementVersions} written in an unnamed class of {@code com.morpheus.application.query} each
 * failed its rule, naming that class.</p>
 */
class CurrentRequirementReaderArchitectureTest {

    private static final DescribedPredicate<JavaAccess<?>> THE_WHOLE_HISTORY_READ =
            AccessRules.methodNamed("listRequirementVersions");

    private static final String WHOLE_CURRENT_METHOD = "listCurrentRequirementVersions";

    private static final Map<Class<?>, String> WHOLE_CURRENT_READERS = Map.of(
            RequirementSnapshotComparisonService.class,
            "compares every CURRENT requirement of two snapshots by identity and content",
            ChangeCompletenessService.class,
            "resolves the requirements every change affects against the whole CURRENT set",
            DecisionReferenceQualityService.class,
            "roots the traceability walk at every CURRENT requirement",
            RequirementQualityService.class,
            "judges the traceability coverage of every CURRENT requirement",
            TaskQualityService.class,
            "resolves the requirements every task names against the whole CURRENT set");

    private static final DescribedPredicate<JavaAccess<?>> THE_UNBOUNDED_CURRENT_READ = AccessRules.methodWhere(
            "the unbounded " + WHOLE_CURRENT_METHOD + "(KnowledgeSnapshotId)",
            access -> access.getName().equals(WHOLE_CURRENT_METHOD)
                    && access.getTarget().getRawParameterTypes().size() == 1
                    && access.getTarget().getRawParameterTypes().getFirst().isEquivalentTo(KnowledgeSnapshotId.class));

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void everyCurrentOnlyReaderPushesTheTemporalPredicateDown() {
        noClasses()
                .that().areNotAssignableTo(VersionedRequirementStore.class)
                .should().accessTargetWhere(THE_WHOLE_HISTORY_READ)
                .because("a reader that keeps only CURRENT requirement versions must call "
                        + "listCurrentRequirementVersions so the temporal predicate is applied by the store")
                .check(classes);
    }

    @Test
    void onlyTheNamedReadersLoadEveryCurrentRequirementOfASnapshot() {
        noClasses()
                .that().doNotBelongToAnyOf(WHOLE_CURRENT_READERS.keySet().toArray(Class<?>[]::new))
                .and().areNotAssignableTo(VersionedRequirementStore.class)
                .should().accessTargetWhere(THE_UNBOUNDED_CURRENT_READ)
                .because("a reader that returns part of the CURRENT requirements asks the store for a page "
                        + "(pageCurrentRequirementVersions), a reader that needs their number asks for a count "
                        + "(countCurrentRequirementVersions); a reader that computes over every one of them is added to "
                        + "WHOLE_CURRENT_READERS with its reason")
                .check(classes);
    }

    @Test
    void everyNamedWholeCurrentReaderStillReadsTheWholePopulation() {
        Set<String> expected = new TreeSet<>();
        WHOLE_CURRENT_READERS.keySet().forEach(type -> expected.add(type.getName()));

        Set<String> actual = new TreeSet<>();
        for (Class<?> type : WHOLE_CURRENT_READERS.keySet()) {
            if (classes.get(type).getAccessesFromSelf().stream().anyMatch(THE_UNBOUNDED_CURRENT_READ)) {
                actual.add(type.getName());
            }
        }

        assertEquals(expected, actual,
                "a class listed in WHOLE_CURRENT_READERS no longer loads every CURRENT requirement; remove it from the list");
    }
}
