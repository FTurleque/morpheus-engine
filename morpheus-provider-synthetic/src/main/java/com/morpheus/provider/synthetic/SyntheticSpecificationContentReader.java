package com.morpheus.provider.synthetic;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.domain.acceptance.AcceptanceCriterion;
import com.morpheus.domain.acceptance.AcceptanceCriterionId;
import com.morpheus.domain.acceptance.VerificationStatus;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.evidence.SourceRange;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeStatus;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Normalizes the verification-only synthetic JSON source through the public read contract. */
public final class SyntheticSpecificationContentReader implements SpecificationContentReader {
    private static final String INGESTION_BUDGET_GROUP = "ingestion-budget";

    private final SyntheticSpecificationProvider provider;
    private final SyntheticConstraintSemanticsReader constraintReader = new SyntheticConstraintSemanticsReader();

    public SyntheticSpecificationContentReader() {
        this(new SyntheticSpecificationProvider());
    }

    SyntheticSpecificationContentReader(SyntheticSpecificationProvider provider) {
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    @Override
    public ProviderId providerId() {
        return SyntheticSpecificationProvider.ID;
    }

    @Override
    public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(identityResolver, "identityResolver");

        Path root = request.workspaceRoot();
        var probe = provider.probe(root);
        if (probe.status() != ProviderProbeStatus.SUPPORTED) {
            List<Diagnostic> diagnostics = probe.diagnostics().isEmpty()
                    ? List.of(Diagnostic.error(
                            DiagnosticCode.UNSUPPORTED_SOURCE,
                            "Synthetic provider does not recognize the requested workspace",
                            Map.of("workspace", root.toString())))
                    : probe.diagnostics();
            return new ProviderReadResult(
                    providerId(),
                    Optional.empty(),
                    request.requestedCategories().stream()
                            .sorted()
                            .map(category -> report(category, ReadCategoryStatus.FAILED, 0, diagnostics.getFirst().code()))
                            .toList(),
                    diagnostics);
        }

        try {
            SafeWorkspaceFileResolver files = SafeWorkspaceFileResolver.rootedAt(root);
            ProviderIngestionBudget.Session budget = ProviderIngestionBudget.DEFAULT.open(files);
            String sourceText = budget.readDocument(Path.of(SyntheticSpecificationProvider.SOURCE_FILE));
            Map<String, Object> payload = SyntheticJsonParser.parseObject(sourceText);
            Normalization normalization = normalize(payload, sourceText, request, identityResolver, budget);

            List<Diagnostic> diagnostics = new ArrayList<>();
            List<ReadCategoryReport> reports = new ArrayList<>();
            for (ReadCategory category : request.requestedCategories().stream().sorted().toList()) {
                reports.add(report(category, normalization, diagnostics));
            }

            NormalizedProjectContent content = new NormalizedProjectContent(
                    normalization.project(),
                    normalization.specifications(),
                    normalization.requirements(),
                    normalization.scenarios(),
                    normalization.changes(),
                    List.of(),
                    normalization.constraints(),
                    List.of(),
                    List.of(),
                    normalization.acceptanceCriteria(),
                    normalization.evidence(),
                    diagnostics);
            return new ProviderReadResult(providerId(), Optional.of(content), reports, diagnostics);
        } catch (ProviderIngestionLimitException limit) {
            return budgetRefusal(request, limit);
        } catch (IOException | IllegalArgumentException exception) {
            Diagnostic diagnostic = Diagnostic.error(
                    DiagnosticCode.INVALID_SOURCE,
                    "Synthetic source read failed: " + exception.getMessage(),
                    Map.of("source", SyntheticSpecificationProvider.SOURCE_FILE));
            return new ProviderReadResult(
                    providerId(),
                    Optional.empty(),
                    request.requestedCategories().stream()
                            .sorted()
                            .map(category -> report(category, ReadCategoryStatus.FAILED, 0, diagnostic.code()))
                            .toList(),
                    List.of(diagnostic));
        }
    }

