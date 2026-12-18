package com.morpheus.application.portfolio;

import com.morpheus.application.store.EntityNotFoundException;
import com.morpheus.application.store.EntityStateException;
import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.PortfolioDefinition;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.portfolio.PortfolioMembership;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Deterministic project-scoped and portfolio-scoped M23 query facade. */
public final class PortfolioQueryService {
    public static final int MAX_PAGE_SIZE = 500;

    private final PortfolioStore store;

    public PortfolioQueryService(PortfolioStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    public List<PortfolioDefinition> listPortfolios(int offset, int limit) {
        return page(store.listPortfolios(), offset, limit);
    }

    public PortfolioOverview overview(PortfolioId portfolioId) {
        PortfolioDefinition portfolio = requirePortfolio(portfolioId);
        return new PortfolioOverview(
                portfolio,
                store.listMemberships(portfolioId),
                store.listFreshness(portfolioId),
                conflicts(store.conflictingReferences(portfolioId)),
                store.countReferences(portfolioId));
    }

    public List<PortfolioMembership> memberships(PortfolioId portfolioId, int offset, int limit) {
        requirePortfolio(portfolioId);
        return page(store.listMemberships(portfolioId), offset, limit);
    }

    public List<CrossProjectReference> references(PortfolioId portfolioId, int offset, int limit) {
        requirePortfolio(portfolioId);
        PageBounds bounds = pageBounds(offset, limit);
        return store.referencePage(portfolioId, bounds.offset(), bounds.limit());
    }

    public List<CrossProjectReference> projectReferences(
            PortfolioId portfolioId,
            ProjectSpecificationId projectId,
            int offset,
            int limit) {
        requirePortfolio(portfolioId);
        if (store.findMembership(portfolioId, projectId).isEmpty()) {
            throw new EntityStateException("project is not a portfolio member: " + projectId);
        }
        PageBounds bounds = pageBounds(offset, limit);
        return store.projectReferencePage(portfolioId, projectId, bounds.offset(), bounds.limit());
    }

    public List<PortfolioReferenceConflict> conflicts(PortfolioId portfolioId) {
        requirePortfolio(portfolioId);
        return conflicts(store.conflictingReferences(portfolioId));
    }

    private List<PortfolioReferenceConflict> conflicts(List<CrossProjectReference> references) {
        Map<String, List<CrossProjectReference>> grouped = new LinkedHashMap<>();
        references.stream().sorted().forEach(reference -> grouped
                .computeIfAbsent(sourceRelationKey(reference), ignored -> new ArrayList<>())
                .add(reference));
        List<PortfolioReferenceConflict> conflicts = new ArrayList<>();
        for (List<CrossProjectReference> observations : grouped.values()) {
            if (observations.stream().map(CrossProjectReference::target).distinct().count() > 1) {
                CrossProjectReference first = observations.getFirst();
                conflicts.add(new PortfolioReferenceConflict(first.source(), first.relation(), observations));
            }
        }
        return conflicts.stream().sorted().toList();
    }

    private String sourceRelationKey(CrossProjectReference reference) {
        return reference.source().projectId() + "|" + reference.source().entityType() + "|"
                + reference.source().entityId() + "|" + reference.relation();
    }

    private PortfolioDefinition requirePortfolio(PortfolioId portfolioId) {
        return store.findPortfolio(Objects.requireNonNull(portfolioId, "portfolioId"))
                .orElseThrow(() -> new EntityNotFoundException("unknown portfolio: " + portfolioId));
    }

    private record PageBounds(int offset, int limit) {
    }

    private PageBounds pageBounds(int offset, int limit) {
        if (offset < 0) {
            throw new IllegalArgumentException("offset must be non-negative");
        }
        if (limit <= 0 || limit > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_PAGE_SIZE);
        }
        return new PageBounds(offset, limit);
    }

    private <T> List<T> page(List<T> source, int offset, int limit) {
        pageBounds(offset, limit);
        if (offset >= source.size()) {
            return List.of();
        }
        return List.copyOf(source.subList(offset, Math.min(source.size(), offset + limit)));
    }
}
