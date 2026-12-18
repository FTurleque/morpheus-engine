package com.morpheus.architecture;

import com.morpheus.api.local.MorpheusHttpServer;
import com.morpheus.api.transport.MorpheusHttpFailureResponses;
import com.morpheus.api.transport.MorpheusHttpResponseWriter;
import com.morpheus.api.transport.UnforeseenFailureTrace;
import com.morpheus.application.history.PublishedHistoryException;
import com.morpheus.application.store.KnowledgeStoreException;
import com.morpheus.architecture.failuremapping.fixture.FailureMappingFixtures;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.TryCatchBlock;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The local HTTP adapter decides which failure becomes which status and code in one place,
 * {@link MorpheusHttpFailureResponses}, and nowhere else (AUD-QUA-30).
 *
 * <p>Five handlers once wrote the same ladder of {@code catch} clauses and drifted: a conflict of published history was
 * a 409 under the local server and a 500 under a router, and the reasoning router had no 409 at all. Two rules keep it
 * from coming back, each on the bytecode, because the intention is about what a class catches and calls, not about a
 * word it spells:</p>
 *
 * <ul>
 *   <li>no class of {@code com.morpheus.api.local} or {@code com.morpheus.api.routes} catches a storage failure, a
 *       published-history failure or an illegal state, or a type that specializes one of them, to answer it by
 *       itself: a router names its own failures as {@link MorpheusHttpFailureResponses.Mapping}s, and the table, which
 *       the five handlers ask for the answer, owns the rest;</li>
 *   <li>no class of {@code com.morpheus.api} but the table and the classes of {@link #TRACING_FACADES} calls
 *       {@link UnforeseenFailureTrace#record}: the answer to an unforeseen failure, and the counter that goes with it,
 *       are the table's.</li>
 * </ul>
 *
 * <p>A third rule requires of the local server and of every router that writes its own response that it depends on
 * the table, so a handler cannot answer failures without it.</p>
 *
 * <p><b>Not covered, stated rather than implied.</b> A {@code catch (RuntimeException)} that writes a status of its
 * own is not seen: the three families above are the ones the ladders repeated, and the third rule makes a handler that
 * keeps one also ask the table. The remote facade is outside this gate: it writes its answers through its own writer,
 * a different boundary, and is named in {@link #TRACING_FACADES}.</p>
 *
 * <p><b>Planted violation, besides the fixtures.</b> Broken before acceptance, 17/12/2026: a
 * {@code catch (IllegalStateException failure)} placed before the {@code catch (RuntimeException failure)} of
 * {@code MorpheusQueryHttpRoutes#handle}, with a call of {@code UnforeseenFailureTrace.record} in it, failed
 * {@link #noHandlerOfTheLocalAdapterAnswersAFailureOfTheCommonFamilyByItself()} and
 * {@link #onlyTheTableAndTheNamedFacadesTraceAnUnforeseenFailure()}, each naming that method and its line; the router
 * restored, both passed.</p>
 */
class HttpFailureStatusMappingArchitectureTest {

    private static final String API = "com.morpheus.api";
    private static final String TABLE = MorpheusHttpFailureResponses.class.getName();
    private static final String FIXTURE_PACKAGE = FailureMappingFixtures.class.getPackageName();

    /**
     * The classes, besides the table, that trace an unforeseen failure themselves, each with why.
     */
    private static final Map<String, String> TRACING_FACADES = Map.of(
            "com.morpheus.api.remote.MorpheusRemoteHttpServer",
            "the remote facade writes its 500 through its own response writer, with its own text, in front of the local "
                    + "server it proxies to: another boundary than the table of the local adapter");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void noHandlerOfTheLocalAdapterAnswersAFailureOfTheCommonFamilyByItself() {
        classes().that().resideInAnyPackage(API + ".local..", API + ".routes..")
                .should(notCatchAFailureOfTheCommonFamily())
                .because("a handler that catches a storage, published-history or state failure to write its status "
                        + "recopies the table, and the copies drift: ask MorpheusHttpFailureResponses, and name a "
                        + "failure of the router's own as one of its Mappings")
                .check(PRODUCTION);
    }

    @Test
    void onlyTheTableAndTheNamedFacadesTraceAnUnforeseenFailure() {
        classes().that().resideInAPackage(API + "..")
                .and(notTheTableAndNotANamedFacade())
                .should(notTraceAnUnforeseenFailure())
                .because("the table answers an unforeseen failure with one internal error and counts it once; a "
                        + "handler that traces it itself answers it a second way")
                .check(PRODUCTION);
    }

    @Test
    void theLocalServerAndEveryRouterThatWritesItsOwnResponseAskTheTable() {
        classes().that().haveFullyQualifiedName(MorpheusHttpServer.class.getName())
                .or().resideInAPackage(API + ".routes.owncontext")
                .should(dependOnTheTableWheneverItDependsOnTheWriter())
                .because("a handler that writes failures without the table has a ladder of its own")
                .check(PRODUCTION);
    }

    /** The table is judged by the first test too: it traces, and is not in the list of what is exempted. */
    @Test
    void everyNamedFacadeAndTheTableStillTraceAnUnforeseenFailure() {
        assertFalse(TRACING_FACADES.isEmpty());
        TRACING_FACADES.forEach((facade, reason) -> {
            assertFalse(reason.isBlank(), facade);
            assertTrue(PRODUCTION.contain(facade), facade + " is gone: remove it from TRACING_FACADES");
            assertTrue(tracesAnUnforeseenFailure(PRODUCTION.get(facade)),
                    facade + " no longer traces an unforeseen failure: remove it from TRACING_FACADES");
        });
        assertTrue(tracesAnUnforeseenFailure(PRODUCTION.get(TABLE)),
                "the table is the class that answers an unforeseen failure, and traces it");
    }

    @Test
    void theRulesRefuseEveryFixtureThatAnswersAFailureItselfAndNoOther() {
        JavaClasses fixtures = new ClassFileImporter().importPackages(FIXTURE_PACKAGE);
        SortedSet<String> refusedForCatching = new TreeSet<>();
        SortedSet<String> refusedForTracing = new TreeSet<>();
        fixtures.stream()
                .filter(javaClass -> javaClass.getPackageName().equals(FIXTURE_PACKAGE)
                        && javaClass.getEnclosingClass().isPresent())
                .forEach(javaClass -> {
                    if (violates(notCatchAFailureOfTheCommonFamily(), javaClass)) {
                        refusedForCatching.add(javaClass.getSimpleName());
                    }
                    if (violates(notTraceAnUnforeseenFailure(), javaClass)) {
                        refusedForTracing.add(javaClass.getSimpleName());
                    }
                });

        assertEquals(new TreeSet<>(List.of(
                        "CatchesAPublishedHistoryFailureItself",
                        "CatchesAStateConflictItself",
                        "CatchesAStorageFailureItself",
                        "CatchesASubTypeOfAStateConflictItself")),
                refusedForCatching,
                "a catch of a storage, published-history or state failure, or of a type that specializes one, is "
                        + "refused, named or in a multi-catch; a catch of RuntimeException, of IOException, of "
                        + "Exception and the handler of a try-with-resources are not");
        assertEquals(new TreeSet<>(List.of("TracesAnUnforeseenFailureItself")), refusedForTracing,
                "a call of UnforeseenFailureTrace.record is refused, and a handler that asks the table is not");
    }

    private static ArchCondition<JavaClass> dependOnTheTableWheneverItDependsOnTheWriter() {
        return new ArchCondition<>("depend on the table of failure responses whenever it depends on the response writer") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                if (dependsOn(javaClass, MorpheusHttpResponseWriter.class)
                        && !dependsOn(javaClass, MorpheusHttpFailureResponses.class)) {
                    events.add(SimpleConditionEvent.violated(javaClass, javaClass.getName() + " writes a response and "
                            + "does not ask " + MorpheusHttpFailureResponses.class.getSimpleName()
                            + " for the answer to a failure"));
                }
            }
        };
    }

    private static boolean dependsOn(JavaClass javaClass, Class<?> target) {
        return javaClass.getDirectDependenciesFromSelf().stream()
                .anyMatch(dependency -> dependency.getTargetClass().isEquivalentTo(target));
    }

    private static boolean violates(ArchCondition<JavaClass> condition, JavaClass javaClass) {
        ConditionEvents events = ConditionEvents.Factory.create();
        condition.check(javaClass, events);
        return events.containViolation();
    }

    private static ArchCondition<JavaClass> notCatchAFailureOfTheCommonFamily() {
        return new ArchCondition<>("not catch a storage, published-history or state failure to answer it") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                javaClass.getCodeUnits().stream()
                        .flatMap(codeUnit -> codeUnit.getTryCatchBlocks().stream())
                        .filter(HttpFailureStatusMappingArchitectureTest::catchesAFailureOfTheCommonFamily)
                        .forEach(block -> events.add(SimpleConditionEvent.violated(block,
                                block.getOwner().getFullName() + " catches "
                                        + String.join(" | ", commonFamilyClauses(block))
                                        + ": ask " + MorpheusHttpFailureResponses.class.getSimpleName() + " "
                                        + block.getSourceCodeLocation())));
            }
        };
    }

    private static boolean catchesAFailureOfTheCommonFamily(TryCatchBlock block) {
        return !commonFamilyClauses(block).isEmpty();
    }

    private static List<String> commonFamilyClauses(TryCatchBlock block) {
        return block.getCaughtThrowables().stream()
                .filter(caught -> caught.isAssignableTo(KnowledgeStoreException.class)
                        || caught.isAssignableTo(PublishedHistoryException.class)
                        || caught.isAssignableTo(IllegalStateException.class))
                .map(JavaClass::getName)
                .sorted()
                .toList();
    }

    private static ArchCondition<JavaClass> notTraceAnUnforeseenFailure() {
        return new ArchCondition<>("not trace an unforeseen failure") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                tracingCalls(javaClass).forEach(call -> events.add(SimpleConditionEvent.violated(call,
                        call.getOrigin().getFullName() + " calls UnforeseenFailureTrace.record: only the table "
                                + "traces an unforeseen failure " + call.getSourceCodeLocation())));
            }
        };
    }

    private static DescribedPredicate<JavaClass> notTheTableAndNotANamedFacade() {
        return new DescribedPredicate<>("not the table and not a named facade") {
            @Override
            public boolean test(JavaClass javaClass) {
                String topLevel = topLevelName(javaClass);
                return !topLevel.equals(TABLE) && !TRACING_FACADES.containsKey(topLevel);
            }
        };
    }

    private static boolean tracesAnUnforeseenFailure(JavaClass javaClass) {
        return !tracingCalls(javaClass).isEmpty();
    }

    private static List<JavaMethodCall> tracingCalls(JavaClass javaClass) {
        return javaClass.getMethodCallsFromSelf().stream()
                .filter(call -> call.getTargetOwner().isEquivalentTo(UnforeseenFailureTrace.class)
                        && call.getName().equals("record"))
                .toList();
    }

    private static String topLevelName(JavaClass javaClass) {
        String name = javaClass.getName();
        int nested = name.indexOf('$');
        return nested < 0 ? name : name.substring(0, nested);
    }
}