    /** A refusal of the whole read: every category fails, and the refusal is not attributed to a file (ADR-0028). */
    private ProviderReadResult budgetRefusal(ProviderReadRequest request, ProviderIngestionLimitException limit) {
        Diagnostic diagnostic = Diagnostic.error(
                DiagnosticCode.INVALID_SOURCE,
                "Synthetic content reader failed for group " + INGESTION_BUDGET_GROUP + ": "
                        + ServerLocationDisclosure.relayableText(limit),
                Map.of(
                        "provider", providerId().value(),
                        "group", INGESTION_BUDGET_GROUP,
                        "exception", limit.getClass().getSimpleName()));
        return new ProviderReadResult(
                providerId(),
                Optional.empty(),
                request.requestedCategories().stream()
                        .sorted()
                        .map(category -> new ReadCategoryReport(
                                category,
                                ReadCategoryStatus.FAILED,
                                0,
                                List.of(DiagnosticCode.INVALID_SOURCE),
                                Optional.of("provider ingestion budget exceeded")))
                        .toList(),
                List.of(diagnostic));
    }

    private Normalization normalize(
            Map<String, Object> payload,
            String sourceText,
            ProviderReadRequest request,
            EntityIdentityResolver identities,
            ProviderIngestionBudget.Session budget) throws IOException {
        ReadScope scope = new ReadScope(
                SourceLocator.file(SyntheticSpecificationProvider.SOURCE_FILE),
                sourceText,
                Math.max(1, sourceText.lines().toList().size()),
                identities,
                budget,
                new ArrayList<>());
        List<AcceptanceCriterion> acceptanceCriteria = new ArrayList<>();

        Map<String, Object> current = object(payload, "current");
        Specification specification = specification(object(current, "specification"), request, scope);

        List<Requirement> requirements = new ArrayList<>();
        List<Scenario> scenarios = new ArrayList<>();
        for (Object rawRequirement : array(current, "requirements")) {
            requirement(rawRequirement, specification.id(), scope, requirements, scenarios, acceptanceCriteria);
        }

        List<ChangeProposal> changes = new ArrayList<>();
        List<Constraint> constraints = new ArrayList<>();
        for (Object rawChange : array(object(payload, "proposed"), "changes")) {
            change(rawChange, request, scope, changes, constraints, acceptanceCriteria);
        }

        ProjectSpecification project = project(request);
        budget.addEntities(
                1L + requirements.size() + scenarios.size() + changes.size()
                        + constraints.size() + acceptanceCriteria.size() + scope.evidence().size(),
                SyntheticSpecificationProvider.SOURCE_FILE);
        return new Normalization(
                project,
                List.of(specification),
                requirements,
                scenarios,
                changes,
                constraints,
                acceptanceCriteria,
                scope.evidence());
    }

    private Specification specification(
            Map<String, Object> specificationSource, ProviderReadRequest request, ReadScope scope) {
        String specificationKey = string(specificationSource, "key");
        String specificationTitle = string(specificationSource, "title");
        String specificationExternalId = "specification:" + specificationKey;
        Evidence specificationEvidence = evidence(scope, specificationExternalId);
        scope.evidence().add(specificationEvidence);
        SpecificationId specificationId = new SpecificationId(scope.identities().resolve(
                providerId(), "specification", specificationExternalId));
        return new Specification(
                specificationId,
                request.projectId(),
                specificationKey,
                specificationTitle,
                Optional.empty(),
                provenance(specificationExternalId, scope.source(), specificationEvidence.id()));
    }

    /** Reads one requirement, then its scenarios, then its acceptance criteria, in the order the source lists them. */
    private void requirement(
            Object rawRequirement,
            SpecificationId specificationId,
            ReadScope scope,
            List<Requirement> requirements,
            List<Scenario> scenarios,
            List<AcceptanceCriterion> acceptanceCriteria) throws IOException {
        Map<String, Object> requirementSource = object(rawRequirement, "requirement");
        String requirementKey = string(requirementSource, "key");
        String requirementExternalId = "requirement:" + requirementKey;
        Evidence requirementEvidence = evidence(scope, requirementExternalId);
        scope.evidence().add(requirementEvidence);
        RequirementId requirementId = new RequirementId(scope.identities().resolve(
                providerId(), "requirement", requirementExternalId));
        requirements.add(new Requirement(
                requirementId,
                specificationId,
                Optional.of(requirementKey),
                string(requirementSource, "title"),
                string(requirementSource, "statement"),
                provenance(requirementExternalId, scope.source(), requirementEvidence.id())));

        for (Object rawScenario : array(requirementSource, "scenarios")) {
            scenarios.add(scenario(object(rawScenario, "scenario"), requirementKey, requirementId, scope));
        }
        for (Object rawCriterion : optionalArray(requirementSource, "acceptance_criteria")) {
            acceptanceCriteria.add(acceptanceCriterion(
                    object(rawCriterion, "acceptance criterion"),
                    Optional.of(requirementId),
                    Optional.empty(),
                    requirementExternalId,
                    scope));
        }
    }

