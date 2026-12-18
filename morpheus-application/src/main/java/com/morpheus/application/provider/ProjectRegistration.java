package com.morpheus.application.provider;

import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.source.SourceLocator;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The one registration of a project, called by the CLI and by HTTP alike.
 *
 * <p>A workspace is registered with the packaged provider of highest declared priority among those that support it,
 * and the registration reports the provider it retains and the other providers that support the workspace. It is
 * refused, with nothing persisted, when no packaged provider supports the workspace
 * ({@link DiagnosticCode#NO_PROVIDER_FOUND}) or when the providers of highest priority are several
 * ({@link DiagnosticCode#MULTIPLE_PROVIDER_MATCHES}): the order of the identifiers never decides. A root that is
 * already registered answers its project and its recorded provider, which a later registration never changes.</p>
 */
public final class ProjectRegistration {
    private static final int MAX_REFUSAL_DIAGNOSTICS = 8;

    private final SpecificationKnowledgeStore projects;
    private final PublishableProviderCatalog catalog;

    public ProjectRegistration(SpecificationKnowledgeStore projects, PublishableProviderCatalog catalog) {
        this.projects = Objects.requireNonNull(projects, "projects");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
    }

    public Registered register(Path workspace) {
        Objects.requireNonNull(workspace, "workspace");
        SourceLocator root = SourceLocator.file(workspace.toString());
        Optional<ProjectStoreEntry> existing = projects.findProjectByRoot(root);
        List<ProviderProbeResult> probes = catalog.probeAll(workspace);
        List<PublishableProvider> supporting = probes.stream()
                .filter(ProviderProbeResult::supported)
                .map(probe -> catalog.find(probe.providerId()).orElseThrow())
                .toList();
        if (existing.isPresent()) {
            return new Registered(existing.get(), false, others(supporting, existing.get().providerId()));
        }
        if (supporting.isEmpty()) {
            throw new ProviderRegistrationRefusedException(DiagnosticCode.NO_PROVIDER_FOUND,
                    "no packaged provider supports this workspace; packaged providers: " + packagedProviders()
                            + probeRefusals(probes));
        }
        int highest = supporting.stream().mapToInt(PublishableProvider::priority).max().orElseThrow();
        List<PublishableProvider> top = supporting.stream()
                .filter(candidate -> candidate.priority() == highest)
                .toList();
        if (top.size() > 1) {
            throw new ProviderRegistrationRefusedException(DiagnosticCode.MULTIPLE_PROVIDER_MATCHES,
                    "providers " + names(top) + " support this workspace with the same priority " + highest);
        }
        ProviderId retained = top.getFirst().id();
        ProjectStoreEntry created = new ProjectStoreEntry(ProjectSpecificationId.generate(), root, retained);
        projects.putProject(created);
        return new Registered(created, true, others(supporting, retained));
    }

    private static List<ProviderId> others(List<PublishableProvider> supporting, ProviderId retained) {
        return supporting.stream()
                .map(PublishableProvider::id)
                .filter(candidate -> !candidate.equals(retained))
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    /**
     * Why each provider that recognized something in the workspace still refused it: the messages of its probe, which
     * name sources relative to the workspace and which providers write for callers outside the machine.
     */
    private static String probeRefusals(List<ProviderProbeResult> probes) {
        return probes.stream()
                .flatMap(probe -> probe.diagnostics().stream()
                        .map(diagnostic -> "; " + probe.providerId().value() + ": " + diagnostic.message()))
                .limit(MAX_REFUSAL_DIAGNOSTICS)
                .collect(Collectors.joining());
    }

    private static String names(List<PublishableProvider> candidates) {
        return candidates.stream()
                .map(candidate -> candidate.id().value())
                .sorted()
                .collect(Collectors.joining(", "));
    }

    private String packagedProviders() {
        return catalog.providers().isEmpty()
                ? "none"
                : catalog.providers().stream().map(provider -> provider.id().value()).collect(Collectors.joining(", "));
    }

    /**
     * What a registration answers: the project, whether this call created it, and the other packaged providers that
     * support its workspace.
     */
    public record Registered(ProjectStoreEntry project, boolean created, List<ProviderId> otherProviders) {
        public Registered {
            Objects.requireNonNull(project, "project");
            otherProviders = List.copyOf(Objects.requireNonNull(otherProviders, "otherProviders"));
        }
    }
}
