package com.morpheus.domain.portfolio;

import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PortfolioObservationRefusalTest {
    private static final String PORTFOLIO = "01920000-0000-7000-8000-000000000001";
    private static final String PROJECT = "01920000-0000-7000-8000-000000000002";
    private static final Instant T0 = Instant.parse("2026-10-08T00:00:00Z");
    private static final Instant T1 = Instant.parse("2026-10-08T01:00:00Z");

    private static PortfolioMembership membership(String name, Instant first, Instant last) {
        return new PortfolioMembership(PortfolioId.parse(PORTFOLIO), ProjectSpecificationId.parse(PROJECT), name,
                Optional.empty(), Optional.empty(), Set.of(new ProviderId("markdown")),
                PortfolioMembershipStatus.ACTIVE, first, last);
    }

    private static PortfolioFreshness freshness(Optional<String> revision, Optional<String> explanation) {
        return new PortfolioFreshness(PortfolioId.parse(PORTFOLIO), ProjectSpecificationId.parse(PROJECT),
                PortfolioFreshnessState.FRESH, T0, revision, explanation);
    }

    @Test
    void aMembershipTrimsItsDisplayName() {
        assertEquals("Core", membership("  Core  ", T0, T0).displayName());
    }

    @Test
    void aBlankDisplayNameIsRefusedByName() {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> membership("   ", T0, T0));

        assertEquals("displayName must contain 1..256 characters", refusal.getMessage());
    }

    @Test
    void aDisplayNameOneCharacterOverTheLimitIsRefusedAndTheLimitItselfIsAccepted() {
        assertEquals(256, membership("n".repeat(256), T0, T0).displayName().length());
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> membership("n".repeat(257), T0, T0));

        assertEquals("displayName must contain 1..256 characters", refusal.getMessage());
    }

    @Test
    void aMembershipCannotBeLastObservedBeforeItWasRegistered() {
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> membership("Core", T1, T0));

        assertEquals("lastObservedAt must not be before firstRegisteredAt", refusal.getMessage());
    }

    @Test
    void markingAMembershipMissingKeepsItsIdentityAndItsFirstRegistration() {
        PortfolioMembership active = membership("Core", T0, T0);

        PortfolioMembership missing = active.markMissing(T1);

        assertEquals(PortfolioMembershipStatus.MISSING, missing.status());
        assertEquals(active.projectId(), missing.projectId());
        assertEquals(active.displayName(), missing.displayName());
        assertEquals(T0, missing.firstRegisteredAt());
        assertEquals(T1, missing.lastObservedAt());
    }

    @Test
    void markingAMembershipMissingBeforeItsLastObservationIsRefused() {
        PortfolioMembership active = membership("Core", T0, T1);

        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class, () -> active.markMissing(T0));

        assertEquals("observedAt must not move backwards", refusal.getMessage());
    }

    @Test
    void anObservationOlderThanThePreviousOneIsRefusedAndAnEqualOrNewerOneIsAccepted() {
        PortfolioFreshness previous = freshness(Optional.empty(), Optional.empty());
        PortfolioFreshness older = new PortfolioFreshness(previous.portfolioId(), previous.projectId(),
                PortfolioFreshnessState.FRESH, T0.minusSeconds(1), Optional.empty(), Optional.empty());

        previous.requireNotBefore(Optional.empty());
        previous.requireNotBefore(Optional.of(previous));
        previous.requireNotBefore(Optional.of(older));
        IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                () -> older.requireNotBefore(Optional.of(previous)));

        assertEquals("freshness observation must not move backwards", refusal.getMessage());
    }

    @Test
    void aFreshnessTrimsItsRevisionAndExplanationWhenPresent() {
        PortfolioFreshness value = freshness(Optional.of(" rev-1 "), Optional.of(" synced "));

        assertEquals(Optional.of("rev-1"), value.revision());
        assertEquals(Optional.of("synced"), value.explanation());
    }

    @Test
    void aFreshnessRefusesABlankRevisionAndAnOversizedExplanationByName() {
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> freshness(Optional.of("  "), Optional.empty()));
        IllegalArgumentException oversized = assertThrows(IllegalArgumentException.class,
                () -> freshness(Optional.empty(), Optional.of("e".repeat(1025))));

        assertEquals("revision must contain 1..512 characters when present", blank.getMessage());
        assertEquals("explanation must contain 1..1024 characters when present", oversized.getMessage());
    }
}
