package com.morpheus.architecture.refusalfamily.fixture;

import com.morpheus.application.store.KnowledgeStoreException;

import java.io.IOException;

/**
 * Exceptions inside and outside the three families a transport classifies, judged by
 * {@code ApplicationRefusalFamilyArchitectureTest}, which names the ones it must refuse.
 */
public final class RefusalFamilyFixtures {

    private RefusalFamilyFixtures() {
    }

    static class ExtendsRuntimeExceptionDirectly extends RuntimeException {
    }

    static final class ExtendsAnExceptionOutsideTheFamilies extends ExtendsRuntimeExceptionDirectly {
    }

    static final class IsChecked extends IOException {
    }

    static class IsARefusalOfState extends IllegalStateException {
    }

    static final class SpecializesARefusalOfState extends IsARefusalOfState {
    }

    static final class IsAnInvalidInput extends IllegalArgumentException {
    }

    static final class IsAFailureOfTheStore extends KnowledgeStoreException {
        IsAFailureOfTheStore() {
            super("store");
        }
    }

    static final class IsNoException {
    }
}
