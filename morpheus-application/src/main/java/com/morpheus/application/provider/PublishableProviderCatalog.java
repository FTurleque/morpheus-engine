package com.morpheus.application.provider;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The providers a launcher packages, which a project is registered with and read through.
 *
 * <p>The process wiring builds one catalog and hands it to the commands and to the servers: no transport class
 * constructs a provider. A catalog that packages none refuses every registration and every read, and says so.</p>
 */
public final class PublishableProviderCatalog {
    private static final PublishableProviderCatalog NONE = new PublishableProviderCatalog(List.of());

    private final List<PublishableProvider> providers;
    private final SpecificationProviderRegistry registry;

    public PublishableProviderCatalog(Collection<PublishableProvider> providers) {
        Objects.requireNonNull(providers, "providers");
        List<PublishableProvider> sorted = new ArrayList<>(providers);
        sorted.sort(Comparator.comparing(PublishableProvider::id));
        this.registry = new SpecificationProviderRegistry(
                sorted.stream().map(PublishableProvider::provider).toList());
        this.providers = List.copyOf(sorted);
    }

    /** A catalog that packages no provider: for a server that was handed none. */
    public static PublishableProviderCatalog none() {
        return NONE;
    }

    /** The packaged providers, in the order of their identifiers. */
    public List<PublishableProvider> providers() {
        return providers;
    }

    public Optional<PublishableProvider> find(ProviderId providerId) {
        Objects.requireNonNull(providerId, "providerId");
        return providers.stream().filter(candidate -> candidate.id().equals(providerId)).findFirst();
    }

    /** The identifiers of the packaged providers as a refusal words them, in their order, or {@code none}. */
    String packagedNames() {
        return providers.isEmpty()
                ? "none"
                : providers.stream().map(provider -> provider.id().value()).collect(Collectors.joining(", "));
    }

    /**
     * The provider {@code project} was registered with, or a refusal that names it and the packaged ones when this
     * launcher does not package it.
     */
    public PublishableProvider providerOf(ProjectStoreEntry project) {
        Objects.requireNonNull(project, "project");
        return find(project.providerId())
                .orElseThrow(() -> new ProviderNotPackagedException(project.providerId(), packagedNames()));
    }

    /** What every packaged provider answers about {@code workspace}, in the order of their identifiers. */
    public List<ProviderProbeResult> probeAll(Path workspace) {
        return registry.probeAll(workspace);
    }

    /**
     * The packaged providers that support {@code workspace}, in the order of their identifiers, for a caller that
     * publishes the content of them all. A provider that does not support it and reports no error is left out.
     *
     * @throws UndecidedProviderException when a probe answers INVALID or AMBIGUOUS, or UNSUPPORTED with an error: that
     *         provider recognizes sources it cannot read, and leaving it out would drop its content without a word
     */
    public List<PublishableProvider> supporting(Path workspace) {
        List<ProviderProbeResult> probes = probeAll(workspace);
        List<ProviderProbeResult> undecided = probes.stream()
                .filter(PublishableProviderCatalog::isUndecided)
                .toList();
        if (!undecided.isEmpty()) {
            throw new UndecidedProviderException(undecided);
        }
        return probes.stream()
                .filter(ProviderProbeResult::supported)
                .map(probe -> find(probe.providerId()).orElseThrow())
                .toList();
    }

    private static boolean isUndecided(ProviderProbeResult probe) {
        return switch (probe.status()) {
            case INVALID, AMBIGUOUS -> true;
            case UNSUPPORTED -> probe.diagnostics().stream()
                    .anyMatch(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR);
            case SUPPORTED -> false;
        };
    }
}
