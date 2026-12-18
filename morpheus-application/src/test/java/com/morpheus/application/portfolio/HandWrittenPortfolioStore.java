package com.morpheus.application.portfolio;

import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.CrossProjectReferenceId;
import com.morpheus.domain.portfolio.PortfolioDefinition;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioFreshness;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.portfolio.PortfolioMembership;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * A portfolio port written by hand, because the application module cannot depend on the memory store. The lists of
 * portfolios, memberships and freshness are returned in insertion order so that the services, not the store, are the
 * ones that order what they answer. The reads of references are the ones a store owns, and each one answers in the
 * order of the reference identities, as the shipped stores do.
 *
 * <p>{@link #refuseFullReferenceRead()} turns the read of every reference of a portfolio into a failure, and
 * {@link #referencesHanded()} counts the references the bounded reads have handed to a service: the two measures that
 * keep a service from loading a whole table to answer one page.
 */
final class HandWrittenPortfolioStore implements PortfolioStore {
    private final List<PortfolioDefinition> portfolios = new ArrayList<>();
    private final List<PortfolioMembership> memberships = new ArrayList<>();
    private final List<CrossProjectReference> references = new ArrayList<>();
    private final List<PortfolioFreshness> freshness = new ArrayList<>();
    private boolean fullReferenceReadRefused;
    private int referencesHanded;

    void refuseFullReferenceRead() {
        fullReferenceReadRefused = true;
    }

    int referencesHanded() {
        return referencesHanded;
    }

    @Override
    public void putPortfolio(PortfolioDefinition portfolio) {
        portfolios.removeIf(item -> item.id().equals(portfolio.id()));
        portfolios.add(portfolio);
    }

    @Override
    public Optional<PortfolioDefinition> findPortfolio(PortfolioId portfolioId) {
        return portfolios.stream().filter(item -> item.id().equals(portfolioId)).findFirst();
    }

    @Override
    public List<PortfolioDefinition> listPortfolios() {
        return List.copyOf(portfolios);
    }

    @Override
    public void putMembership(PortfolioMembership membership) {
        memberships.removeIf(item -> item.portfolioId().equals(membership.portfolioId())
                && item.projectId().equals(membership.projectId()));
        memberships.add(membership);
    }

    @Override
    public Optional<PortfolioMembership> findMembership(PortfolioId portfolioId, ProjectSpecificationId projectId) {
        return memberships.stream()
                .filter(item -> item.portfolioId().equals(portfolioId) && item.projectId().equals(projectId))
                .findFirst();
    }

    @Override
    public List<PortfolioMembership> listMemberships(PortfolioId portfolioId) {
        return memberships.stream().filter(item -> item.portfolioId().equals(portfolioId)).toList();
    }

    @Override
    public void putReference(CrossProjectReference reference) {
        references.add(reference);
    }

    @Override
    public Optional<CrossProjectReference> findReference(CrossProjectReferenceId referenceId) {
        return references.stream().filter(item -> item.id().equals(referenceId)).findFirst();
    }

    @Override
    public List<CrossProjectReference> listReferences(PortfolioId portfolioId) {
        if (fullReferenceReadRefused) {
            throw new AssertionError("a service must not read every reference of a portfolio");
        }
        return referencesOf(portfolioId).toList();
    }

    @Override
    public List<CrossProjectReference> referencePage(PortfolioId portfolioId, int offset, int limit) {
        return handed(referencesOf(portfolioId).skip(offset).limit(limit).toList());
    }

    @Override
    public List<CrossProjectReference> projectReferencePage(
            PortfolioId portfolioId,
            ProjectSpecificationId projectId,
            int offset,
            int limit) {
        return handed(referencesOf(portfolioId)
                .filter(item -> item.source().projectId().equals(projectId)
                        || item.target().projectId().equals(projectId))
                .skip(offset)
                .limit(limit)
                .toList());
    }

    @Override
    public int countReferences(PortfolioId portfolioId) {
        return Math.toIntExact(referencesOf(portfolioId).count());
    }

    @Override
    public List<CrossProjectReference> conflictingReferences(PortfolioId portfolioId) {
        List<CrossProjectReference> all = referencesOf(portfolioId).toList();
        return handed(all.stream()
                .filter(item -> all.stream()
                        .filter(other -> other.source().equals(item.source())
                                && other.relation().equals(item.relation()))
                        .map(CrossProjectReference::target)
                        .distinct()
                        .count() > 1)
                .toList());
    }

    @Override
    public Optional<CrossProjectReference> findObservation(CrossProjectReference candidate) {
        return referencesOf(candidate.portfolioId())
                .filter(item -> item.source().equals(candidate.source())
                        && item.target().equals(candidate.target())
                        && item.relation().equals(candidate.relation())
                        && item.providerId().equals(candidate.providerId())
                        && item.sourceLocator().equals(candidate.sourceLocator())
                        && item.evidenceId().equals(candidate.evidenceId()))
                .findFirst()
                .map(found -> handed(List.of(found)).getFirst());
    }

    @Override
    public List<CrossProjectReference> outgoing(PortfolioId portfolioId, PortfolioEntityRef source) {
        return referencesOf(portfolioId).filter(item -> item.source().equals(source)).toList();
    }

    @Override
    public List<CrossProjectReference> incoming(PortfolioId portfolioId, PortfolioEntityRef target) {
        return referencesOf(portfolioId).filter(item -> item.target().equals(target)).toList();
    }

    private Stream<CrossProjectReference> referencesOf(PortfolioId portfolioId) {
        return references.stream()
                .filter(item -> item.portfolioId().equals(portfolioId))
                .sorted(Comparator.comparing(CrossProjectReference::id));
    }

    private List<CrossProjectReference> handed(List<CrossProjectReference> handedOver) {
        referencesHanded += handedOver.size();
        return handedOver;
    }

    @Override
    public void putFreshness(PortfolioFreshness observation) {
        freshness.removeIf(item -> item.portfolioId().equals(observation.portfolioId())
                && item.projectId().equals(observation.projectId()));
        freshness.add(observation);
    }

    @Override
    public Optional<PortfolioFreshness> findFreshness(PortfolioId portfolioId, ProjectSpecificationId projectId) {
        return freshness.stream()
                .filter(item -> item.portfolioId().equals(portfolioId) && item.projectId().equals(projectId))
                .findFirst();
    }

    @Override
    public List<PortfolioFreshness> listFreshness(PortfolioId portfolioId) {
        return freshness.stream().filter(item -> item.portfolioId().equals(portfolioId)).toList();
    }
}
