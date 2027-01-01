package com.morpheus.provider.openspec;

import com.morpheus.application.foundation.StableKey;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.evidence.Evidence;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.morpheus.provider.openspec.OpenSpecSourceText.UPSTREAM_WHITESPACE;

/** Normalizes OpenSpec ADDED/MODIFIED/REMOVED requirement deltas without applying M3 temporal projection. */
public final class OpenSpecRequirementDeltaReader {
    private static final String BUDGET_SOURCE = "openspec/requirement-deltas";
    static final Pattern DELTA_SECTION = Pattern.compile(
            "^##" + UPSTREAM_WHITESPACE + "+(ADDED|MODIFIED|REMOVED)\\s+Requirements" + UPSTREAM_WHITESPACE + "*$",
            Pattern.CASE_INSENSITIVE);
    static final Pattern RENAMED_SECTION = Pattern.compile(
            "^##" + UPSTREAM_WHITESPACE + "+RENAMED\\s+Requirements" + UPSTREAM_WHITESPACE + "*$",
            Pattern.CASE_INSENSITIVE);
    static final Pattern REQUIREMENT_HEADING = Pattern.compile("^###" + UPSTREAM_WHITESPACE + "+Requirement:(.+)$");
    static final Pattern SCENARIO_HEADING = Pattern.compile("^####" + UPSTREAM_WHITESPACE + "+Scenario:(.+)$");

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
        return read(
                root, identityResolver, budget, probe,
                OpenSpecWorkspaceListing.activeChangeRoots(root, budget).rootsOrFirstRefusal());
    }

    /** Reads the deltas of the given change roots; the caller has already run and charged the probe and enumeration. */
    ReadResult read(
            Path workspaceRoot,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            ProviderProbeResult probe,
            List<OpenSpecChangeRoot> changeRoots) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        Objects.requireNonNull(identityResolver, "identityResolver");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(probe, "probe");
        Objects.requireNonNull(changeRoots, "changeRoots");

        Map<RequirementDeltaId, RequirementDelta> deltas = new LinkedHashMap<>();
        List<Evidence> evidence = new ArrayList<>();
        List<Diagnostic> diagnostics = new ArrayList<>(probe.diagnostics());
        int skippedRequirements = 0;
        int unclosedCodeFences = 0;

        for (OpenSpecChangeRoot changeRoot : changeRoots) {
            String changeKey = changeRoot.key();
            ChangeId changeId = new ChangeId(identityResolver.resolve(
                    OpenSpecSpecificationProvider.ID,
                    "change",
                    "change:" + changeRoot.identityKey()));
            Path specsRoot = changeRoot.directory().resolve("specs");
            for (Path specificationFile : OpenSpecWorkspaceListing.specificationFiles(
                    root, specsRoot, budget, BUDGET_SOURCE)) {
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

        long scenarios = deltas.values().stream().mapToLong(delta -> delta.scenarios().size()).sum();
        budget.addBlocks(deltas.size() + scenarios, BUDGET_SOURCE);
        budget.addEntities(deltas.size() + scenarios + evidence.size(), BUDGET_SOURCE);

        return new ReadResult(
                List.copyOf(deltas.values()), evidence, diagnostics, skippedRequirements, unclosedCodeFences);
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
            Map<RequirementDeltaId, RequirementDelta> deltas,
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
            if (OpenSpecSourceText.isSectionHeading(line) && !fences.isFenced(index)) {
                currentKind = null;
                if (!RENAMED_SECTION.matcher(line).matches()) {
                    diagnostics.add(warning(
                            DiagnosticCode.UNRECOGNIZED_SECTION,
                            "OpenSpec delta section is not a requirement delta section and ends the previous one",
                            changeKey,
                            "section",
                            OpenSpecSourceText.sectionTitle(line),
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
            if (fences.isFenced(index) && !afterUnclosedFence) {
                continue;
            }
            if (currentKind == null || afterUnclosedFence) {
                skippedRequirements++;
                diagnostics.add(warning(
                        DiagnosticCode.PARTIAL_INGESTION,
                        afterUnclosedFence
                                ? "OpenSpec requirement follows a code fence that is never closed and was not normalized"
                                : "OpenSpec requirement is outside any requirement delta section and was not normalized",
                        changeKey,
                        "requirement",
                        OpenSpecSourceText.strip(requirementHeading.group(1)),
                        index,
                        source));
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
            Map<RequirementDeltaId, RequirementDelta> deltas,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        Matcher heading = REQUIREMENT_HEADING.matcher(lines.get(start));
        if (!heading.matches()) {
            throw new IllegalStateException("requirement delta heading mismatch");
        }

        String title = OpenSpecSourceText.strip(heading.group(1));
        String requirementKey = specificationKey + "/" + StableKey.fromTitle(title);
        RequirementId requirementId = new RequirementId(identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "requirement",
                requirementExternalId(specificationKey, StableKey.fromTitle(title))));

        String kindToken = kind.name().toLowerCase(Locale.ROOT);
        String deltaExternalId = "requirement-delta:" + changeKey + ":" + kindToken + ":" + requirementKey;
        RequirementDeltaId deltaId = new RequirementDeltaId(identities.resolve(
                OpenSpecSpecificationProvider.ID,
                "requirement-delta",
                deltaExternalId));
        // Refused here, inside the file's attribution: the same refusal raised later by NormalizedProjectContent
        // escapes the reader and names no file.
        if (deltas.containsKey(deltaId)) {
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
        Evidence deltaEvidence = OpenSpecEvidence.evidence(
                identities,
                deltaExternalId,
                source,
                lines,
                start + 1,
                deltaEvidenceEnd,
                budget);
        evidence.add(deltaEvidence);

        Map<ScenarioId, Scenario> deltaScenarios = new LinkedHashMap<>();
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
            if (deltaScenarios.putIfAbsent(scenario.id(), scenario) != null) {
                throw new IllegalArgumentException(
                        "OpenSpec delta declares the same scenario twice in requirement " + title + ": "
                                + scenario.title());
            }
        }

        deltas.put(deltaId, new RequirementDelta(
                deltaId,
                changeId,
                kind,
                specificationKey,
                requirementId,
                Optional.of(requirementKey),
                title,
                statement,
                List.copyOf(deltaScenarios.values()),
                OpenSpecEvidence.provenance(deltaExternalId, source, deltaEvidence.id())));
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

        String title = OpenSpecSourceText.strip(heading.group(1));
        String externalId = "scenario-delta:"
                + changeKey + ":"
                + kind.name().toLowerCase(Locale.ROOT) + ":"
                + requirementKey + "/" + StableKey.fromTitle(title);
        OpenSpecScenarioSteps steps = OpenSpecScenarioSteps.read(lines, start + 1, endExclusive);

        if (!steps.statesAnActionAndAnOutcome()) {
            throw new IllegalArgumentException("OpenSpec delta scenario is missing WHEN/THEN semantics: " + externalId);
        }

        Evidence scenarioEvidence = OpenSpecEvidence.evidence(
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
                steps.preconditions(),
                steps.action(),
                steps.expectedOutcome(),
                OpenSpecEvidence.provenance(externalId, source, scenarioEvidence.id()));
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
            if (REQUIREMENT_HEADING.matcher(lines.get(index)).matches()
                    || OpenSpecSourceText.isSectionHeading(lines.get(index))) {
                return index;
            }
        }
        return lines.size();
    }

    private static boolean isAfterUnclosedFence(OpenSpecCodeFences fences, int index) {
        return fences.hasUnclosedFence() && index > fences.unclosedOpening();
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

    /** The external identifier a requirement has, current, proposed or archived. */
    static String requirementExternalId(String specificationKey, String titleKey) {
        return "requirement:" + specificationKey + "/" + titleKey;
    }

    private String specificationKey(Path specsRoot, Path specificationFile) {
        Path relativeParent = specsRoot.relativize(specificationFile.getParent());
        String key = relativeParent.toString().replace('\\', '/');
        if (key.isBlank()) {
            throw new IllegalArgumentException("OpenSpec delta specification must live under a specification key directory");
        }
        return key;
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
