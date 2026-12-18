package com.morpheus.application.provider;

import com.morpheus.domain.diagnostic.DiagnosticCode;

/** A workspace is refused at registration, under the code that names why; nothing is persisted. */
public final class ProviderRegistrationRefusedException extends IllegalStateException {
    ProviderRegistrationRefusedException(DiagnosticCode code, String detail) {
        super(code + ": " + detail);
    }
}
