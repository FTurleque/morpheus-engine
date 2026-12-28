package com.morpheus.application.provider;

import com.morpheus.domain.provider.ProviderId;

/**
 * The provider a project was registered with is not one the running launcher packages: the project is not read. The
 * message names that provider and the packaged ones, never the workspace of the project.
 */
public final class ProviderNotPackagedException extends IllegalStateException {
    ProviderNotPackagedException(ProviderId providerId, String packagedNames) {
        super("the provider of this project is not packaged by this launcher: " + providerId
                + "; packaged providers: " + packagedNames);
    }
}
