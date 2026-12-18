package com.morpheus.architecture.m23;

import com.morpheus.application.store.PortfolioStore;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.CrossProjectReferenceId;
import com.morpheus.domain.portfolio.PortfolioDefinition;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.portfolio.PortfolioMembership;
import com.morpheus.domain.portfolio.PortfolioMembershipStatus;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.store.memory.MemoryPortfolioStore;
import com.morpheus.store.sqlite.adapter.SqlitePortfolioStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every read of the cross-project references of a portfolio answers the same in the memory store and in the SQLite
 * store: the same pages in the order of the reference identities, the same count, the same conflicting references and
 * the same search for an identical observation.
 *
 * <p>The portfolio is hard on purpose: entity types and relations that are prefixes of one another, a source that
 * points at several targets in one relation and at one target in another, and a last page that is partial.</p>
 */
class PortfolioReferenceReadParityTest {
    private static final Instant OBSERVED = Instant.parse("2026-11-20T08:00:00Z");
    private static final ProviderId OPENSPEC = new ProviderId("openspec");
    private static final int FILLER_REFERENCES = 20;

    @TempDir
    Path tempDir;

    private final PortfolioId portfolioId = PortfolioId.generate();
    private final ProjectSpecificationId billing = ProjectSpecificationId.generate();
    private final ProjectSpecificationId ledger = ProjectSpecificationId.generate();
    private final ProjectSpecificationId audit = ProjectSpecificationId.generate();
    private final ProjectSpecificationId reporting = ProjectSpecificationId.generate();
    private final List<ProjectSpecificationId> projects = List.of(billing, ledger, audit, reporting);
    private final PortfolioEntityRef billed = entity(billing, "req");
    private final PortfolioEntityRef billedLonger = entity(billing, "requirement");
    private final List<CrossProjectReference> written = new ArrayList<>();
    private final CrossProjectReference dependsPrefix = reference(billed, entity(ledger, "req"), "depends");
    private final CrossProjectReference dependsOnAudit = reference(billed, entity(audit, "req"), "depends-on");
    private final CrossProjectReference dependsOnReporting = reference(billed, entity(reporting, "req"), "depends-on");
    private final CrossProjectReference longerType =
            reference(billedLonger, entity(ledger, "requirement"), "depends-on");

    PortfolioReferenceReadParityTest() {
        written.addAll(List.of(dependsPrefix, dependsOnAudit, dependsOnReporting, longerType));
        for (int index = 0; index < FILLER_REFERENCES; index++) {
            written.add(reference(entity(ledger, "scenario"), entity(audit, "scenario"), "covers"));
        }
        written.add(reference(entity(reporting, "scenario"), entity(billing, "scenario"), "covers"));
    }

    @Test
    void thePagesOfAPortfolioAreTheSameInBothStoresAndPartitionItsReferences() {
        Both<List<CrossProjectReference>> pages = both(store -> pages(
                5, (offset, limit) -> store.referencePage(portfolioId, offset, limit)));

        assertEquals(pages.memory(), pages.sqlite(), "both stores must cut the same pages");
        assertEquals(inIdentityOrder(written), pages.memory(),
                "the pages put end to end must be every reference, once each, in identity order");
    }

    @Test
    void theLastPageIsPartialAndAnOffsetBeyondTheTotalIsEmptyInBothStores() {
        int total = written.size();
        Both<List<Integer>> sizes = both(store -> List.of(
                store.referencePage(portfolioId, total - 3, 5).size(),
                store.referencePage(portfolioId, total, 5).size(),
                store.referencePage(portfolioId, total + 100, 5).size(),
                store.projectReferencePage(portfolioId, ledger, 1000, 5).size()));

        assertEquals(List.of(3, 0, 0, 0), sizes.memory());
        assertEquals(sizes.memory(), sizes.sqlite());
    }

    @Test
    void thePagesOfAProjectAreTheSameInBothStoresAndKeepOnlyTheReferencesItIsAnEndOf() {
        for (ProjectSpecificationId project : projects) {
            List<CrossProjectReference> expected = inIdentityOrder(written.stream()
                    .filter(item -> item.source().projectId().equals(project)
                            || item.target().projectId().equals(project))
                    .toList());

            Both<List<CrossProjectReference>> pages = both(store -> pages(
                    4, (offset, limit) -> store.projectReferencePage(portfolioId, project, offset, limit)));

            assertEquals(pages.memory(), pages.sqlite(), "both stores must cut the same pages of " + project);
            assertEquals(expected, pages.memory(),
                    "the pages of " + project + " must be its references, once each, in identity order");
        }
    }

    @Test
    void theCountIsTheSameInBothStoresAndIsTheNumberOfWrittenReferences() {
        Both<Integer> counts = both(store -> store.countReferences(portfolioId));

        assertEquals(written.size(), counts.memory());
        assertEquals(counts.memory(), counts.sqlite());
    }

    @Test
    void theConflictingReferencesAreTheSameInBothStoresAndAreOnlyThoseOfASourceThatPointsAtTwoTargets() {
        Both<List<CrossProjectReference>> conflicting = both(store -> store.conflictingReferences(portfolioId));

        assertEquals(inIdentityOrder(List.of(dependsOnAudit, dependsOnReporting)), conflicting.memory(),
                "a prefix of a relation or of an entity type must not make two groups one");
        assertEquals(conflicting.memory(), conflicting.sqlite());
    }