    private Scenario scenario(
            Map<String, Object> scenarioSource, String requirementKey, RequirementId requirementId, ReadScope scope) {
        String scenarioTitle = string(scenarioSource, "title");
        String scenarioExternalId = "scenario:" + requirementKey + "/" + persistedScenarioKey(scenarioTitle);
        ScenarioSemantics semantics = semantics(strings(scenarioSource, "steps"));
        Evidence scenarioEvidence = evidence(scope, scenarioExternalId);
        scope.evidence().add(scenarioEvidence);
        ScenarioId scenarioId = new ScenarioId(scope.identities().resolve(providerId(), "scenario", scenarioExternalId));
        return new Scenario(
                scenarioId,
                Optional.of(requirementId),
                scenarioTitle,
                semantics.preconditions(),
                semantics.action(),
                semantics.expectedOutcome(),
                provenance(scenarioExternalId, scope.source(), scenarioEvidence.id()));
    }

    /** Reads one change, then its constraints, then its acceptance criteria, in the order the source lists them. */
    private void change(
            Object rawChange,
            ProviderReadRequest request,
            ReadScope scope,
            List<ChangeProposal> changes,
            List<Constraint> constraints,
            List<AcceptanceCriterion> acceptanceCriteria) throws IOException {
        Map<String, Object> changeSource = object(rawChange, "change");
        String changeKey = string(changeSource, "key");
        String changeExternalId = "change:" + changeKey;
        Map<String, Object> proposal = object(changeSource, "proposal");
        Evidence changeEvidence = evidence(scope, changeExternalId);
        scope.evidence().add(changeEvidence);
        ChangeId changeId = new ChangeId(scope.identities().resolve(providerId(), "change", changeExternalId));
        changes.add(new ChangeProposal(
                changeId,
                request.projectId(),
                Optional.of(changeKey),
                string(changeSource, "title"),
                string(proposal, "intent"),
                strings(proposal, "scope"),
                strings(proposal, "out_of_scope"),
                strings(proposal, "risks"),
                provenance(changeExternalId, scope.source(), changeEvidence.id())));

        constraints.addAll(constraintReader.read(
                optionalArray(changeSource, "constraints"),
                changeId,
                changeExternalId,
                scope.budget(),
                scope.source(),
                scope.sourceText(),
                scope.sourceLines(),
                scope.identities(),
                scope.evidence()));

        for (Object rawCriterion : optionalArray(changeSource, "acceptance_criteria")) {
            acceptanceCriteria.add(acceptanceCriterion(
                    object(rawCriterion, "acceptance criterion"),
                    Optional.empty(),
                    Optional.of(changeId),
                    changeExternalId,
                    scope));
        }
    }

    private ProjectSpecification project(ProviderReadRequest request) {
        String displayName = request.workspaceRoot().getFileName() == null
                ? request.workspaceRoot().toString()
                : request.workspaceRoot().getFileName().toString();
        return new ProjectSpecification(
                request.projectId(),
                displayName,
                ProviderProjectRoot.locator(request.workspaceRoot()));
    }

