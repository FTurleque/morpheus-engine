package com.morpheus.application.sync;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;

import java.util.List;
import java.util.Optional;

/**
 * Answers one requirement; {@code status} and {@code codes} are those of each category it reports, {@code duringRead}
 * runs while the plan is open.
 */
final class ScriptedReader implements SpecificationContentReader {
    private final ProviderId providerId;
    private final ProjectSpecificationId projectId;
    ReadCategoryStatus status = ReadCategoryStatus.READ;
    List<DiagnosticCode> codes = List.of();
    Runnable duringRead = () -> { };
    int reads;
    int archivedChangesLeftOut;
    /** The external identifiers whose identity this reader asks for, before it answers. */
    List<String> asks = List.of();
    /** The external identifier whose identity the requirement takes; none gives it an identity of its own. */
    Optional<String> requirementKey = Optional.empty();

    ScriptedReader(String providerId, ProjectSpecificationId projectId) {
        this.providerId = new ProviderId(providerId);
        this.projectId = projectId;
    }

    @Override
    public ProviderId providerId() {
        return providerId;
    }

    @Override
    public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
        reads++;
        duringRead.run();
        asks.forEach(externalId -> identityResolver.resolve(providerId, "requirement", externalId));
        List<ReadCategoryReport> reports = ProjectContentIngestion.PUBLISHED_CATEGORIES.stream()
                .map(category -> new ReadCategoryReport(category, status, 0, codes, Optional.empty()))
                .toList();
        RequirementId requirementId = requirementKey
                .map(key -> new RequirementId(identityResolver.resolve(providerId, "requirement", key)))
                .orElseGet(RequirementId::generate);
        return new ProviderReadResult(providerId(), Optional.of(content(requirementId)), reports, List.of());
    }

    private NormalizedProjectContent content(RequirementId requirementId) {
        Evidence evidence = new Evidence(
                EvidenceId.generate(), SourceLocator.file("sources/auth.md"), Optional.empty(), Optional.of("sha256:a"));
        Provenance provenance = new Provenance(providerId(), Optional.of("1"),
                SourceLocator.file("sources/auth.md"), Optional.of("auth"), Optional.empty(), evidence.id());
        Specification specification = new Specification(
                SpecificationId.generate(), projectId, "auth", "Authentication", Optional.empty(), provenance);
        Requirement requirement = new Requirement(requirementId, specification.id(), Optional.of("R-1"),
                "Session expiry", "Sessions expire.", provenance);
        return new NormalizedProjectContent(
                new ProjectSpecification(projectId, "synchronized", SourceLocator.file("workspace")),
                List.of(specification), List.of(requirement), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(evidence), List.of(ProjectSynchronizationTest.WARNING), archivedChangesLeftOut, RequirementHistory.none());
    }
}
