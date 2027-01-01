package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.application.read.ReadCategoryReport;
import com.morpheus.application.read.ReadCategoryStatus;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.security.ServerLocationDisclosure;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.diagnostic.DiagnosticSeverity;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.provider.ProviderCapability;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.provider.ProviderProbeStatus;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementDelta;
import com.morpheus.domain.requirement.RequirementHistory;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementWriting;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.task.ImplementationTask;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Unified M2 OpenSpec read adapter with explicit per-category outcomes. */
public final class OpenSpecSpecificationContentReader implements SpecificationContentReader {
    private static final String ARCHIVE_LEFT_OUT = "at least one archived change exceeds the budget of the archive";
    private static final String ARCHIVE_EXCLUDED = "the request excludes the archived changes, which were not read";

    private final OpenSpecSpecificationProvider provider;
    private final OpenSpecCurrentSpecificationReader currentReader;
    private final OpenSpecChangeMetadataReader changeReader;
    private final OpenSpecArchiveReader archiveReader;
    private final OpenSpecRequirementDeltaReader deltaReader;

    public OpenSpecSpecificationContentReader() {
        this(OpenSpecWorkspaceListing.MAX_ARCHIVED_DIRECTORIES);
    }

    OpenSpecSpecificationContentReader(int maxArchivedDirectories) {
        this(
                new OpenSpecSpecificationProvider(),
                new OpenSpecCurrentSpecificationReader(),
                new OpenSpecChangeMetadataReader(),
                new OpenSpecRequirementDeltaReader(),
                maxArchivedDirectories);
    }

    OpenSpecSpecificationContentReader(
            OpenSpecSpecificationProvider provider,
            OpenSpecCurrentSpecificationReader currentReader,
            OpenSpecChangeMetadataReader changeReader,
            OpenSpecRequirementDeltaReader deltaReader,
            int maxArchivedDirectories) {
        this.provider = Objects.requireNonNull(provider, "provider");
        this.currentReader = Objects.requireNonNull(currentReader, "currentReader");
        this.changeReader = Objects.requireNonNull(changeReader, "changeReader");
        this.archiveReader = new OpenSpecArchiveReader(changeReader, maxArchivedDirectories);
        this.deltaReader = Objects.requireNonNull(deltaReader, "deltaReader");
    }

    @Override
    public ProviderId providerId() {
        return OpenSpecSpecificationProvider.ID;
    }

