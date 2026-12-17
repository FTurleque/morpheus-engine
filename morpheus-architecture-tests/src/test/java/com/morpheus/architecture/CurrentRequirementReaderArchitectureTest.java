package com.morpheus.architecture;

import com.morpheus.application.history.RequirementSnapshotComparisonService;
import com.morpheus.application.quality.ChangeCompletenessService;
import com.morpheus.application.quality.DecisionReferenceQualityService;
import com.morpheus.application.quality.RequirementQualityService;
import com.morpheus.application.quality.TaskQualityService;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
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
 * listed class that stops calling the method is refused, so the list cannot outlive its reasons.</p>
 */
class CurrentRequirementReaderArchitectureTest {

    private static final String FULL_HISTORY_METHOD = "listRequirementVersions";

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

    private static final DescribedPredicate<JavaMethodCall> THE_UNBOUNDED_CURRENT_READ = DescribedPredicate.describe(
            "the unbounded " + WHOLE_CURRENT_METHOD + "(KnowledgeSnapshotId)",
            CurrentRequirementReaderArchitectureTest::readsTheWholeCurrentPopulation);

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void everyCurrentOnlyReaderPushesTheTemporalPredicateDown() {
        noClasses()
                .that().areNotAssignableTo(VersionedRequirementStore.class)
                .should().callMethodWhere(target(name(FULL_HISTORY_METHOD)))
                .because("a reader that keeps only CURRENT requirement versions must call "
                        + "listCurrentRequirementVersions so the temporal predicate is applied by the store")
                .check(classes);
    }

    @Test
    void onlyTheNamedReadersLoadEveryCurrentRequirementOfASnapshot() {
        noClasses()
                .that().doNotBelongToAnyOf(WHOLE_CURRENT_READERS.keySet().toArray(Class<?>[]::new))
                .and().areNotAssignableTo(VersionedRequirementStore.class)
                .should().callMethodWhere(THE_UNBOUNDED_CURRENT_READ)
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
            if (classes.get(type).getMethodCallsFromSelf().stream()
                    .anyMatch(CurrentRequirementReaderArchitectureTest::readsTheWholeCurrentPopulation)) {
                actual.add(type.getName());
            }
        }

        assertEquals(expected, actual,
                "a class listed in WHOLE_CURRENT_READERS no longer loads every CURRENT requirement; remove it from the list");
    }

    private static boolean readsTheWholeCurrentPopulation(JavaMethodCall call) {
        return call.getTarget().getName().equals(WHOLE_CURRENT_METHOD)
                && call.getTarget().getRawParameterTypes().size() == 1
                && call.getTarget().getRawParameterTypes().getFirst().isEquivalentTo(KnowledgeSnapshotId.class);
    }
}
