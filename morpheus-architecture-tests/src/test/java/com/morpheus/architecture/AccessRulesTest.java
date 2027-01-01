package com.morpheus.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.properties.HasName;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The predicates of {@link AccessRules} accept a call and a method or constructor reference alike, and nothing else:
 * each case names the methods of a planted class whose access the predicate accepts.
 */
class AccessRulesTest {

    private final JavaClass planted = new ClassFileImporter()
            .importClasses(Caller.class, Target.class)
            .get(Caller.class);

    @Test
    void aMethodIsSeenCalledAndReferenced() {
        Set<String> every = Set.of("callsWithoutArgument", "callsWithAName", "refersWithoutArgument",
                "refersWithAName");

        assertEquals(every, originsAccepted(AccessRules.methodNamed("take")));
        assertEquals(every, originsAccepted(AccessRules.methodOf(Target.class, "take")));
        assertEquals(Set.of(), originsAccepted(AccessRules.methodOf(Caller.class, "take")));
    }

    @Test
    void anOverloadIsSeenByItsExactParameters() {
        assertEquals(Set.of("callsWithoutArgument", "refersWithoutArgument"),
                originsAccepted(AccessRules.method(Target.class, "take")));
        assertEquals(Set.of("callsWithAName", "refersWithAName"),
                originsAccepted(AccessRules.method(Target.class, "take", String.class)));
    }

    @Test
    void aConstructorIsSeenCalledAndReferencedAndIsNoMethod() {
        assertEquals(Set.of("builds", "refersToTheConstructor"), originsAccepted(AccessRules.constructorOf(
                "the constructor of Target", owner -> owner.isEquivalentTo(Target.class))));
        assertEquals(Set.of(), originsAccepted(AccessRules.methodNamed("<init>")));
    }

    @Test
    void aFieldOfTheSameNameIsNotACodeUnit() {
        assertEquals(Set.of(), originsAccepted(AccessRules.methodNamed("name")));
        assertEquals(
                Set.of("builds", "callsWithoutArgument", "callsWithAName", "refersToTheConstructor",
                        "refersWithoutArgument", "refersWithAName"),
                AccessRules.codeUnitAccessesFrom(planted).stream()
                        .filter(access -> access.getTargetOwner().isEquivalentTo(Target.class))
                        .map(access -> access.getOrigin().getName())
                        .collect(Collectors.toSet()));
        assertEquals(Set.of("name", "take"), planted.getFieldAccessesFromSelf().stream()
                .map(HasName::getName)
                .collect(Collectors.toSet()), "the planted class reads no field: the exclusion above proves nothing");
    }

    private Set<String> originsAccepted(DescribedPredicate<? super JavaAccess<?>> predicate) {
        return planted.getAccessesFromSelf().stream()
                .filter(predicate)
                .map(access -> access.getOrigin().getName())
                .collect(Collectors.toSet());
    }

    private static final class Target {
        static String name;
        static String take;

        static void take() {
            // Empty on purpose: only an access to the method is read.
        }

        static void take(String value) {
            // Empty on purpose: only an access to the method is read.
        }
    }

    private static final class Caller {
        void callsWithoutArgument() {
            Target.take();
        }

        void callsWithAName() {
            Target.take("value");
        }

        Runnable refersWithoutArgument() {
            return Target::take;
        }

        Consumer<String> refersWithAName() {
            return Target::take;
        }

        Object builds() {
            return new Target();
        }

        Supplier<Object> refersToTheConstructor() {
            return Target::new;
        }

        String readsTheFields() {
            return Target.name + Target.take;
        }
    }
}
