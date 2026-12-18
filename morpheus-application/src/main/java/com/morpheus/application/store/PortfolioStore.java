package com.morpheus.application.store;

import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.PortfolioDefinition;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioFreshness;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.portfolio.PortfolioMembership;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.util.List;
import java.util.Optional;

/** Technology-neutral persistence boundary for M23 portfolio intelligence. */
public interface PortfolioStore {
    void putPortfolio(PortfolioDefinition portfolio);

    Optional<PortfolioDefinition> findPortfolio(PortfolioId portfolioId);

    List<PortfolioDefinition> listPortfolios();

    void putMembership(PortfolioMembership membership);

    Optional<PortfolioMembership> findMembership(PortfolioId portfolioId, ProjectSpecificationId projectId);

    List<PortfolioMembership> listMemberships(PortfolioId portfolioId);

    void putReference(CrossProjectReference reference);

    Optional<CrossProjectReference> findReference(com.morpheus.domain.portfolio.CrossProjectReferenceId referenceId);

    /**
     * Every reference of the portfolio. No production path reads it: a service asks for a page, a count or the
     * references it needs, so that its cost does not grow with the table.
     */
    List<CrossProjectReference> listReferences(PortfolioId portfolioId);

    /**
     * The references of the portfolio from {@code offset}, at most {@code limit}, in the order of the reference
     * identities. The order is total, so two pages of one read never repeat or omit a reference. A portfolio the store
     * does not know has no reference to page.
     */
    List<CrossProjectReference> referencePage(PortfolioId portfolioId, int offset, int limit);

    /**
     * The same page restricted to the references the project is the source or the target of, each reference once, in
     * the same order.
     */
    List<CrossProjectReference> projectReferencePage(
            PortfolioId portfolioId,
            ProjectSpecificationId projectId,
            int offset,
            int limit);

    /** The number of references of the portfolio, read without reading the references. */
    int countReferences(PortfolioId portfolioId);

    /**
     * The references whose source and relation are observed pointing at more than one distinct target, in the order of
     * the reference identities: the observations of the conflicts of the portfolio, and no other.
     */
    List<CrossProjectReference> conflictingReferences(PortfolioId portfolioId);

    /**
     * The reference of the candidate's portfolio observed identically to the candidate: same source, target and
     * relation, same provider, same source locator and same evidence. The identity and the instant of the candidate
     * are not compared. When several references match, the first in identity order.
     */
    Optional<CrossProjectReference> findObservation(CrossProjectReference candidate);

    List<CrossProjectReference> outgoing(PortfolioId portfolioId, PortfolioEntityRef source);

    List<CrossProjectReference> incoming(PortfolioId portfolioId, PortfolioEntityRef target);

    void putFreshness(PortfolioFreshness freshness);

    Optional<PortfolioFreshness> findFreshness(PortfolioId portfolioId, ProjectSpecificationId projectId);

    List<PortfolioFreshness> listFreshness(PortfolioId portfolioId);
}
