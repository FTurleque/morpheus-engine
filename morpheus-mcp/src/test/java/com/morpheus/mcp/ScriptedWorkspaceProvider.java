package com.morpheus.mcp;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.provider.SpecificationProvider;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderCapability;
import com.morpheus.domain.provider.ProviderCapabilitySet;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.provider.ProviderProbeStatus;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * A provider for tests of the MCP server, whose module compiles against none: a workspace is the file
 * {@code sources/requirements.txt}, one requirement title per line. {@code refusal} fails every category of the read
 * with these error diagnostics, {@code failure} is thrown instead of reading, {@code warnings} accompany the content.
 */
final class ScriptedWorkspaceProvider implements SpecificationProvider, SpecificationContentReader {
    static final Path SOURCE = Path.of("sources", "requirements.txt");
    private static final ProviderId ID = new ProviderId("scripted");

    List<Diagnostic> refusal = List.of();
    List<Diagnostic> warnings = List.of();
    RuntimeException failure;
    int reads;

    PublishableProviderCatalog catalog() {
        return new PublishableProviderCatalog(
                List.of(new PublishableProvider(this, this, List.of(Path.of("sources")), 0)));
    }

    static void write(Path workspace, String... titles) throws IOException {
        Files.createDirectories(workspace.resolve(SOURCE).getParent());
        Files.write(workspace.resolve(SOURCE), List.of(titles));
    }

    @Override
    public ProviderId id() {
        return ID;
    }

    @Override
    public ProviderId providerId() {
        return ID;
    }

    @Override
    public String version() {
        return "1";
    }

    @Override
    public boolean remote() {
        return false;
    }

    @Override
    public ProviderProbeResult probe(Path workspaceRoot) {
        return new ProviderProbeResult(ID, "1", ProviderProbeStatus.SUPPORTED, Optional.empty(), Optional.empty(),
                Optional.empty(), ProviderCapabilitySet.of(ProviderCapability.READ_CHANGES), false, List.of());
    }

    @Override
    public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
        reads++;
        if (failure != null) {
            throw failure;
        }
        ReadCategoryStatus status = refusal.isEmpty() ? ReadCategoryStatus.READ : ReadCategoryStatus.FAILED;
        List<ReadCategoryReport> reports = ProjectContentIngestion.PUBLISHED_CATEGORIES.stream()
                .map(category -> ReadCategoryReport.of(category, status, 0))
                .toList();
        return new ProviderReadResult(ID, refusal.isEmpty() ? Optional.of(content(request)) : Optional.empty(), reports, refusal);
    }

    private NormalizedProjectContent content(ProviderReadRequest request) {
        SourceLocator source = SourceLocator.file("sources/requirements.txt");
        Evidence evidence = new Evidence(EvidenceId.generate(), source, Optional.empty(), Optional.empty());
        Provenance provenance = new Provenance(
                ID, Optional.of("1"), source, Optional.of("scripted"), Optional.empty(), evidence.id());
        Specification specification = new Specification(SpecificationId.generate(), request.projectId(),
                "scripted", "Scripted", Optional.empty(), provenance);
        List<Requirement> requirements = titles(request.workspaceRoot()).stream()
                .map(title -> new Requirement(RequirementId.generate(), specification.id(), Optional.of(title),
                        title, "The system SHALL " + title + ".", provenance))
                .toList();
        return NormalizedProjectContent.currentSpecificationsOnly(
                new ProjectSpecification(request.projectId(), "scripted",
                        SourceLocator.file(request.workspaceRoot().toString())),
                List.of(specification), requirements, List.of(), List.of(evidence), warnings);
    }

    private static List<String> titles(Path workspace) {
        try {
            return Files.readAllLines(workspace.resolve(SOURCE));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
