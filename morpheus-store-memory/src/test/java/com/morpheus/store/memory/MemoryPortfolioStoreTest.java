package com.morpheus.store.memory;

import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.CrossProjectReferenceId;
import com.morpheus.domain.portfolio.PortfolioDefinition;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioFreshness;
import com.morpheus.domain.portfolio.PortfolioFreshnessState;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.portfolio.PortfolioMembership;
import com.morpheus.domain.portfolio.PortfolioMembershipStatus;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reference portfolio adapter: deterministic order, and the same refusals the durable one makes.
 *
 * <p>This adapter is what most of MORPHEUS is tested against, so a divergence here does not surface as a bug in
 * the adapter -- it surfaces as every other test agreeing with a behaviour SQLite does not have. Ordering and the
 * membership guards are therefore asserted as its own contract rather than assumed from the interface.</p>
 */
class MemoryPortfolioStoreTest {
    private static final Instant CREATED = Instant.parse("2026-09-01T08:00:00Z");
    private static final Instant OBSERVED = Instant.parse("2026-09-02T08:00:00Z");

    @Test
    void listingsAreOrderedByIdentityRatherThanByInsertion() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        List<PortfolioId> ids = new ArrayList<>(List.of(
                PortfolioId.generate(), PortfolioId.generate(), PortfolioId.generate()));

        for (PortfolioId id : List.of(ids.get(2), ids.get(0), ids.get(1))) {
            store.putPortfolio(portfolio(id, "portfolio"));
        }

