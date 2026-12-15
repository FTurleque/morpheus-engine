package com.morpheus.provider.openspec;

import com.morpheus.application.foundation.StableKey;
import com.morpheus.application.foundation.TextDigest;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.evidence.SourceRange;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderCapability;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.provider.ProviderProbeStatus;
import com.morpheus.domain.requirement.RequirementDelta;
import com.morpheus.domain.requirement.RequirementDeltaId;
import com.morpheus.domain.requirement.RequirementDeltaKind;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.source.SourceLocator;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Normalizes OpenSpec ADDED/MODIFIED/REMOVED requirement deltas without applying M3 temporal projection. */
public final class OpenSpecRequirementDeltaReader {
    private static final Pattern DELTA_SECTION = Pattern.compile(
            "^##\\s+(ADDED|MODIFIED|REMOVED)\\s+Requirements\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UNNORMALIZED_DELTA_SECTION = Pattern.compile(
            "^##\\s+RENAMED\\s+Requirements\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final String SECTION_PREFIX = "## ";
    static final Pattern REQUIREMENT_HEADING = Pattern.compile("^###\\s+Requirement:(.+)$");
    static final Pattern SCENARIO_HEADING = Pattern.compile("^####\\s+Scenario:(.+)$");
    static final Pattern SCENARIO_STEP = Pattern.compile(
            "^-\\s+\\*\\*(GIVEN|AND|WHEN|THEN)\\*\\*\\s(.+)$",
            Pattern.CASE_INSENSITIVE);

    private final OpenSpecSpecificationProvider provider;

    public OpenSpecRequirementDeltaReader() {
        this(new OpenSpecSpecificationProvider());
    }

    OpenSpecRequirementDeltaReader(OpenSpecSpecificationProvider provider) {
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    public ReadResult read(Path workspaceRoot, EntityIdentityResolver identityResolver) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        ProviderIngestionBudget.Session budget = OpenSpecIngestionBudgets.open(root);
        return read(root, identityResolver, budget);
    }

    ReadResult read(
            Path workspaceRoot,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        Objects.requireNonNull(identityResolver, "identityResolver");
        Objects.requireNonNull(budget, "budget");

        var probe = provider.probe(root, budget);
        if (probe.status() != ProviderProbeStatus.SUPPORTED) {
            throw new IllegalArgumentException("OpenSpec workspace is not supported: " + root);
        }
        if (!probe.capabilities().contains(ProviderCapability.READ_CHANGES)) {
            throw new IllegalArgumentException("OpenSpec workspace has no readable changes: " + root);
        }
        return read(root, identityResolver, budget, probe, OpenSpecWorkspaceListing.changeRoots(root, budget));
    }

    /** Reads the deltas of the given change roots; the caller has already run and charged the probe and enumeration. */
    ReadResult read(
            Path workspaceRoot,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            ProviderProbeResult probe,
            List<Path> changeRoots) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        Objects.requireNonNull(identityResolver, "identityResolver");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(probe, "probe");
        Objects.requireNonNull(changeRoots, "changeRoots");

        List<RequirementDelta> deltas = new ArrayList<>();
        List<Evidence> evidence = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>(probe.diagnostics());
        int skippedRequirements = 0;
        int unclosedCodeFences = 0;

        for (Path changeRoot : changeRoots) {
            String changeKey = changeRoot.getFileName().toString();
            ChangeId changeId = new ChangeId(identityResolver.resolve(
                    OpenSpecSpecificationProvider.ID,
                    "change",
                    "change:" + changeKey));
            Path specsRoot = changeRoot.resolve("specs");
            for (Path specificationFile : OpenSpecWorkspaceListing.specificationFiles(
                    specsRoot, budget, "openspec/requirement-deltas")) {
                FileOutcome outcome = OpenSpecSourceAttribution.attribute(root, specificationFile, () -> normalizeDeltaFile(
                        root,
                        changeKey,
                        changeId,
                        specsRoot,
                        specificationFile,
                        identityResolver,
                        deltas,
                        evidence,
                        diagnostics,
                        budget));
                skippedRequirements += outcome.skippedRequirements();
                unclosedCodeFences += outcome.unclosedCodeFence() ? 1 : 0;
            }
        }

        long scenarios = deltas.stream().mapToLong(delta -> delta.scenarios().size()).sum();
        budget.addBlocks(deltas.size() + scenarios, "openspec/requirement-deltas");
        budget.addEntities(deltas.size() + scenarios + evidence.size(), "openspec/requirement-deltas");

        return new ReadResult(deltas, evidence, diagnostics, skippedRequirements, unclosedCodeFences);
    }

