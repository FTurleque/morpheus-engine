package com.morpheus.application.read;

import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WholeReadRefusalTest {
    private static final ProviderId PROVIDER = new ProviderId("some-provider");
    private static final ProviderReadRequest REQUEST = new ProviderReadRequest(
            Path.of("workspace"),
            ProjectSpecificationId.generate(),
            EnumSet.of(ReadCategory.REQUIREMENTS, ReadCategory.CURRENT_SPECIFICATIONS));

    @Test
    void aBudgetRefusalFailsEveryRequestedCategoryUnderTheIngestionBudgetGroupAndReturnsNoContent() {
        ProviderIngestionLimitException limit = new ProviderIngestionLimitException("too many lines", "line count", "11 > 10", false);

        ProviderReadResult result = WholeReadRefusal.budgetExceeded(PROVIDER, "Some", REQUEST, limit);

        assertEquals(PROVIDER, result.providerId());
        assertTrue(result.content().isEmpty());
        Diagnostic diagnostic = onlyDiagnostic(result);
        assertEquals(DiagnosticCode.INVALID_SOURCE, diagnostic.code());
        assertEquals("Some content reader failed for group ingestion-budget: too many lines", diagnostic.message());
        assertEquals(Map.of(
                "provider", "some-provider",
                "group", "ingestion-budget",
                "exception", "ProviderIngestionLimitException"), diagnostic.details());
        assertTrue(diagnostic.source().isEmpty(), diagnostic.toString());
        assertEveryRequestedCategoryFailsWith("provider ingestion budget exceeded", result);
    }

    @Test
    void anUnreadableSourceFailsEveryRequestedCategoryWithOneReasonAndNamesTheSourceNotTheCause() {
        ProviderReadResult result = WholeReadRefusal.unreadableSource(
                PROVIDER, "Some source read failed", "some/source.md", REQUEST, new IOException("current must be an object"));

        assertTrue(result.content().isEmpty());
        Diagnostic diagnostic = onlyDiagnostic(result);
        assertEquals(DiagnosticCode.INVALID_SOURCE, diagnostic.code());
        assertEquals("Some source read failed: current must be an object", diagnostic.message());
        assertEquals(Map.of("provider", "some-provider", "source", "some/source.md"), diagnostic.details());
        assertEveryRequestedCategoryFailsWith("provider source could not be read", result);
    }

    @Test
    void aCauseThatNamesAHostPathIsRelayedAsItsTypeNameInBothRefusals() {
        ProviderReadResult unreadable = WholeReadRefusal.unreadableSource(
                PROVIDER, "Some source read failed", "some/source.md", REQUEST,
                new IOException("cannot read C:\\Users\\someone\\secret\\source.md"));
        ProviderReadResult budget = WholeReadRefusal.budgetExceeded(
                PROVIDER, "Some", REQUEST, new ProviderIngestionLimitException("over /home/someone/secret", "line count", "11 > 10", false));

        assertEquals("Some source read failed: IOException", onlyDiagnostic(unreadable).message());
        assertEquals("Some content reader failed for group ingestion-budget: ProviderIngestionLimitException",
                onlyDiagnostic(budget).message());
    }

    @Test
    void aRefusalNeedsItsProviderItsRequestAndItsCause() {
        ProviderIngestionLimitException limit = new ProviderIngestionLimitException("over", "line count", "11 > 10", false);

        assertEquals("provider", assertThrows(NullPointerException.class,
                () -> WholeReadRefusal.budgetExceeded(null, "Some", REQUEST, limit)).getMessage());
        assertEquals("request", assertThrows(NullPointerException.class,
                () -> WholeReadRefusal.budgetExceeded(PROVIDER, "Some", null, limit)).getMessage());
        assertEquals("limit", assertThrows(NullPointerException.class,
                () -> WholeReadRefusal.budgetExceeded(PROVIDER, "Some", REQUEST, null)).getMessage());
        assertEquals("failure", assertThrows(NullPointerException.class,
                () -> WholeReadRefusal.unreadableSource(PROVIDER, "Some", "source.md", REQUEST, null)).getMessage());
    }

    private static Diagnostic onlyDiagnostic(ProviderReadResult result) {
        assertEquals(1, result.diagnostics().size(), result.toString());
        return result.diagnostics().getFirst();
    }

    private static void assertEveryRequestedCategoryFailsWith(String reason, ProviderReadResult result) {
        Set<ReadCategory> reported = EnumSet.noneOf(ReadCategory.class);
        for (ReadCategoryReport report : result.categoryReports()) {
            reported.add(report.category());
            assertEquals(ReadCategoryStatus.FAILED, report.status(), report.toString());
            assertEquals(List.of(DiagnosticCode.INVALID_SOURCE), report.diagnosticCodes(), report.toString());
            assertEquals(Optional.of(reason), report.detail(), report.toString());
        }
        assertEquals(REQUEST.requestedCategories(), reported);
    }
}