    private AcceptanceCriterion acceptanceCriterion(
            Map<String, Object> criterionSource,
            Optional<RequirementId> requirementId,
            Optional<ChangeId> changeId,
            String ownerExternalId,
            ReadScope scope) throws IOException {
        String key = string(criterionSource, "key");
        String criterionExternalId = "acceptance-criterion:" + ownerExternalId + "/" + key;
        Evidence criterionEvidence = evidence(scope, criterionExternalId);
        scope.evidence().add(criterionEvidence);

        List<EvidenceId> verificationEvidenceIds = new ArrayList<>();
        for (Object rawVerificationEvidence : optionalArray(criterionSource, "verification_evidence")) {
            Map<String, Object> verificationEvidence = object(rawVerificationEvidence, "verification evidence");
            String relativePath = string(verificationEvidence, "source");
            Evidence item = fileEvidence(
                    scope.budget(),
                    relativePath,
                    scope.identities(),
                    criterionExternalId + "/verification/" + relativePath);
            scope.evidence().add(item);
            verificationEvidenceIds.add(item.id());
        }

        VerificationStatus status;
        try {
            status = VerificationStatus.valueOf(string(criterionSource, "verification_status").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "unsupported verification_status for acceptance criterion " + key,
                    exception);
        }

        AcceptanceCriterionId criterionId = new AcceptanceCriterionId(scope.identities().resolve(
                providerId(), "acceptance-criterion", criterionExternalId));
        return new AcceptanceCriterion(
                criterionId,
                requirementId,
                changeId,
                string(criterionSource, "title"),
                string(criterionSource, "condition"),
                status,
                verificationEvidenceIds,
                provenance(criterionExternalId, scope.source(), criterionEvidence.id()));
    }

    private Evidence fileEvidence(
            ProviderIngestionBudget.Session budget,
            String relativePath,
            EntityIdentityResolver identities,
            String externalId) throws IOException {
        String text = budget.readEvidence(Path.of(relativePath));
        int lines = Math.max(1, text.lines().toList().size());
        EvidenceId evidenceId = new EvidenceId(identities.resolve(
                providerId(), "evidence", "evidence:" + externalId));
        return new Evidence(
                evidenceId,
                SourceLocator.file(relativePath),
                Optional.of(new SourceRange(1, lines)),
                Optional.of(TextDigest.sha256(text)));
    }

    private ReadCategoryReport report(
            ReadCategory category,
            Normalization normalization,
            List<Diagnostic> diagnostics) {
        return switch (category) {
            case CURRENT_SPECIFICATIONS -> ReadCategoryReport.of(
                    category, ReadCategoryStatus.READ, normalization.specifications().size());
            case REQUIREMENTS -> ReadCategoryReport.of(
                    category, ReadCategoryStatus.READ, normalization.requirements().size());
            case SCENARIOS -> ReadCategoryReport.of(
                    category, ReadCategoryStatus.READ, normalization.scenarios().size());
            case CHANGES -> normalization.changes().isEmpty()
                    ? ReadCategoryReport.of(category, ReadCategoryStatus.ABSENT, 0)
                    : ReadCategoryReport.of(category, ReadCategoryStatus.READ, normalization.changes().size());
            case CONSTRAINTS -> normalization.constraints().isEmpty()
                    ? ReadCategoryReport.of(category, ReadCategoryStatus.ABSENT, 0)
                    : ReadCategoryReport.of(category, ReadCategoryStatus.READ, normalization.constraints().size());
            case ACCEPTANCE_CRITERIA -> normalization.acceptanceCriteria().isEmpty()
                    ? ReadCategoryReport.of(category, ReadCategoryStatus.ABSENT, 0)
                    : ReadCategoryReport.of(category, ReadCategoryStatus.READ, normalization.acceptanceCriteria().size());
            default -> unsupported(category, diagnostics);
        };
    }

    private ReadCategoryReport unsupported(ReadCategory category, List<Diagnostic> diagnostics) {
        Diagnostic diagnostic = Diagnostic.warning(
                DiagnosticCode.OPTIONAL_CAPABILITY_UNAVAILABLE,
                "Synthetic verification provider does not expose requested category " + category,
                Map.of("category", category.name(), "provider", providerId().value()));
        diagnostics.add(diagnostic);
        return report(category, ReadCategoryStatus.UNSUPPORTED, 0, diagnostic.code());
    }

    private ReadCategoryReport report(
            ReadCategory category,
            ReadCategoryStatus status,
            int itemCount,
            DiagnosticCode code) {
        return new ReadCategoryReport(category, status, itemCount, List.of(code), Optional.empty());
    }