    /**
     * Reads one delta file. The code fence mask applies to both halves of the section decision: a fenced line neither
     * sets the current kind nor resets it. A fence still open at the end of the file is named, and no requirement
     * after its opening line is given a kind, because every section heading from there on is masked and the kind in
     * force would be a guess; such a requirement is skipped and named like one outside any section.
     */
    private FileOutcome normalizeDeltaFile(
            Path workspaceRoot,
            String changeKey,
            ChangeId changeId,
            Path specsRoot,
            Path specificationFile,
            EntityIdentityResolver identities,
            List<RequirementDelta> deltas,
            List<Evidence> evidence,
            List<Diagnostic> diagnostics,
            ProviderIngestionBudget.Session budget) {
        List<String> lines = OpenSpecSourceText.readAllLines(workspaceRoot, specificationFile, budget);
        String specificationKey = specificationKey(specsRoot, specificationFile);
        SourceLocator source = SourceLocator.file(workspaceRoot.relativize(specificationFile).toString());
        OpenSpecCodeFences fences = OpenSpecCodeFences.of(lines);
        int unclosedOpening = fences.unclosedOpening();
        RequirementDeltaKind currentKind = null;
        int skippedRequirements = 0;

        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            Matcher section = DELTA_SECTION.matcher(line);
            if (section.matches() && !fences.isFenced(index)) {
                currentKind = RequirementDeltaKind.valueOf(section.group(1).toUpperCase(Locale.ROOT));
                continue;
            }
            if (isSectionHeading(line) && !fences.isFenced(index)) {
                currentKind = null;
                if (!UNNORMALIZED_DELTA_SECTION.matcher(line).matches()) {
                    diagnostics.add(warning(
                            DiagnosticCode.UNRECOGNIZED_SECTION,
                            "OpenSpec delta section is not a requirement delta section and ends the previous one",
                            changeKey,
                            "section",
                            line.substring(SECTION_PREFIX.length()).trim(),
                            index,
                            source));
                }
                continue;
            }

            Matcher requirementHeading = REQUIREMENT_HEADING.matcher(line);
            if (!requirementHeading.matches()) {
                continue;
            }
            boolean afterUnclosedFence = isAfterUnclosedFence(fences, index);
            if (currentKind == null || afterUnclosedFence) {
                skippedRequirements++;
                diagnostics.add(warning(
                        DiagnosticCode.PARTIAL_INGESTION,
                        afterUnclosedFence
                                ? "OpenSpec requirement follows a code fence that is never closed and was not normalized"
                                : "OpenSpec requirement is outside any requirement delta section and was not normalized",
                        changeKey,
                        "requirement",
                        requirementHeading.group(1).trim(),
                        index,
                        source));
                continue;
            }
            if (fences.isFenced(index)) {
                continue;
            }

            int endExclusive = requirementEnd(lines, fences, index + 1);
            normalizeRequirementDelta(
                    lines,
                    fences,
                    index,
                    endExclusive,
                    changeKey,
                    changeId,
                    currentKind,
                    specificationKey,
                    source,
                    identities,
                    deltas,
                    evidence,
                    budget);
            index = endExclusive - 1;
        }
        if (unclosedOpening >= 0) {
            diagnostics.add(warning(
                    DiagnosticCode.UNCLOSED_CODE_FENCE,
                    "OpenSpec delta file opens a code fence that is never closed; the rest of the file is fenced",
                    changeKey,
                    "fence",
                    fences.unclosedRun(),
                    unclosedOpening,
                    source));
        }
        return new FileOutcome(skippedRequirements, unclosedOpening >= 0);
    }

    private void normalizeRequirementDelta(
            List<String> lines,
            OpenSpecCodeFences fences,
            int start,
            int endExclusive,
            String changeKey,
            ChangeId changeId,
            RequirementDeltaKind kind,
            String specificationKey,
            SourceLocator source,
            EntityIdentityResolver identities,
            List<RequirementDelta> deltas,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        Matcher heading = REQUIREMENT_HEADING.matcher(lines.get(start));
        if (!heading.matches()) {
            throw new IllegalStateException("requirement delta heading mismatch");
        }

        String title = heading.group(1).trim();
        String requirementKey = specificationKey + "/" + StableKey.fromTitle(title);
        String requirementExternalId = "requirement:" + requirementKey;
        RequirementId requirementId = new RequirementId(identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "requirement",
                requirementExternalId));

        String kindToken = kind.name().toLowerCase(Locale.ROOT);
        String deltaExternalId = "requirement-delta:" + changeKey + ":" + kindToken + ":" + requirementKey;
        RequirementDeltaId deltaId = new RequirementDeltaId(identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "requirement-delta",
                deltaExternalId));
        // Refused here, inside the file's attribution: the same refusal raised later by NormalizedProjectContent
        // escapes the reader and names no file.
        if (deltas.stream().anyMatch(existing -> existing.id().equals(deltaId))) {
            throw new IllegalArgumentException("OpenSpec delta declares the same requirement twice: " + title);
        }

        int firstScenario = endExclusive;
        for (int index = start + 1; index < endExclusive; index++) {
            if (!fences.isFenced(index) && SCENARIO_HEADING.matcher(lines.get(index)).matches()) {
                firstScenario = index;
                break;
            }
        }

        String statementText = OpenSpecSourceText.joinContent(lines, start + 1, firstScenario);
        Optional<String> statement = statementText.isBlank() ? Optional.empty() : Optional.of(statementText);
        int deltaEvidenceEnd = Math.max(start + 1, firstScenario);
        Evidence deltaEvidence = evidence(
                identities,
                deltaExternalId,
                source,
                lines,
                start + 1,
                deltaEvidenceEnd,
                budget);
        evidence.add(deltaEvidence);

        List<Scenario> deltaScenarios = new ArrayList<>();
        List<Integer> scenarioHeadings = new ArrayList<>();
        for (int index = firstScenario; index < endExclusive; index++) {
            if (!fences.isFenced(index) && SCENARIO_HEADING.matcher(lines.get(index)).matches()) {
                scenarioHeadings.add(index);
            }
        }

        for (int index = 0; index < scenarioHeadings.size(); index++) {
            int scenarioStart = scenarioHeadings.get(index);
            int scenarioEnd = index + 1 < scenarioHeadings.size()
                    ? scenarioHeadings.get(index + 1)
                    : endExclusive;
            Scenario scenario = normalizeScenario(
                    lines,
                    scenarioStart,
                    scenarioEnd,
                    changeKey,
                    kind,
                    requirementKey,
                    requirementId,
                    source,
                    identities,
                    evidence,
                    budget);
            if (deltaScenarios.stream().anyMatch(existing -> existing.id().equals(scenario.id()))) {
                throw new IllegalArgumentException(
                        "OpenSpec delta declares the same scenario twice in requirement " + title + ": "
                                + scenario.title());
            }
            deltaScenarios.add(scenario);
        }

        deltas.add(new RequirementDelta(
                deltaId,
                changeId,
                kind,
                specificationKey,
                requirementId,
                Optional.of(requirementKey),
                title,
                statement,
                deltaScenarios,
                provenance(deltaExternalId, source, deltaEvidence.id())));
    }

    private Scenario normalizeScenario(
            List<String> lines,
            int start,
            int endExclusive,
            String changeKey,
            RequirementDeltaKind kind,
            String requirementKey,
            RequirementId requirementId,
            SourceLocator source,
            EntityIdentityResolver identities,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        Matcher heading = SCENARIO_HEADING.matcher(lines.get(start));
        if (!heading.matches()) {
            throw new IllegalStateException("delta scenario heading mismatch");
        }

        String title = heading.group(1).trim();
        String externalId = "scenario-delta:"
                + changeKey + ":"
                + kind.name().toLowerCase(Locale.ROOT) + ":"
                + requirementKey + "/" + StableKey.fromTitle(title);
        List<String> preconditions = new ArrayList<>();
        StringBuilder action = new StringBuilder();
        StringBuilder expectedOutcome = new StringBuilder();

        for (int index = start + 1; index < endExclusive; index++) {
            Matcher step = SCENARIO_STEP.matcher(lines.get(index).trim());
            if (!step.matches()) {
                continue;
            }

            String keyword = step.group(1).toUpperCase(Locale.ROOT);
            String text = step.group(2).trim();
            switch (keyword) {
                case "GIVEN" -> preconditions.add(text);
                case "AND" -> {
                    if (action.isEmpty()) {
                        preconditions.add(text);
                    } else if (expectedOutcome.isEmpty()) {
                        append(action, text);
                    } else {
                        append(expectedOutcome, text);
                    }
                }
                case "WHEN" -> append(action, text);
                case "THEN" -> append(expectedOutcome, text);
                default -> throw new IllegalStateException("Unexpected scenario keyword: " + keyword);
            }
        }

        if (action.isEmpty() || expectedOutcome.isEmpty()) {
            throw new IllegalArgumentException("OpenSpec delta scenario is missing WHEN/THEN semantics: " + externalId);
        }

        Evidence scenarioEvidence = evidence(
                identities,
                externalId,
                source,
                lines,
                start + 1,
                endExclusive,
                budget);
        evidence.add(scenarioEvidence);

        ScenarioId scenarioId = new ScenarioId(identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "scenario-delta",
                externalId));
        return new Scenario(
                scenarioId,
                Optional.of(requirementId),
                title,
                preconditions,
                action.toString(),
                expectedOutcome.toString(),
                provenance(externalId, source, scenarioEvidence.id()));
    }

    /**
     * A requirement ends at the next requirement or level-two heading outside a fence, as the current specification
     * reader decides it. Past a fence that never closes every line is masked and no structure is left to read; the
     * headings there still end a requirement so that each one is named instead of being absorbed in silence.
     */
    private int requirementEnd(List<String> lines, OpenSpecCodeFences fences, int from) {
        for (int index = from; index < lines.size(); index++) {
            if (fences.isFenced(index) && !isAfterUnclosedFence(fences, index)) {
                continue;
            }
            if (REQUIREMENT_HEADING.matcher(lines.get(index)).matches() || isSectionHeading(lines.get(index))) {
                return index;
            }
        }
        return lines.size();
    }

    private static boolean isAfterUnclosedFence(OpenSpecCodeFences fences, int index) {
        return fences.hasUnclosedFence() && index > fences.unclosedOpening();
    }

    private static boolean isSectionHeading(String line) {
        return line.startsWith(SECTION_PREFIX);
    }

    private record FileOutcome(int skippedRequirements, boolean unclosedCodeFence) {
    }

    private Diagnostic warning(
            DiagnosticCode code,
            String message,
            String changeKey,
            String subjectKey,
            String subject,
            int lineIndex,
            SourceLocator source) {
        return new Diagnostic(
                code,
                DiagnosticSeverity.WARNING,
                message,
                Map.of(
                        "provider", OpenSpecSpecificationProvider.ID.value(),
                        "change", changeKey,
                        subjectKey, subject,
                        "line", Integer.toString(lineIndex + 1)),
                Optional.of(source.value()));
    }

    private String specificationKey(Path specsRoot, Path specificationFile) {
        Path relativeParent = specsRoot.relativize(specificationFile.getParent());
        String key = relativeParent.toString().replace('\\', '/');
        if (key.isBlank()) {
            throw new IllegalArgumentException("OpenSpec delta specification must live under a specification key directory");
        }
        return key;
    }

    private Provenance provenance(String externalId, SourceLocator source, EvidenceId evidenceId) {
        return new Provenance(
                OpenSpecSpecificationProvider.ID,
                Optional.of(OpenSpecSpecificationProvider.PROVIDER_VERSION),
                source,
                Optional.of(externalId),
                Optional.empty(),
                evidenceId);
    }

    private Evidence evidence(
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

    private void append(StringBuilder target, String value) {
        if (!target.isEmpty()) {
            target.append(" AND ");
        }
        target.append(value);
    }

    public record ReadResult(
            List<RequirementDelta> requirementDeltas,
            List<Evidence> evidence,
            List<Diagnostic> diagnostics,
            int skippedRequirements,
            int unclosedCodeFences) {
        public ReadResult {
            if (skippedRequirements < 0) {
                throw new IllegalArgumentException("skippedRequirements must be >= 0");
            }
            if (unclosedCodeFences < 0) {
                throw new IllegalArgumentException("unclosedCodeFences must be >= 0");
            }
            requirementDeltas = List.copyOf(Objects.requireNonNull(requirementDeltas, "requirementDeltas"));
            evidence = List.copyOf(Objects.requireNonNull(evidence, "evidence"));
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        }
    }
}
