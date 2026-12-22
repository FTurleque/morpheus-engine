package com.morpheus.architecture.m19;

import com.morpheus.application.portfolio.PortfolioQueryService;
import com.morpheus.domain.portfolio.CrossProjectReference;
import com.morpheus.domain.portfolio.CrossProjectReferenceId;
import com.morpheus.domain.portfolio.PortfolioDefinition;
import com.morpheus.domain.portfolio.PortfolioEntityRef;
import com.morpheus.domain.portfolio.PortfolioId;
import com.morpheus.domain.portfolio.PortfolioMembership;
import com.morpheus.domain.portfolio.PortfolioMembershipStatus;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One page of the cross-project references of a large portfolio, in a database of its own; invoked only by
 * validate-m19.
 *
 * <p>Budget declared on 15/12/2026 (M19_PERFORMANCE_BUDGETS.md, section 4 bis), before the read was changed
 * (docs/developer/QUALITY_BUDGETS.md). The portfolio holds as many references as the frozen profile holds links, spread over five member
 * projects, and the page measured sits in the middle of the list: a first page would be as cheap for a read that stops
 * early as for one that loads everything.</p>
 */
class M19PortfolioPerformanceGate {
    private static final int MEMBER_PROJECTS = 5;
    private static final int REFERENCES = M19LargeFixtureSupport.GATE_TRACEABILITY_LINKS;
    private static final int PAGE = 50;
    private static final int MIDDLE_OFFSET = REFERENCES / 2;
    private static final long PAGE_BUDGET_NANOS = 1_000_000_000L;
    private static final Instant T0 = Instant.parse("2026-07-26T18:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void aPageInTheMiddleOfTheReferencesOfALargePortfolioStaysWithinItsDeclaredBudget() {
        Path database = tempDir.resolve("portfolio-large.db");
        PortfolioId portfolioId = new PortfolioId(M19LargeFixtureSupport.deterministicIdentity(1970, 1));

        try (SqlitePortfolioStore store = new SqlitePortfolioStore(database)) {
            store.putPortfolio(new PortfolioDefinition(portfolioId, "M19 large portfolio", T0, T0));
            List<ProjectSpecificationId> projects = new ArrayList<>(MEMBER_PROJECTS);
            for (int index = 0; index < MEMBER_PROJECTS; index++) {
                ProjectSpecificationId projectId = new ProjectSpecificationId(
                        M19LargeFixtureSupport.deterministicIdentity(1971, index));
                projects.add(projectId);
                store.putMembership(new PortfolioMembership(
                        portfolioId, projectId, "Member %d".formatted(index), Optional.empty(), Optional.empty(),
                        Set.of(new ProviderId("m19-portfolio")), PortfolioMembershipStatus.ACTIVE, T0, T0));
            }
            for (int index = 0; index < REFERENCES; index++) {
                store.putReference(new CrossProjectReference(
                        new CrossProjectReferenceId(M19LargeFixtureSupport.deterministicIdentity(1972, index)),
                        portfolioId,
                        new PortfolioEntityRef(projects.get(index % MEMBER_PROJECTS), "REQUIREMENT",
                                M19LargeFixtureSupport.deterministicIdentity(1973, index)),
                        new PortfolioEntityRef(projects.get((index + 1) % MEMBER_PROJECTS), "REQUIREMENT",
                                M19LargeFixtureSupport.deterministicIdentity(1974, index)),
                        "DEPENDS_ON",
                        new ProviderId("m19-portfolio"),
                        Optional.empty(),
                        Optional.empty(),
                        T0));
            }

            M19LargeFixtureSupport.requireAtLeast(
                    "member projects", store.listMemberships(portfolioId).size(), MEMBER_PROJECTS);
            M19LargeFixtureSupport.requireAtLeast(
                    "references", store.listReferences(portfolioId).size(), REFERENCES);
            M19LargeFixtureSupport.requireAtLeast("references before the measured page", MIDDLE_OFFSET, PAGE);

            PortfolioQueryService service = new PortfolioQueryService(store);
            List<CrossProjectReference> expected = service.references(portfolioId, MIDDLE_OFFSET, PAGE);
            assertEquals(PAGE, expected.size());
            assertEquals(expected.stream().sorted(Comparator.comparing(CrossProjectReference::id)).toList(), expected,
                    "the page is in identity order");

            M19LargeFixtureSupport.Measurement measurement = M19LargeFixtureSupport.measure(
                    () -> assertEquals(expected, service.references(portfolioId, MIDDLE_OFFSET, PAGE)),
                    PAGE_BUDGET_NANOS);
            measurement.report("portfolio_references_page");
            System.out.println("M19_METRIC portfolio_references=" + REFERENCES);
            assertTrue(measurement.within(PAGE_BUDGET_NANOS),
                    () -> "portfolio references page exceeded its declared 1000ms budget: "
                            + measurement.p95Nanos() / 1_000_000L + " ms");
        }
    }
}