    private ScenarioSemantics semantics(List<String> steps) {
        List<String> preconditions = new ArrayList<>();
        StringBuilder action = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String raw : steps) {
            String step = raw.trim();
            int separator = step.indexOf(' ');
            if (separator <= 0) {
                continue;
            }
            String keyword = step.substring(0, separator).toUpperCase(Locale.ROOT);
            String text = step.substring(separator + 1).trim();
            switch (keyword) {
                case "GIVEN" -> preconditions.add(text);
                case "WHEN" -> append(action, text);
                case "THEN" -> append(expected, text);
                case "AND" -> {
                    if (action.isEmpty()) {
                        preconditions.add(text);
                    } else if (expected.isEmpty()) {
                        append(action, text);
                    } else {
                        append(expected, text);
                    }
                }
                default -> {
                    // Synthetic source keeps unknown step words provider-internal rather than leaking them.
                }
            }
        }
        if (action.isEmpty() || expected.isEmpty()) {
            throw new IllegalArgumentException("synthetic scenario requires WHEN and THEN semantics");
        }
        return new ScenarioSemantics(preconditions, action.toString(), expected.toString());
    }

    private void append(StringBuilder target, String value) {
        if (!target.isEmpty()) {
            target.append("; ");
        }
        target.append(value);
    }

    private Provenance provenance(String externalId, SourceLocator source, EvidenceId evidenceId) {
        return new Provenance(
                providerId(),
                Optional.of(SyntheticSpecificationProvider.PROVIDER_VERSION),
                source,
                Optional.of(externalId),
                Optional.empty(),
                evidenceId);
    }

    private Evidence evidence(ReadScope scope, String externalId) {
        EvidenceId evidenceId = new EvidenceId(scope.identities().resolve(
                providerId(), "evidence", "evidence:" + externalId));
        return new Evidence(
                evidenceId,
                scope.source(),
                Optional.of(new SourceRange(1, scope.sourceLines())),
                Optional.of(TextDigest.sha256(scope.sourceText())));
    }

    /**
     * The key segment of a synthetic scenario identity. It keeps the ASCII letters and digits of the title and drops
     * every other character, accents included: synthetic identities are persisted, and a title that the shared
     * {@code StableKey} folds differently would receive a new identity at its next ingestion.
     */
    private static String persistedScenarioKey(String title) {
        return title.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(?:^-)|(?:-$)", "");
    }

    private Map<String, Object> object(Map<String, Object> source, String key) {
        return object(source.get(key), key);
    }

    private Map<String, Object> object(Object value, String name) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(name + " must be an object");
        }
        // The value was checked to be a Map just above, and it comes from SyntheticJsonParser, which builds every
        // JSON object with the member names -- strings -- as keys.
        @SuppressWarnings("unchecked")
        Map<String, Object> typed = (Map<String, Object>) map;
        return typed;
    }

    private List<Object> array(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException(key + " must be an array");
        }
        return List.copyOf(list);
    }

    private List<Object> optionalArray(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException(key + " must be an array");
        }
        return List.copyOf(list);
    }

    private List<String> strings(Map<String, Object> source, String key) {
        return array(source, key).stream().map(value -> {
            if (!(value instanceof String text)) {
                throw new IllegalArgumentException(key + " must contain strings");
            }
            return text;
        }).toList();
    }

    private String string(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(key + " must be a non-blank string");
        }
        return text.trim();
    }

    /** What every category read shares; {@code evidence} collects, in reading order, the evidence each category adds. */
    private record ReadScope(
            SourceLocator source,
            String sourceText,
            int sourceLines,
            EntityIdentityResolver identities,
            ProviderIngestionBudget.Session budget,
            List<Evidence> evidence) {
    }

    private record ScenarioSemantics(List<String> preconditions, String action, String expectedOutcome) {
        private ScenarioSemantics {
            preconditions = List.copyOf(preconditions);
        }
    }

    private record Normalization(
            ProjectSpecification project,
            List<Specification> specifications,
            List<Requirement> requirements,
            List<Scenario> scenarios,
            List<ChangeProposal> changes,
            List<Constraint> constraints,
            List<AcceptanceCriterion> acceptanceCriteria,
            List<Evidence> evidence) {
        private Normalization {
            specifications = List.copyOf(specifications);
            requirements = List.copyOf(requirements);
            scenarios = List.copyOf(scenarios);
            changes = List.copyOf(changes);
            constraints = List.copyOf(constraints);
            acceptanceCriteria = List.copyOf(acceptanceCriteria);
            evidence = List.copyOf(evidence);
        }
    }
}
