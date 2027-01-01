package com.morpheus.architecture;

import com.morpheus.application.identity.EntityIdentityStore;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.properties.HasName;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Production records identities by the batch of a read: {@code EntityIdentityStore} offers no other write, and
 * {@code PersistentEntityIdentityResolver} alone calls it. A loop that hands the store one binding at a time would
 * have to call {@code putAll}, or hand out a method reference to it, from somewhere else.
 *
 * <p><b>What it does not see.</b> A call made by reflection or through a proxy; a publication that runs one read per
 * identity through {@code readAndRecord}; SQL that writes {@code entity_identity_bindings} without the port. The
 * number of transactions of a publication is held by {@code SqliteEntityIdentityBatchCostTest}.</p>
 *
 * <p><b>Planted violations.</b> Seen red on 30/12/2026 with a call to {@code putAll}, then with the method reference
 * {@code identities::putAll}, each planted in {@code ProjectSynchronization}: that class was named.</p>
 */
class IdentityBatchArchitectureTest {
    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.morpheus");

    @Test
    void theStoreWritesByBatchOnly() {
        assertEquals(List.of("find", "putAll"), Arrays.stream(EntityIdentityStore.class.getDeclaredMethods())
                .map(Method::getName)
                .sorted()
                .toList());
    }

    @Test
    void theResolverOfAReadIsTheOnlyProductionCallerOfTheBatchWrite() {
        List<String> writers = PRODUCTION.stream()
                .filter(origin -> Stream.of(origin.getMethodCallsFromSelf(), origin.getMethodReferencesFromSelf())
                        .flatMap(Set::stream)
                        .anyMatch(access -> access.getName().equals("putAll")
                                && access.getTargetOwner().isAssignableTo(EntityIdentityStore.class)))
                .map(HasName::getName)
                .sorted()
                .toList();

        assertEquals(List.of("com.morpheus.application.identity.PersistentEntityIdentityResolver$PendingIdentities"),
                writers, "a publication records identities through PersistentEntityIdentityResolver.readAndRecord");
    }
}
