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
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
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
import com.morpheus.domain.requirement.RequirementDelta;
import com.morpheus.domain.requirement.RequirementDeltaId;
import com.morpheus.domain.requirement.RequirementDeltaKind;
import com.morpheus.domain.requirement.RequirementHistory;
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
 * {@code sources/requirements.txt}, one requirement title per line, and the change {@code sources/change.txt} proposes
 * when it exists. {@code refusal} fails every category of the read with these error diagnostics, {@code failure} is
 * thrown instead of reading, {@code warnings} accompany the content.
 */
final class ScriptedWorkspaceProvider implements SpecificationProvider, SpecificationContentReader {
    static final Path SOURCE = Path.of("sources", "requirements.txt");
    static final Path CHANGE = Path.of("sources", "change.txt");
    /** What a title of the change starts with when the change modifies the requirement instead of adding it. */
    static final String MODIFIED = "MODIFIED ";
    private static final ProviderId ID =new ProviderId("scripted");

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

    /** The one change of the workspace, which adds a requirement per title, or modifies it after {@link #MODIFIED}. */
    static void propose(Path workspace, String... titles) throws IOException {
        Files.write(workspace.resolve(CHANGE), List.of(titles));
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
        return new ProviderReadResult(ID, refusal.isEmpty() ? Optional.of(content(request, identityResolver)) : Optional.empty(), reports, refusal);
    }

    private NormalizedProjectContent content(ProviderReadRequest request, EntityIdentityResolver identities) {
        SourceLocator source = SourceLocator.file("sources/requirements.txt");
        Evidence evidence = new Evidence(EvidenceId.generate(), source, Optional.empty(), Optional.empty());
        Provenance provenance = new Provenance(
                ID, Optional.of("1"), source, Optional.of("scripted"), Optional.empty(), evidence.id());
        Specification specification = new Specification(SpecificationId.generate(), request.projectId(),
                "scripted", "Scripted", Optional.empty(), provenance);
        List<Requirement> requirements = titles(request.workspaceRoot(), SOURCE).stream()
                .map(title -> new Requirement(RequirementId.generate(), specification.id(), Optional.of(title),
                        title, "The system SHALL " + title + ".", provenance))
                .toList();
        ProjectSpecification project = new ProjectSpecification(request.projectId(), "scripted",
                SourceLocator.file(request.workspaceRoot().toString()));
        if (!Files.exists(request.workspaceRoot().resolve(CHANGE))) {
            return NormalizedProjectContent.currentSpecificationsOnly(
                    project, List.of(specification), requirements, List.of(), List.of(evidence), warnings);
        }
        ChangeProposal change = ChangeProposal.notArchived(
                new ChangeId(identities.resolve(ID, "change", "change:scripted")), request.projectId(),
                Optional.of("scripted"), "Scripted change", "Add requirements", List.of(), List.of(), List.of(), provenance);
        List<RequirementDelta> proposed = titles(request.workspaceRoot(), CHANGE).stream()
                .map(line -> {
                    RequirementDeltaKind kind = line.startsWith(MODIFIED)
                            ? RequirementDeltaKind.MODIFIED : RequirementDeltaKind.ADDED;
                    String title = kind == RequirementDeltaKind.MODIFIED ? line.substring(MODIFIED.length()) : line;
                    return new RequirementDelta(
                            new RequirementDeltaId(identities.resolve(ID, "requirement-delta", "requirement-delta:" + line)),
                            change.id(), kind, specification.key(),
                            new RequirementId(identities.resolve(ID, "requirement", "requirement:" + title)),
                            Optional.of(title), title, Optional.of("The system SHALL " + title + "."), List.of(), provenance);
                })
                .toList();
        return new NormalizedProjectContent(project, List.of(specification), requirements, List.of(), List.of(change),
                proposed, List.of(), List.of(), List.of(), List.of(), List.of(evidence), warnings, 0, RequirementHistory.none());
    }

    private static List<String> titles(Path workspace, Path source) {
        try {
            return Files.readAllLines(workspace.resolve(source));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
