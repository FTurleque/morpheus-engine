package com.morpheus.application.provider;

import com.morpheus.domain.provider.ProviderProbeResult;

import java.util.List;
import java.util.stream.Collectors;

/** The one wording of what providers answered about a workspace they recognized without supporting it. */
final class ProbeRefusals {
    private static final int MAX_REFUSAL_DIAGNOSTICS = 8;

    private ProbeRefusals() {
    }

    /**
     * Why each of these providers refused the workspace: the messages of its probe, which name sources relative to the
     * workspace and which providers write for callers outside the machine. Each begins with a separator.
     */
    static String of(List<ProviderProbeResult> probes) {
        return probes.stream()
                .flatMap(probe -> probe.diagnostics().stream()
                        .map(diagnostic -> "; " + probe.providerId().value() + ": " + diagnostic.message()))
                .limit(MAX_REFUSAL_DIAGNOSTICS)
                .collect(Collectors.joining());
    }
}
