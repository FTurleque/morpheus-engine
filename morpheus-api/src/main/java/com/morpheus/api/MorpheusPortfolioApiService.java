package com.morpheus.api;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.portfolio.PortfolioPublicViews;
import com.morpheus.application.portfolio.PortfolioQueryService;
import com.morpheus.application.portfolio.PortfolioRegistryService;
import com.morpheus.application.portfolio.PortfolioTraversalDirection;
import com.morpheus.application.portfolio.PortfolioTraversalService;
import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioFreshnessState;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** HTTP-facing M23 service; transport parsing stays separate from portfolio business semantics. */
public final class MorpheusPortfolioApiService {
    private final Path databasePath;
    private final OperationalRecorder recorder;

    public MorpheusPortfolioApiService(Path databasePath, OperationalRecorder recorder) {
        this.databasePath = Objects.requireNonNull(databasePath, "databasePath").toAbsolutePath().normalize();
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    public PortfolioPublicViews.PortfolioView create(CreatePortfolioRequest request) {
        Objects.requireNonNull(request, "request");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.portfolio(new PortfolioRegistryService(store).create(requireText(request.name(), "name")));
        }
    }

    public PortfolioPublicViews.MembershipView registerProject(String portfolioId, RegisterProjectRequest request) {
        Objects.requireNonNull(request, "request");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.membership(new PortfolioRegistryService(store).registerProject(
                    PortfolioId.parse(portfolioId),
                    ProjectSpecificationId.parse(requireText(request.projectId(), "projectId")),
                    requireText(request.name(), "name"),
                    optional(request.workspace()).map(SourceLocator::file),
                    optional(request.repository()).map(MorpheusPortfolioApiService::locator),
                    providers(request.providers())));
        }
    }

    public PortfolioPublicViews.MembershipView markMissing(String portfolioId, String projectId) {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.membership(new PortfolioRegistryService(store).markMissing(
                    PortfolioId.parse(portfolioId), ProjectSpecificationId.parse(projectId)));
        }
    }

    public PortfolioPublicViews.FreshnessView observeFreshness(String portfolioId, String projectId, FreshnessRequest request) {
        Objects.requireNonNull(request, "request");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.freshness(new PortfolioRegistryService(store).observeFreshness(
                    PortfolioId.parse(portfolioId),
                    ProjectSpecificationId.parse(projectId),
                    PortfolioFreshnessState.valueOf(requireText(request.state(), "state").toUpperCase(Locale.ROOT)),
                    optional(request.revision()),
                    optional(request.explanation())));
        }
    }

    public PortfolioPublicViews.ReferenceView addReference(String portfolioId, CrossProjectReferenceRequest request) {
        Objects.requireNonNull(request, "request");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.reference(new PortfolioRegistryService(store).addReference(
                    PortfolioId.parse(portfolioId),
                    entity(request.sourceProjectId(), request.sourceType(), request.sourceId(), "source"),
                    entity(request.targetProjectId(), request.targetType(), request.targetId(), "target"),
                    requireText(request.relation(), "relation"),
                    new ProviderId(requireText(request.providerId(), "providerId")),
                    optional(request.sourceLocator()).map(MorpheusPortfolioApiService::locator),
                    optional(request.evidenceId()).map(EvidenceId::parse)));
        }
    }

    public List<PortfolioPublicViews.PortfolioView> list(int offset, int limit) {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return new PortfolioQueryService(store).listPortfolios(offset, limit).stream()
                    .map(PortfolioPublicViews::portfolio)
                    .toList();
        }
    }

    public PortfolioPublicViews.OverviewView overview(String portfolioId) {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.overview(new PortfolioQueryService(store).overview(PortfolioId.parse(portfolioId)));
        }
    }

    public List<PortfolioPublicViews.MembershipView> members(String portfolioId, int offset, int limit) {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return new PortfolioQueryService(store).memberships(PortfolioId.parse(portfolioId), offset, limit).stream()
                    .map(PortfolioPublicViews::membership)
                    .toList();
        }
    }

    public List<PortfolioPublicViews.ReferenceView> references(String portfolioId, Optional<String> projectId, int offset, int limit) {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            PortfolioQueryService query = new PortfolioQueryService(store);
            PortfolioId id = PortfolioId.parse(portfolioId);
            List<CrossProjectReference> references = projectId
                    .map(ProjectSpecificationId::parse)
                    .map(project -> query.projectReferences(id, project, offset, limit))
                    .orElseGet(() -> query.references(id, offset, limit));
            return references.stream().map(PortfolioPublicViews::reference).toList();
        }
    }

    public List<PortfolioPublicViews.ConflictView> conflicts(String portfolioId) {
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return new PortfolioQueryService(store).conflicts(PortfolioId.parse(portfolioId)).stream()
                    .map(PortfolioPublicViews::conflict)
                    .toList();
        }
    }

    public PortfolioPublicViews.TraversalView traverse(String portfolioId, TraversalRequest request) {
        Objects.requireNonNull(request, "request");
        try (ApiRuntime runtime = new ApiRuntime(databasePath, recorder)) {
            PortfolioStore store = runtime.portfolios();
            return PortfolioPublicViews.traversal(new PortfolioTraversalService(store).traverse(
                    PortfolioId.parse(portfolioId),
                    entity(request.startProjectId(), request.startType(), request.startId(), "start"),
                    request.maxDepth() == null ? 4 : request.maxDepth(),
                    request.maxNodes() == null ? 250 : request.maxNodes(),
                    request.maxLinks() == null ? 1000 : request.maxLinks(),
                    PortfolioTraversalDirection.valueOf(optional(request.direction()).orElse("BOTH").toUpperCase(Locale.ROOT))));
        }
    }

    private static PortfolioEntityRef entity(String projectId, String type, String entityId, String prefix) {
        return new PortfolioEntityRef(
                ProjectSpecificationId.parse(requireText(projectId, prefix + "ProjectId")),
                requireText(type, prefix + "Type"),
                DomainIdentity.parse(requireText(entityId, prefix + "Id")));
    }

    private static SourceLocator locator(String encoded) {
        int separator = encoded.indexOf(':');
        if (separator <= 0 || separator == encoded.length() - 1) {
            throw new IllegalArgumentException("locator must use scheme:value syntax");
        }
        return new SourceLocator(encoded.substring(0, separator), encoded.substring(separator + 1));
    }

    private static Set<ProviderId> providers(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(encoded.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(ProviderId::new)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " must not be blank");
        return value.trim();
    }

    private static Optional<String> optional(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(item -> !item.isEmpty());
    }

    public record CreatePortfolioRequest(String name) {
    }

    public record RegisterProjectRequest(
            String projectId,
            String name,
            String workspace,
            String repository,
            String providers) {
    }

    public record FreshnessRequest(String state, String revision, String explanation) {
    }

    public record CrossProjectReferenceRequest(
            String sourceProjectId,
            String sourceType,
            String sourceId,
            String targetProjectId,
            String targetType,
            String targetId,
            String relation,
            String providerId,
            String sourceLocator,
            String evidenceId) {
    }

    public record TraversalRequest(
            String startProjectId,
            String startType,
            String startId,
            String direction,
            Integer maxDepth,
            Integer maxNodes,
            Integer maxLinks) {
    }
}