    @Test
    void anIdenticalObservationIsFoundInBothStoresAndOneThatDiffersByItsProofIsNot() {
        EvidenceId evidence = EvidenceId.generate();
        CrossProjectReference proved = new CrossProjectReference(CrossProjectReferenceId.generate(), portfolioId,
                billed, entity(ledger, "req"), "depends", OPENSPEC, Optional.of(SourceLocator.file("specs/a.md")),
                Optional.of(evidence), OBSERVED);
        Both<List<Optional<CrossProjectReference>>> searches = both(store -> {
            store.putReference(proved);
            return List.of(
                    store.findObservation(sameObservation(dependsPrefix)),
                    store.findObservation(sameObservation(proved)),
                    store.findObservation(withEvidence(proved, EvidenceId.generate())),
                    store.findObservation(withLocator(proved, SourceLocator.file("specs/b.md"))),
                    store.findObservation(withProvider(dependsPrefix, new ProviderId("markdown"))));
        });

        assertEquals(List.of(Optional.of(dependsPrefix), Optional.of(proved), Optional.empty(), Optional.empty(),
                Optional.empty()), searches.memory());
        assertEquals(searches.memory(), searches.sqlite());
    }

    @Test
    void anUnknownPortfolioHasNoReferenceToPageOrCountInEitherStore() {
        PortfolioId unknown = PortfolioId.generate();
        Both<List<Integer>> sizes = both(store -> List.of(
                store.referencePage(unknown, 0, 5).size(),
                store.projectReferencePage(unknown, billing, 0, 5).size(),
                store.countReferences(unknown),
                store.conflictingReferences(unknown).size()));

        assertEquals(List.of(0, 0, 0, 0), sizes.memory());
        assertEquals(sizes.memory(), sizes.sqlite());
    }

    private record Both<T>(T memory, T sqlite) {
    }

    private <T> Both<T> both(Function<PortfolioStore, T> read) {
        MemoryPortfolioStore memory = new MemoryPortfolioStore();
        populate(memory);
        T fromMemory = read.apply(memory);
        try (SqlitePortfolioStore sqlite = new SqlitePortfolioStore(tempDir.resolve("parity-" + System.nanoTime() + ".db"))) {
            populate(sqlite);
            return new Both<>(fromMemory, read.apply(sqlite));
        }
    }

    private void populate(PortfolioStore store) {
        store.putPortfolio(new PortfolioDefinition(portfolioId, "platform", OBSERVED, OBSERVED));
        for (ProjectSpecificationId project : projects) {
            store.putMembership(new PortfolioMembership(portfolioId, project, "project", Optional.empty(),
                    Optional.empty(), Set.of(OPENSPEC), PortfolioMembershipStatus.ACTIVE, OBSERVED, OBSERVED));
        }
        written.forEach(store::putReference);
    }

    @FunctionalInterface
    private interface PageRead {
        List<CrossProjectReference> page(int offset, int limit);
    }

    private static List<CrossProjectReference> pages(int limit, PageRead read) {
        List<CrossProjectReference> all = new ArrayList<>();
        for (int offset = 0; ; offset += limit) {
            List<CrossProjectReference> page = read.page(offset, limit);
            all.addAll(page);
            if (page.size() < limit) {
                return all;
            }
        }
    }

    private static List<CrossProjectReference> inIdentityOrder(List<CrossProjectReference> references) {
        return references.stream().sorted(Comparator.comparing(CrossProjectReference::id)).toList();
    }

    private static PortfolioEntityRef entity(ProjectSpecificationId project, String type) {
        return new PortfolioEntityRef(project, type, DomainIdentity.generate());
    }

    private CrossProjectReference reference(PortfolioEntityRef source, PortfolioEntityRef target, String relation) {
        return new CrossProjectReference(CrossProjectReferenceId.generate(), portfolioId, source, target, relation,
                OPENSPEC, Optional.empty(), Optional.empty(), OBSERVED);
    }

    private static CrossProjectReference sameObservation(CrossProjectReference reference) {
        return reobserved(reference, reference.providerId(), reference.sourceLocator(), reference.evidenceId());
    }

    private static CrossProjectReference withEvidence(CrossProjectReference reference, EvidenceId evidence) {
        return reobserved(reference, reference.providerId(), reference.sourceLocator(), Optional.of(evidence));
    }

    private static CrossProjectReference withLocator(CrossProjectReference reference, SourceLocator locator) {
        return reobserved(reference, reference.providerId(), Optional.of(locator), reference.evidenceId());
    }

    private static CrossProjectReference withProvider(CrossProjectReference reference, ProviderId provider) {
        return reobserved(reference, provider, reference.sourceLocator(), reference.evidenceId());
    }

    private static CrossProjectReference reobserved(
            CrossProjectReference reference,
            ProviderId provider,
            Optional<SourceLocator> locator,
            Optional<EvidenceId> evidence) {
        return new CrossProjectReference(CrossProjectReferenceId.generate(), reference.portfolioId(),
                reference.source(), reference.target(), reference.relation(), provider, locator, evidence, OBSERVED);
    }
}
