package com.morpheus.application.provider;

import com.morpheus.domain.provider.ProviderProbeResult;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A composition refused because a provider recognizes the workspace and cannot say that it supports it: composing the
 * others alone would leave its content out without anyone asking for it.
 */
public final class UndecidedProviderException extends IllegalStateException {
    UndecidedProviderException(List<ProviderProbeResult> undecided) {
        super("nothing was composed: a provider recognizes this workspace and cannot support it as it is: "
                + undecided.stream()
                        .map(probe -> probe.providerId().value() + "=" + probe.status())
                        .collect(Collectors.joining(", "))
                + ProbeRefusals.of(undecided));
    }
}