        List<PortfolioId> listed = store.listPortfolios().stream().map(PortfolioDefinition::id).toList();
        assertEquals(ids.stream().sorted().toList(), listed);
    }

    @Test
    void aPortfolioIsUpdatedInPlaceRatherThanDuplicated() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        PortfolioId portfolioId = PortfolioId.generate();
        store.putPortfolio(portfolio(portfolioId, "platform"));

        store.putPortfolio(new PortfolioDefinition(portfolioId, "platform-core", CREATED, OBSERVED));

        assertEquals(1, store.listPortfolios().size());
        assertEquals("platform-core", store.findPortfolio(portfolioId).orElseThrow().name());
        assertEquals(CREATED, store.findPortfolio(portfolioId).orElseThrow().createdAt());
    }

    @Test
    void membershipAndReferenceWritesRefuseAnUnknownPortfolio() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        PortfolioId unknown = PortfolioId.generate();
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();

        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> store.putMembership(membership(unknown, projectId, "orphan")))
                .getMessage().contains("unknown portfolio"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> store.listMemberships(unknown))
                .getMessage().contains("unknown portfolio"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> store.listReferences(unknown))
                .getMessage().contains("unknown portfolio"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> store.listFreshness(unknown))
                .getMessage().contains("unknown portfolio"));
        assertEquals(Optional.empty(), store.findPortfolio(unknown));
        assertEquals(Optional.empty(), store.findMembership(unknown, projectId));
    }

    @Test
    void aReferenceIsRefusedUnlessBothEndsAreMembers() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        PortfolioId portfolioId = PortfolioId.generate();
        ProjectSpecificationId member = ProjectSpecificationId.generate();
        ProjectSpecificationId stranger = ProjectSpecificationId.generate();
        store.putPortfolio(portfolio(portfolioId, "platform"));
        store.putMembership(membership(portfolioId, member, "member"));

        CrossProjectReference dangling = reference(
                portfolioId,
                new PortfolioEntityRef(member, "requirement", DomainIdentity.generate()),
                new PortfolioEntityRef(stranger, "requirement", DomainIdentity.generate()));

        assertTrue(assertThrows(IllegalArgumentException.class, () -> store.putReference(dangling))
                .getMessage().contains("project is not a portfolio member"));
        assertEquals(List.of(), store.listReferences(portfolioId));
        assertEquals(Optional.empty(), store.findReference(dangling.id()));
    }

    @Test
    void referencesAreReadableFromBothEndsAndOnlyFromTheirOwn() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        PortfolioId portfolioId = PortfolioId.generate();
        ProjectSpecificationId sourceProject = ProjectSpecificationId.generate();
        ProjectSpecificationId targetProject = ProjectSpecificationId.generate();
        store.putPortfolio(portfolio(portfolioId, "platform"));
        store.putMembership(membership(portfolioId, sourceProject, "source"));
        store.putMembership(membership(portfolioId, targetProject, "target"));

        PortfolioEntityRef source = new PortfolioEntityRef(sourceProject, "requirement", DomainIdentity.generate());
        PortfolioEntityRef target = new PortfolioEntityRef(targetProject, "requirement", DomainIdentity.generate());
        CrossProjectReference stored = reference(portfolioId, source, target);
        store.putReference(stored);

        assertEquals(List.of(stored), store.listReferences(portfolioId));
        assertEquals(List.of(stored), store.outgoing(portfolioId, source));
        assertEquals(List.of(stored), store.incoming(portfolioId, target));
        assertEquals(List.of(), store.outgoing(portfolioId, target));
        assertEquals(List.of(), store.incoming(portfolioId, source));
    }

    @Test
    void freshnessRequiresMembershipAndNeverMovesBackwards() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        PortfolioId portfolioId = PortfolioId.generate();
        ProjectSpecificationId member = ProjectSpecificationId.generate();
        ProjectSpecificationId stranger = ProjectSpecificationId.generate();
        store.putPortfolio(portfolio(portfolioId, "platform"));
        store.putMembership(membership(portfolioId, member, "member"));

        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> store.putFreshness(freshness(portfolioId, stranger, PortfolioFreshnessState.FRESH, OBSERVED)))
                .getMessage().contains("project is not a portfolio member"));

        store.putFreshness(freshness(portfolioId, member, PortfolioFreshnessState.FRESH, OBSERVED));
        store.putFreshness(freshness(
                portfolioId, member, PortfolioFreshnessState.STALE, OBSERVED.plusSeconds(60)));

        assertEquals(PortfolioFreshnessState.STALE,
                store.findFreshness(portfolioId, member).orElseThrow().state());
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> store.putFreshness(freshness(portfolioId, member, PortfolioFreshnessState.UNKNOWN, OBSERVED)))
                .getMessage().contains("must not move backwards"));
        assertEquals(PortfolioFreshnessState.STALE,
                store.findFreshness(portfolioId, member).orElseThrow().state());
        assertEquals(1, store.listFreshness(portfolioId).size());
    }

    /** Two portfolios are two answers; neither listing may include the other's rows. */
    @Test
    void listingsAreScopedToTheirOwnPortfolio() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        PortfolioId first = PortfolioId.generate();
        PortfolioId second = PortfolioId.generate();
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        store.putPortfolio(portfolio(first, "first"));
        store.putPortfolio(portfolio(second, "second"));
        store.putMembership(membership(first, projectId, "shared"));
        store.putFreshness(freshness(first, projectId, PortfolioFreshnessState.FRESH, OBSERVED));

        assertEquals(1, store.listMemberships(first).size());
        assertEquals(List.of(), store.listMemberships(second));
        assertEquals(1, store.listFreshness(first).size());
        assertEquals(List.of(), store.listFreshness(second));
        assertEquals(Optional.empty(), store.findMembership(second, projectId));
    }

    @Test
    void thePagesOfAPortfolioAreInIdentityOrderAndEveryReferenceIsInExactlyOne() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        Fixture fixture = fixture(store);

        List<CrossProjectReference> inIdentityOrder = fixture.references().stream()
                .sorted(Comparator.comparing(CrossProjectReference::id)).toList();
        assertEquals(inIdentityOrder.subList(0, 3), store.referencePage(fixture.portfolioId(), 0, 3));
        assertEquals(inIdentityOrder.subList(3, 6), store.referencePage(fixture.portfolioId(), 3, 3));
        assertEquals(inIdentityOrder.subList(6, 7), store.referencePage(fixture.portfolioId(), 6, 3));
        assertEquals(List.of(), store.referencePage(fixture.portfolioId(), 7, 3));
        assertEquals(List.of(), store.referencePage(fixture.portfolioId(), 70, 3));
        assertEquals(7, store.countReferences(fixture.portfolioId()));
        assertEquals(0, store.countReferences(PortfolioId.generate()));
        assertEquals(List.of(), store.referencePage(PortfolioId.generate(), 0, 3));
    }

    @Test
    void theReferencesOfAProjectAreItsOwnOnesOnceEachInIdentityOrder() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        Fixture fixture = fixture(store);

        List<CrossProjectReference> expected = fixture.references().stream()
                .filter(item -> item.source().projectId().equals(fixture.audit())
                        || item.target().projectId().equals(fixture.audit()))
                .sorted(Comparator.comparing(CrossProjectReference::id)).toList();
        assertEquals(6, expected.size());
        assertEquals(expected.subList(0, 2), store.projectReferencePage(fixture.portfolioId(), fixture.audit(), 0, 2));
        assertEquals(expected.subList(2, 4), store.projectReferencePage(fixture.portfolioId(), fixture.audit(), 2, 2));
        assertEquals(expected.subList(4, 6), store.projectReferencePage(fixture.portfolioId(), fixture.audit(), 4, 2));
        assertEquals(List.of(), store.projectReferencePage(fixture.portfolioId(), fixture.audit(), 6, 2));
        assertEquals(List.of(), store.projectReferencePage(
                fixture.portfolioId(), ProjectSpecificationId.generate(), 0, 2));
    }

    @Test
    void theConflictingReferencesAreThoseOfASourceObservedPointingAtTwoTargetsInOneRelation() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        Fixture fixture = fixture(store);

        assertEquals(List.of(fixture.toLedger(), fixture.toAudit()).stream()
                        .sorted(Comparator.comparing(CrossProjectReference::id)).toList(),
                store.conflictingReferences(fixture.portfolioId()));
        assertEquals(List.of(), store.conflictingReferences(PortfolioId.generate()));
    }

    @Test
    void anObservationIsFoundOnlyWhenEveryPartOfItMatches() {
        MemoryPortfolioStore store = new MemoryPortfolioStore();
        Fixture fixture = fixture(store);
        CrossProjectReference proved = fixture.proved();

        assertEquals(Optional.of(fixture.toLedger()), store.findObservation(reobserved(
                fixture.toLedger(), fixture.toLedger().providerId(), Optional.empty(), Optional.empty())));
        assertEquals(Optional.of(proved), store.findObservation(reobserved(
                proved, proved.providerId(), proved.sourceLocator(), proved.evidenceId())));
        assertEquals(Optional.empty(), store.findObservation(reobserved(
                proved, proved.providerId(), proved.sourceLocator(), Optional.of(EvidenceId.generate()))));
        assertEquals(Optional.empty(), store.findObservation(reobserved(
                proved, proved.providerId(), Optional.of(SourceLocator.file("specs/other.md")), proved.evidenceId())));
        assertEquals(Optional.empty(), store.findObservation(reobserved(
                proved, proved.providerId(), Optional.empty(), proved.evidenceId())));
        assertEquals(Optional.empty(), store.findObservation(reobserved(
                proved, new ProviderId("markdown"), proved.sourceLocator(), proved.evidenceId())));
        assertEquals(Optional.empty(), store.findObservation(reobserved(
                fixture.toLedger(), fixture.toLedger().providerId(), Optional.of(SourceLocator.file("a.md")),
                Optional.empty())));
    }

    private static CrossProjectReference reobserved(
            CrossProjectReference reference,
            ProviderId provider,
            Optional<SourceLocator> locator,
            Optional<EvidenceId> evidence) {
        return new CrossProjectReference(CrossProjectReferenceId.generate(), reference.portfolioId(),
                reference.source(), reference.target(), reference.relation(), provider, locator, evidence, OBSERVED);
    }

    /** Seven references among three projects: two of one source and relation disagree, one carries its proof. */
    private static Fixture fixture(PortfolioStore store) {
        PortfolioId portfolioId = PortfolioId.generate();
        ProjectSpecificationId billing = ProjectSpecificationId.generate();
        ProjectSpecificationId ledger = ProjectSpecificationId.generate();
        ProjectSpecificationId audit = ProjectSpecificationId.generate();
        store.putPortfolio(portfolio(portfolioId, "platform"));
        for (ProjectSpecificationId project : List.of(billing, ledger, audit)) {
            store.putMembership(membership(portfolioId, project, "project"));
        }
        PortfolioEntityRef source = new PortfolioEntityRef(billing, "req", DomainIdentity.generate());
        List<CrossProjectReference> references = new ArrayList<>();
        CrossProjectReference toLedger = link(portfolioId, source,
                new PortfolioEntityRef(ledger, "req", DomainIdentity.generate()), "depends-on", Optional.empty(),
                Optional.empty());
        CrossProjectReference toAudit = link(portfolioId, source,
                new PortfolioEntityRef(audit, "req", DomainIdentity.generate()), "depends-on", Optional.empty(),
                Optional.empty());
        CrossProjectReference proved = link(portfolioId,
                new PortfolioEntityRef(billing, "requirement", DomainIdentity.generate()),
                new PortfolioEntityRef(audit, "requirement", DomainIdentity.generate()), "depends",
                Optional.of(SourceLocator.file("specs/a.md")), Optional.of(EvidenceId.generate()));
        references.addAll(List.of(toLedger, toAudit, proved));
        for (int index = 0; index < 4; index++) {
            references.add(link(portfolioId, new PortfolioEntityRef(ledger, "scenario", DomainIdentity.generate()),
                    new PortfolioEntityRef(audit, "scenario", DomainIdentity.generate()), "covers", Optional.empty(),
                    Optional.empty()));
        }
        references.forEach(store::putReference);
        return new Fixture(portfolioId, audit, references, toLedger, toAudit, proved);
    }

    private static CrossProjectReference link(
            PortfolioId portfolioId,
            PortfolioEntityRef source,
            PortfolioEntityRef target,
            String relation,
            Optional<SourceLocator> locator,
            Optional<EvidenceId> evidence) {
        return new CrossProjectReference(CrossProjectReferenceId.generate(), portfolioId, source, target, relation,
                new ProviderId("openspec"), locator, evidence, OBSERVED);
    }

    private record Fixture(
            PortfolioId portfolioId,
            ProjectSpecificationId audit,
            List<CrossProjectReference> references,
            CrossProjectReference toLedger,
            CrossProjectReference toAudit,
            CrossProjectReference proved) {
    }

    private static PortfolioDefinition portfolio(PortfolioId id, String name) {
        return new PortfolioDefinition(id, name, CREATED, CREATED);
    }

    private static PortfolioMembership membership(
            PortfolioId portfolioId, ProjectSpecificationId projectId, String displayName) {
        return new PortfolioMembership(
                portfolioId,
                projectId,
                displayName,
                Optional.of(SourceLocator.file("workspace/" + displayName)),
                Optional.empty(),
                Set.of(new ProviderId("openspec")),
                PortfolioMembershipStatus.ACTIVE,
                CREATED,
                OBSERVED);
    }

    private static CrossProjectReference reference(
            PortfolioId portfolioId, PortfolioEntityRef source, PortfolioEntityRef target) {
        return new CrossProjectReference(
                CrossProjectReferenceId.generate(),
                portfolioId,
                source,
                target,
                "depends-on",
                new ProviderId("openspec"),
                Optional.empty(),
                Optional.of(EvidenceId.generate()),
                OBSERVED);
    }

    private static PortfolioFreshness freshness(
            PortfolioId portfolioId,
            ProjectSpecificationId projectId,
            PortfolioFreshnessState state,
            Instant observedAt) {
        return new PortfolioFreshness(
                portfolioId, projectId, state, observedAt, Optional.of("revision"), Optional.empty());
    }
}