    @Override
    public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(identityResolver, "identityResolver");
        return read(
                request,
                identityResolver,
                OpenSpecIngestionBudgets.open(request.workspaceRoot()),
                OpenSpecIngestionBudgets.open(request.workspaceRoot()));
    }

    /** Reads the current content on {@code budget} and the archive on {@code archiveBudget}, which share no count. */
    ProviderReadResult read(
            ProviderReadRequest request,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            ProviderIngestionBudget.Session archiveBudget) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(identityResolver, "identityResolver");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(archiveBudget, "archiveBudget");

        Path root = request.workspaceRoot();
        ProviderProbeResult probe = provider.probe(root, budget);
        List<Diagnostic> diagnostics = new ArrayList<>(probe.diagnostics());

        if (probe.status() != ProviderProbeStatus.SUPPORTED) {
            List<DiagnosticCode> codes = diagnostics.stream().map(Diagnostic::code).distinct().toList();
            List<ReadCategoryReport> reports = ordered(request.requestedCategories()).stream()
                    .map(category -> new ReadCategoryReport(
                            category,
                            ReadCategoryStatus.FAILED,
                            0,
                            codes,
                            Optional.of("provider probe did not support the requested source")))
                    .toList();
            return new ProviderReadResult(providerId(), Optional.empty(), reports, diagnostics);
        }

        ReadState state;
        try {
            state = readAvailableGroups(request, identityResolver, probe, diagnostics, budget, archiveBudget);
        } catch (ProviderIngestionLimitException exception) {
            addDistinct(diagnostics, List.of(invalidSource("ingestion-budget", exception)));
            List<ReadCategoryReport> reports = ordered(request.requestedCategories()).stream()
                    .map(category -> failed(category, "provider ingestion budget exceeded"))
                    .toList();
            return new ProviderReadResult(providerId(), Optional.empty(), reports, diagnostics);
        }
        List<ReadCategoryReport> reports = ordered(request.requestedCategories()).stream()
                .map(category -> report(category, probe, state))
                .toList();

        addUnsupportedDiagnostics(reports, diagnostics);
        addPartialDiagnosticWhenNeeded(reports, diagnostics);
        addDistinct(diagnostics, budget.halfUsedWarnings(providerId(), ProviderIngestionBudget.CURRENT_SESSION));

        String displayName = root.getFileName() == null ? root.toString() : root.getFileName().toString();
        ProjectSpecification project = new ProjectSpecification(
                request.projectId(),
                displayName,
                ProviderProjectRoot.locator(root));

        NormalizedProjectContent content = new NormalizedProjectContent(
                project,
                state.specifications,
                state.requirements,
                state.scenarios,
                state.changes,
                state.requirementDeltas,
                state.constraints,
                state.designDecisions,
                state.tasks,
                List.of(),
                state.evidence,
                diagnostics,
                state.archivesLeftOut,
                state.requirementHistory());

        return new ProviderReadResult(providerId(), Optional.of(content), reports, diagnostics);
    }

    private ReadState readAvailableGroups(
            ProviderReadRequest request,
            EntityIdentityResolver identityResolver,
            ProviderProbeResult probe,
            List<Diagnostic> diagnostics,
            ProviderIngestionBudget.Session budget,
            ProviderIngestionBudget.Session archiveBudget) {
        ReadState state = new ReadState();
        Set<ReadCategory> requested = request.requestedCategories();

        boolean needCurrent = requested.stream().anyMatch(CURRENT_CATEGORIES::contains);
        boolean needChangeMetadata = requested.stream().anyMatch(CHANGE_CATEGORIES::contains);
        boolean needDeltas = requested.contains(ReadCategory.REQUIREMENT_DELTAS);

        if (needCurrent && probe.capabilities().contains(ProviderCapability.READ_CURRENT_SPECIFICATIONS)) {
            try {
                NormalizedProjectContent current = currentReader.read(
                        request.workspaceRoot(), request.projectId(), identityResolver, budget, probe);
                state.specifications.addAll(current.specifications());
                state.requirements.addAll(current.requirements());
                state.scenarios.addAll(current.scenarios());
                state.evidence.addAll(current.evidence());
                state.currentUnclosedCodeFences = (int) current.diagnostics().stream()
                        .filter(diagnostic -> diagnostic.code() == DiagnosticCode.UNCLOSED_CODE_FENCE)
                        .count();
                addDistinct(diagnostics, current.diagnostics());
            } catch (ProviderIngestionLimitException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                OpenSpecSourceAttribution.requireAttributed(exception);
                state.currentFailed = true;
                addDistinct(diagnostics, List.of(invalidSource("current", exception)));
            }
        }

        OpenSpecChangeListing active = (needChangeMetadata || needDeltas)
                && probe.capabilities().contains(ProviderCapability.READ_CHANGES)
                ? OpenSpecWorkspaceListing.activeChangeRoots(request.workspaceRoot(), budget)
                : new OpenSpecChangeListing(List.of(), List.of());
        addRejected(active.refusals(), diagnostics);
        state.refusedActiveChanges = active.refusals().size();
        int rejectedActive = readActiveChanges(active.roots(), request, identityResolver, probe, diagnostics, budget, state);
        state.archiveExcluded = !request.includesArchivedChanges();
        // A workspace without an archive directory has an archive read whole, which holds nothing.
        state.historyRead = !state.archiveExcluded
                && (needChangeMetadata || requested.contains(ReadCategory.ARCHIVES));
        if (state.historyRead && probe.capabilities().contains(ProviderCapability.READ_ARCHIVES)) {
            readArchive(request, identityResolver, probe, diagnostics, archiveBudget, state);
        }
        state.rejectedChanges = state.refusedActiveChanges + rejectedActive + state.rejectedArchives;
        state.changeFailed = state.rejectedChanges > 0 && state.changes.isEmpty();

        if (needDeltas
                && !state.changeFailed
                && probe.capabilities().contains(ProviderCapability.READ_CHANGES)) {
            try {
                OpenSpecRequirementDeltaReader.ReadResult deltas = deltaReader.read(
                        request.workspaceRoot(), identityResolver, budget, probe, active.roots());
                // A delta of a rejected change would reference a change that is not published.
                Set<ChangeId> readChanges = new HashSet<>();
                state.changes.forEach(change -> readChanges.add(change.id()));
                Set<EvidenceId> droppedEvidence = new HashSet<>();
                for (RequirementDelta delta : deltas.requirementDeltas()) {
                    if (readChanges.contains(delta.changeId())) {
                        state.requirementDeltas.add(delta);
                    } else {
                        state.droppedRequirementDeltas++;
                        droppedEvidence.add(delta.provenance().evidenceId());
                        delta.scenarios().forEach(scenario -> droppedEvidence.add(scenario.provenance().evidenceId()));
                    }
                }
                state.skippedRequirementDeltas = deltas.skippedRequirements();
                state.unclosedCodeFences = deltas.unclosedCodeFences();
                deltas.evidence().stream()
                        .filter(item -> !droppedEvidence.contains(item.id()))
                        .forEach(state.evidence::add);
                addDistinct(diagnostics, deltas.diagnostics());
            } catch (ProviderIngestionLimitException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                OpenSpecSourceAttribution.requireAttributed(exception);
                state.deltaFailed = true;
                addDistinct(diagnostics, List.of(invalidSource("requirement-deltas", exception)));
            }
        }

        return state;
    }

    /** Adds what the active changes state, and returns how many of them were rejected. */
    private int readActiveChanges(
            List<OpenSpecChangeRoot> changeRoots,
            ProviderReadRequest request,
            EntityIdentityResolver identityResolver,
            ProviderProbeResult probe,
            List<Diagnostic> diagnostics,
            ProviderIngestionBudget.Session budget,
            ReadState state) {
        if (changeRoots.isEmpty()) {
            return 0;
        }
        OpenSpecChangeMetadataReader.ContainedRead read = changeReader.readContained(
                request.workspaceRoot(), request.projectId(), identityResolver, budget, probe, changeRoots);
        addChanges(read.content(), diagnostics, state);
        addRejected(read.rejectedChanges(), diagnostics);
        return read.rejectedChanges().size();
    }

    private void readArchive(
            ProviderReadRequest request,
            EntityIdentityResolver identityResolver,
            ProviderProbeResult probe,
            List<Diagnostic> diagnostics,
            ProviderIngestionBudget.Session archiveBudget,
            ReadState state) {
        OpenSpecArchiveReader.ArchiveRead read = archiveReader.read(
                request.workspaceRoot(), request.projectId(), identityResolver, archiveBudget, probe);
        read.changes().forEach(change -> addChanges(change, diagnostics, state));
        addRejected(read.rejectedChanges(), diagnostics);
        // A receipt relays the first warnings only: the one that says where the history stops goes before the others.
        read.truncation().ifPresent(truncation -> diagnostics.add(0, truncation));
        addDistinct(diagnostics, read.warnings());
        state.rejectedArchives = read.rejectedChanges().size();
        state.archivesLeftOut = read.leftOut();
        state.writings.addAll(read.writings());
        state.writingsLeftAside = read.writingsLeftAside();
    }

    private void addChanges(NormalizedProjectContent changes, List<Diagnostic> diagnostics, ReadState state) {
        state.changes.addAll(changes.changes());
        state.constraints.addAll(changes.constraints());
        state.designDecisions.addAll(changes.designDecisions());
        state.tasks.addAll(changes.tasks());
        state.evidence.addAll(changes.evidence());
        addDistinct(diagnostics, changes.diagnostics());
    }

    private void addRejected(List<RuntimeException> rejectedChanges, List<Diagnostic> diagnostics) {
        addDistinct(diagnostics, rejectedChanges.stream()
                .map(rejected -> invalidSource("changes", rejected))
                .toList());
    }

    private ReadCategoryReport report(ReadCategory category, ProviderProbeResult probe, ReadState state) {
        return switch (category) {
            case CURRENT_SPECIFICATIONS -> currentReport(
                    category, probe, state, state.specifications.size(), false);
            case REQUIREMENTS -> currentReport(
                    category, probe, state, state.requirements.size(), false);
            case SCENARIOS -> currentReport(
                    category, probe, state, state.scenarios.size(), hasMissingCurrentScenario(state));
            case CHANGES -> changeReport(category, probe, state, state.changes.size());
            case REQUIREMENT_DELTAS -> deltaReport(category, probe, state);
            case CONSTRAINTS -> changeReport(category, probe, state, state.constraints.size());
            case DESIGN_DECISIONS -> changeReport(category, probe, state, state.designDecisions.size());
            case IMPLEMENTATION_TASKS -> changeReport(category, probe, state, state.tasks.size());
            case ACCEPTANCE_CRITERIA -> unsupported(
                    category,
                    "OpenSpec scenarios are not automatically acceptance criteria");
            case EXTERNAL_REFERENCES -> unsupported(
                    category,
                    "OpenSpec external-reference ingestion is not defined in M2-S6");
            case ARCHIVES -> archiveReport(category, state);
        };
    }

    private ReadCategoryReport archiveReport(ReadCategory category, ReadState state) {
        int count = Math.toIntExact(state.changes.stream().filter(change -> change.filing().archived()).count());
        if (state.rejectedArchives == 0 && state.archivesLeftOut > 0) {
            return partialByTheArchiveBudget(category, count);
        }
        if (state.rejectedArchives == 0) {
            return ReadCategoryReport.of(
                    category,
                    count == 0 ? ReadCategoryStatus.ABSENT : ReadCategoryStatus.READ,
                    count);
        }
        return count == 0
                ? failed(category, "every archived change was rejected")
                : new ReadCategoryReport(
                        category,
                        ReadCategoryStatus.PARTIAL,
                        count,
                        List.of(DiagnosticCode.PARTIAL_INGESTION, DiagnosticCode.INVALID_SOURCE),
                        Optional.of("at least one archived change was rejected"));
    }

    /** What a change left out holds is unknown, so even an empty count is PARTIAL, never ABSENT. */
    private static ReadCategoryReport partialByTheArchiveBudget(ReadCategory category, int count) {
        return new ReadCategoryReport(
                category,
                ReadCategoryStatus.PARTIAL,
                count,
                List.of(DiagnosticCode.PARTIAL_INGESTION),
                Optional.of(ARCHIVE_LEFT_OUT));
    }

    private ReadCategoryReport currentReport(
            ReadCategory category,
            ProviderProbeResult probe,
            ReadState state,
            int count,
            boolean partial) {
        if (state.currentFailed) {
            return failed(category, "current specification reader failed");
        }
        if (!probe.capabilities().contains(ProviderCapability.READ_CURRENT_SPECIFICATIONS)) {
            return ReadCategoryReport.of(category, ReadCategoryStatus.ABSENT, 0);
        }
        if (state.currentUnclosedCodeFences > 0) {
            return new ReadCategoryReport(
                    category,
                    ReadCategoryStatus.PARTIAL,
                    count,
                    List.of(DiagnosticCode.PARTIAL_INGESTION, DiagnosticCode.UNCLOSED_CODE_FENCE),
                    Optional.of("at least one specification opens a code fence that is never closed"));
        }
        if (partial) {
            return new ReadCategoryReport(
                    category,
                    ReadCategoryStatus.PARTIAL,
                    count,
                    List.of(DiagnosticCode.PARTIAL_INGESTION),
                    Optional.of("at least one requirement has no normalized scenario"));
        }
        return ReadCategoryReport.of(
                category,
                count == 0 ? ReadCategoryStatus.ABSENT : ReadCategoryStatus.READ,
                count);
    }

    private ReadCategoryReport changeReport(
            ReadCategory category,
            ProviderProbeResult probe,
            ReadState state,
            int count) {
        if (state.changeFailed) {
            return failed(category, "change metadata reader failed");
        }
        if (!probe.capabilities().contains(ProviderCapability.READ_CHANGES)) {
            return ReadCategoryReport.of(category, ReadCategoryStatus.ABSENT, 0);
        }
        if (state.rejectedChanges > 0) {
            // What a rejected change held is unknown, so even an empty count is PARTIAL, never ABSENT.
            return new ReadCategoryReport(
                    category,
                    ReadCategoryStatus.PARTIAL,
                    count,
                    List.of(DiagnosticCode.PARTIAL_INGESTION, DiagnosticCode.INVALID_SOURCE),
                    Optional.of("at least one change was rejected"));
        }
        if (state.archivesLeftOut > 0) {
            return partialByTheArchiveBudget(category, count);
        }
        return new ReadCategoryReport(
                category,
                count == 0 ? ReadCategoryStatus.ABSENT : ReadCategoryStatus.READ,
                count,
                List.of(),
                state.archiveExcluded ? Optional.of(ARCHIVE_EXCLUDED) : Optional.empty());
    }

    private ReadCategoryReport partialDeltaReport(ReadCategory category, int count, ReadState state) {
        List<DiagnosticCode> codes = new ArrayList<>(List.of(DiagnosticCode.PARTIAL_INGESTION));
        List<String> details = new ArrayList<>();
        if (state.droppedRequirementDeltas > 0 || state.refusedActiveChanges > 0) {
            codes.add(DiagnosticCode.INVALID_SOURCE);
        }
        if (state.droppedRequirementDeltas > 0) {
            details.add("at least one delta belongs to a rejected change");
        }
        if (state.refusedActiveChanges > 0) {
            details.add("at least one change directory is a link and was not read");
        }
        if (state.skippedRequirementDeltas > 0) {
            details.add("at least one requirement was not normalized");
        }
        if (state.unclosedCodeFences > 0) {
            codes.add(DiagnosticCode.UNCLOSED_CODE_FENCE);
            details.add("at least one delta file opens a code fence that is never closed");
        }
        return new ReadCategoryReport(
                category,
                ReadCategoryStatus.PARTIAL,
                count,
                codes,
                Optional.of(String.join("; ", details)));
    }

    private ReadCategoryReport deltaReport(
            ReadCategory category,
            ProviderProbeResult probe,
            ReadState state) {
        if (state.changeFailed || state.deltaFailed) {
            return failed(category, "requirement delta reader failed");
        }
        if (!probe.capabilities().contains(ProviderCapability.READ_CHANGES)) {
            return ReadCategoryReport.of(category, ReadCategoryStatus.ABSENT, 0);
        }
        int count = state.requirementDeltas.size();
        if (state.skippedRequirementDeltas > 0 || state.unclosedCodeFences > 0 || state.droppedRequirementDeltas > 0
                || state.refusedActiveChanges > 0) {
            return partialDeltaReport(category, count, state);
        }
        return ReadCategoryReport.of(
                category,
                count == 0 ? ReadCategoryStatus.ABSENT : ReadCategoryStatus.READ,
                count);
    }

    private ReadCategoryReport failed(ReadCategory category, String detail) {
        return new ReadCategoryReport(
                category,
                ReadCategoryStatus.FAILED,
                0,
                List.of(DiagnosticCode.INVALID_SOURCE),
                Optional.of(detail));
    }

    private ReadCategoryReport unsupported(ReadCategory category, String detail) {
        return new ReadCategoryReport(
                category,
                ReadCategoryStatus.UNSUPPORTED,
                0,
                List.of(DiagnosticCode.OPTIONAL_CAPABILITY_UNAVAILABLE),
                Optional.of(detail));
    }

    private boolean hasMissingCurrentScenario(ReadState state) {
        if (state.requirements.isEmpty()) {
            return false;
        }
        Set<Object> scenarioRequirementIds = new HashSet<>();
        for (Scenario scenario : state.scenarios) {
            scenario.requirementId().ifPresent(scenarioRequirementIds::add);
        }
        return state.requirements.stream().anyMatch(requirement -> !scenarioRequirementIds.contains(requirement.id()));
    }

    private void addUnsupportedDiagnostics(List<ReadCategoryReport> reports, List<Diagnostic> diagnostics) {
        for (ReadCategoryReport report : reports) {
            if (report.status() != ReadCategoryStatus.UNSUPPORTED) {
                continue;
            }
            addDistinct(diagnostics, List.of(Diagnostic.warning(
                    DiagnosticCode.OPTIONAL_CAPABILITY_UNAVAILABLE,
                    "Requested read category is unavailable from this provider contract",
                    Map.of(
                            "provider", providerId().value(),
                            "category", report.category().name()))));
        }
    }

    private void addPartialDiagnosticWhenNeeded(List<ReadCategoryReport> reports, List<Diagnostic> diagnostics) {
        // The archive names its own truncation; this warning is for the categories nothing else explains.
        boolean partial = reports.stream().anyMatch(report -> report.status() == ReadCategoryStatus.PARTIAL
                && !report.detail().equals(Optional.of(ARCHIVE_LEFT_OUT)));
        boolean failed = reports.stream().anyMatch(report -> report.status() == ReadCategoryStatus.FAILED);
        boolean read = reports.stream().anyMatch(report -> report.status() == ReadCategoryStatus.READ
                || report.status() == ReadCategoryStatus.PARTIAL);
        if (partial || (failed && read)) {
            addDistinct(diagnostics, List.of(Diagnostic.warning(
                    DiagnosticCode.PARTIAL_INGESTION,
                    "Requested content was only partially normalized",
                    Map.of("provider", providerId().value()))));
        }
    }

    private Diagnostic invalidSource(String group, RuntimeException exception) {
        Optional<String> source = exception instanceof OpenSpecSourceAttribution.AttributedFailure attributed
                ? Optional.of(attributed.source())
                : Optional.empty();
        return new Diagnostic(
                DiagnosticCode.INVALID_SOURCE,
                DiagnosticSeverity.ERROR,
                "OpenSpec content reader failed for group " + group + ": "
                        + ServerLocationDisclosure.relayableText(exception),
                Map.of(
                        "provider", providerId().value(),
                        "group", group,
                        "exception", OpenSpecSourceAttribution.failureType(exception)),
                source);
    }

    private List<ReadCategory> ordered(Set<ReadCategory> categories) {
        List<ReadCategory> result = new ArrayList<>();
        for (ReadCategory category : ReadCategory.values()) {
            if (categories.contains(category)) {
                result.add(category);
            }
        }
        return result;
    }

    private void addDistinct(List<Diagnostic> target, List<Diagnostic> additions) {
        if (additions.isEmpty()) {
            return;
        }
        Set<Diagnostic> present = new HashSet<>(target);
        for (Diagnostic diagnostic : additions) {
            if (present.add(diagnostic)) {
                target.add(diagnostic);
            }
        }
    }

    private static final EnumSet<ReadCategory> CURRENT_CATEGORIES = EnumSet.of(
            ReadCategory.CURRENT_SPECIFICATIONS,
            ReadCategory.REQUIREMENTS,
            ReadCategory.SCENARIOS);

    private static final EnumSet<ReadCategory> CHANGE_CATEGORIES = EnumSet.of(
            ReadCategory.CHANGES,
            ReadCategory.CONSTRAINTS,
            ReadCategory.DESIGN_DECISIONS,
            ReadCategory.IMPLEMENTATION_TASKS);

    private static final class ReadState {
        private final List<Specification> specifications = new ArrayList<>();
        private final List<Requirement> requirements = new ArrayList<>();
        private final List<Scenario> scenarios = new ArrayList<>();
        private final List<ChangeProposal> changes = new ArrayList<>();
        private final List<RequirementDelta> requirementDeltas = new ArrayList<>();
        private final List<Constraint> constraints = new ArrayList<>();
        private final List<DesignDecision> designDecisions = new ArrayList<>();
        private final List<ImplementationTask> tasks = new ArrayList<>();
        private final List<Evidence> evidence = new ArrayList<>();
        private boolean currentFailed;
        private int currentUnclosedCodeFences;
        private boolean changeFailed;
        private boolean deltaFailed;
        private int refusedActiveChanges;
        private int rejectedChanges;
        private int rejectedArchives;
        private boolean archiveExcluded;
        private int archivesLeftOut;
        private int droppedRequirementDeltas;
        private int skippedRequirementDeltas;
        private int unclosedCodeFences;
        private final List<RequirementWriting> writings = new ArrayList<>();
        private boolean historyRead;
        private boolean writingsLeftAside;

        /** What a change left out, rejected or half attributed declares is unknown: the history is then partial. */
        private RequirementHistory requirementHistory() {
            if (!historyRead) {
                return RequirementHistory.none();
            }
            boolean partial = writingsLeftAside || archivesLeftOut > 0 || rejectedArchives > 0;
            return new RequirementHistory(writings, Map.of(OpenSpecSpecificationProvider.ID,
                    partial ? RequirementHistoryCoverage.PARTIAL : RequirementHistoryCoverage.COMPLETE));
        }
    }
}
