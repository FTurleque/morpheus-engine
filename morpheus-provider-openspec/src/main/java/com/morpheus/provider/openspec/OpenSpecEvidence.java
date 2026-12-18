package com.morpheus.provider.openspec;

import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.evidence.SourceRange;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.source.SourceLocator;

import java.util.List;
import java.util.Optional;

/** The provenance and the cited evidence of an entity read from an OpenSpec file, written once for the three readers. */
final class OpenSpecEvidence {
    private OpenSpecEvidence() {
    }

    static Provenance provenance(String externalId, SourceLocator source, EvidenceId evidenceId) {
        return new Provenance(
                OpenSpecSpecificationProvider.ID,
                Optional.of(OpenSpecSpecificationProvider.PROVIDER_VERSION),
                source,
                Optional.of(externalId),
                Optional.empty(),
                evidenceId);
    }

    /**
     * The evidence of the 1-based lines {@code startLine} to {@code endLine} of a document, both ends brought back
     * inside it: an interval that leaves the document cites the part that stays, and the budget counts that part.
     */
    static Evidence evidence(
            EntityIdentityResolver identities,
            String externalId,
            SourceLocator source,
            List<String> lines,
            int startLine,
            int endLine,
            ProviderIngestionBudget.Session budget) {
        int normalizedStart = Math.max(1, Math.min(startLine, lines.size()));
        int normalizedEnd = Math.max(normalizedStart, Math.min(endLine, lines.size()));
        String excerpt = String.join("\n", lines.subList(normalizedStart - 1, normalizedEnd));
        budget.addEvidenceLines(lines, normalizedStart, normalizedEnd);
        EvidenceId evidenceId = new EvidenceId(identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "evidence",
                "evidence:" + externalId));
        return new Evidence(
                evidenceId,
                source,
                Optional.of(new SourceRange(normalizedStart, normalizedEnd)),
                Optional.of(TextDigest.sha256(excerpt)));
    }
}
