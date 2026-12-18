package com.morpheus.application.read;

import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.provider.ProviderId;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The result of a whole read that a provider refuses: every requested category fails with {@code INVALID_SOURCE},
 * no content is returned, and the refusal is not attributed to a file (ADR-0028). The synthetic and the structured
 * Markdown providers word their two refusals here, so that only the provider, the group and the relayed cause differ.
 */
public final class WholeReadRefusal {
    public static final String INGESTION_BUDGET_GROUP = "ingestion-budget";
    public static final String BUDGET_REASON = "provider ingestion budget exceeded";
    public static final String UNREADABLE_SOURCE_REASON = "provider source could not be read";

    private WholeReadRefusal() {
    }

    public static ProviderReadResult budgetExceeded(
            ProviderId provider,
            String providerLabel,
            ProviderReadRequest request,
            ProviderIngestionLimitException limit) {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(providerLabel, "providerLabel");
        Objects.requireNonNull(limit, "limit");
        Diagnostic diagnostic = Diagnostic.error(
                DiagnosticCode.INVALID_SOURCE,
                providerLabel + " content reader failed for group " + INGESTION_BUDGET_GROUP + ": "
                        + ServerLocationDisclosure.relayableText(limit),
                Map.of(
                        "provider", provider.value(),
                        "group", INGESTION_BUDGET_GROUP,
                        "exception", limit.getClass().getSimpleName()));
        return refusal(provider, request, diagnostic, BUDGET_REASON);
    }

    public static ProviderReadResult unreadableSource(
            ProviderId provider,
            String failureWording,
            String sourceFile,
            ProviderReadRequest request,
            Exception failure) {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(failureWording, "failureWording");
        Objects.requireNonNull(sourceFile, "sourceFile");
        Objects.requireNonNull(failure, "failure");
        Diagnostic diagnostic = Diagnostic.error(
                DiagnosticCode.INVALID_SOURCE,
                failureWording + ": " + ServerLocationDisclosure.relayableText(failure),
                Map.of("provider", provider.value(), "source", sourceFile));
        return refusal(provider, request, diagnostic, UNREADABLE_SOURCE_REASON);
    }

    private static ProviderReadResult refusal(
            ProviderId provider, ProviderReadRequest request, Diagnostic diagnostic, String reason) {
        Objects.requireNonNull(request, "request");
        return new ProviderReadResult(
                provider,
                Optional.empty(),
                request.requestedCategories().stream()
                        .sorted()
                        .map(category -> new ReadCategoryReport(
                                category,
                                ReadCategoryStatus.FAILED,
                                0,
                                List.of(DiagnosticCode.INVALID_SOURCE),
                                Optional.of(reason)))
                        .toList(),
                List.of(diagnostic));
    }
}
