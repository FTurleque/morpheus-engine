package com.morpheus.provider.openspec;

import com.morpheus.application.foundation.StableKey;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderCapability;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.provider.ProviderProbeStatus;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.morpheus.provider.openspec.OpenSpecSourceText.UPSTREAM_WHITESPACE;

/** Normalizes OpenSpec proposal/design/task metadata without applying M3 temporal semantics. */
public final class OpenSpecChangeMetadataReader {
    static final Pattern PROPOSAL_TITLE = Pattern.compile("^#" + UPSTREAM_WHITESPACE + "+Proposal:(.+)$");
    static final Pattern DECISION_HEADING = Pattern.compile("^###" + UPSTREAM_WHITESPACE + "(.+)$");
    static final Pattern TASK = Pattern.compile("^-\\s+\\[([ xX])\\]\\s(.+)$");

    private final OpenSpecSpecificationProvider provider;

    public OpenSpecChangeMetadataReader() {
        this(new OpenSpecSpecificationProvider());
    }

    OpenSpecChangeMetadataReader(OpenSpecSpecificationProvider provider) {
        this.provider = Objects.requireNonNull(provider, "provider");
    }

    public NormalizedProjectContent read(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identityResolver) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        ProviderIngestionBudget.Session budget = OpenSpecIngestionBudgets.open(root);
        return read(root, projectId, identityResolver, budget);
    }

    NormalizedProjectContent read(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget) {
        return read(workspaceRoot, projectId, identityResolver, budget, failure -> {
            throw failure;
        });
    }

    /**
     * Reads every change it can and returns, beside them, the attributed failure of each change it rejected.
     *
     * <p>A rejected change contributes nothing, not even the part read before its failure. Any other failure
     * still aborts the whole read: it is not a fault of one change's files.</p>
     */
    ContainedRead readContained(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            ProviderProbeResult probe,
            List<OpenSpecChangeRoot> changeRoots) {
        List<RuntimeException> rejected = new ArrayList<>();
        NormalizedProjectContent content = normalize(
                workspaceRoot, projectId, identityResolver, budget, probe, changeRoots, rejected::add);
        return new ContainedRead(content, rejected);
    }

    record ContainedRead(NormalizedProjectContent content, List<RuntimeException> rejectedChanges) {
        ContainedRead {
            Objects.requireNonNull(content, "content");
            rejectedChanges = List.copyOf(rejectedChanges);
        }
    }

    private NormalizedProjectContent read(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            Consumer<RuntimeException> rejectChange) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(identityResolver, "identityResolver");
        Objects.requireNonNull(budget, "budget");

        var probe = provider.probe(root, budget);
        if (probe.status() != ProviderProbeStatus.SUPPORTED) {
            throw new IllegalArgumentException("OpenSpec workspace is not supported: " + root);
        }
        if (!probe.capabilities().contains(ProviderCapability.READ_CHANGES)) {
            throw new IllegalArgumentException("OpenSpec workspace has no readable changes: " + root);
        }
        return normalize(
                root, projectId, identityResolver, budget, probe,
                OpenSpecWorkspaceListing.activeChangeRoots(root, budget).rootsOrFirstRefusal(), rejectChange);
    }

    /** Normalizes the given change roots of a workspace whose probe and enumeration the caller has already charged. */
    private NormalizedProjectContent normalize(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            ProviderProbeResult probe,
            List<OpenSpecChangeRoot> changeRoots,
            Consumer<RuntimeException> rejectChange) {
        Path root = Objects.requireNonNull(workspaceRoot, "workspaceRoot").toAbsolutePath().normalize();
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(identityResolver, "identityResolver");
        Objects.requireNonNull(budget, "budget");
        Objects.requireNonNull(probe, "probe");

        List<ChangeProposal> changes = new ArrayList<>();
        List<Constraint> constraints = new ArrayList<>();
        List<DesignDecision> decisions = new ArrayList<>();
        List<ImplementationTask> tasks = new ArrayList<>();
        List<Evidence> evidence = new ArrayList<>();

        for (OpenSpecChangeRoot changeRoot : changeRoots) {
            List<ChangeProposal> changeProposals = new ArrayList<>();
            List<Constraint> changeConstraints = new ArrayList<>();
            List<DesignDecision> changeDecisions = new ArrayList<>();
            List<ImplementationTask> changeTasks = new ArrayList<>();
            List<Evidence> changeEvidence = new ArrayList<>();
            try {
                OpenSpecSourceAttribution.attribute(root, changeRoot.directory().resolve("proposal.md"), () -> normalizeChange(
                        root, changeRoot, projectId, identityResolver,
                        changeProposals, changeConstraints, changeDecisions, changeTasks, changeEvidence, budget));
            } catch (ProviderIngestionLimitException limit) {
                throw limit;
            } catch (IllegalArgumentException | IllegalStateException | UncheckedIOException failure) {
                if (!(failure instanceof OpenSpecSourceAttribution.AttributedFailure)) {
                    throw failure;
                }
                rejectChange.accept(failure);
                continue;
            }
            changes.addAll(changeProposals);
            constraints.addAll(changeConstraints);
            decisions.addAll(changeDecisions);
            tasks.addAll(changeTasks);
            evidence.addAll(changeEvidence);
        }

        budget.addBlocks(changes.size() + constraints.size() + decisions.size() + tasks.size(), "openspec/changes");
        budget.addEntities(
                changes.size() + constraints.size() + decisions.size() + tasks.size() + evidence.size(),
                "openspec/changes");

        String displayName = root.getFileName() == null ? root.toString() : root.getFileName().toString();
        ProjectSpecification project = new ProjectSpecification(projectId, displayName, ProviderProjectRoot.locator(root));
        return NormalizedProjectContent.withoutAcceptanceCriteria(
                project,
                List.of(),
                List.of(),
                List.of(),
                changes,
                List.of(),
                constraints,
                decisions,
                tasks,
                evidence,
                probe.diagnostics());
    }

    private void normalizeChange(
            Path workspaceRoot,
            OpenSpecChangeRoot change,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identities,
            List<ChangeProposal> changes,
            List<Constraint> constraints,
            List<DesignDecision> decisions,
            List<ImplementationTask> tasks,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        Path changeRoot = change.directory();
        String changeKey = change.key();
        String identityKey = change.identityKey();
        Path proposalFile = changeRoot.resolve("proposal.md");
        if (!OpenSpecDirectoryBoundary.holdsDocument(workspaceRoot, proposalFile)) {
            throw new IllegalArgumentException("OpenSpec change has no proposal.md: " + changeKey);
        }

        List<String> proposalLines = OpenSpecSourceText.readAllLines(workspaceRoot, proposalFile, budget);
        SourceLocator proposalSource = locator(workspaceRoot, proposalFile);
        String changeExternalId = "change:" + identityKey;
        // Two proposal dialects (ADR-0028; docs/developer/OPENSPEC_PROVIDER.md): the original `# Proposal: <title>` and
        // `## Intent`, and the OpenSpec CLI templates, whose `# Proposal` has no title and whose motivation is `## Why`.
        String title = proposalTitle(proposalLines).orElse(changeKey);
        String intent = sectionBody(proposalLines, "Intent")
                .or(() -> sectionBody(proposalLines, "Why"))
                .orElseThrow(() -> new IllegalArgumentException("OpenSpec change has no Intent or Why: " + changeKey));
        List<String> scope = bulletSection(proposalLines, "Scope");
        List<String> outOfScope = bulletSection(proposalLines, "Out of scope");
        List<String> risks = bulletSection(proposalLines, "Risks");

        Evidence changeEvidence = OpenSpecEvidence.evidence(
                identities, changeExternalId, proposalSource, proposalLines, 1, proposalLines.size(), budget);
        evidence.add(changeEvidence);
        ChangeId changeId = new ChangeId(identities.resolve(
                OpenSpecSpecificationProvider.ID, "change", changeExternalId));
        changes.add(new ChangeProposal(
                changeId,
                projectId,
                Optional.of(changeKey),
                title,
                intent,
                scope,
                outOfScope,
                risks,
                change.filing(),
                OpenSpecEvidence.provenance(changeExternalId, proposalSource, changeEvidence.id())));

        normalizeConstraints(identityKey, changeId, proposalLines, proposalSource, identities, constraints, evidence, budget);
        OpenSpecSourceAttribution.attribute(workspaceRoot, changeRoot.resolve("design.md"), () -> normalizeDecisions(
                workspaceRoot, changeRoot, identityKey, changeId, identities, decisions, evidence, budget));
        OpenSpecSourceAttribution.attribute(workspaceRoot, changeRoot.resolve("tasks.md"), () -> normalizeTasks(
                workspaceRoot, change, changeId, identities, tasks, evidence, budget));
    }

    private void normalizeConstraints(
            String identityKey,
            ChangeId changeId,
            List<String> lines,
            SourceLocator source,
            EntityIdentityResolver identities,
            List<Constraint> constraints,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        List<LineItem> items = bulletSectionItems(lines, "Constraints");
        for (int index = 0; index < items.size(); index++) {
            LineItem item = items.get(index);
            String externalId = "constraint:" + identityKey + ":" + (index + 1);
            Evidence itemEvidence = OpenSpecEvidence.evidence(
                    identities, externalId, source, lines, item.lineNumber(), item.lineNumber(), budget);
            evidence.add(itemEvidence);
            constraints.add(Constraint.withUnknownSemantics(
                    new ConstraintId(identities.resolve(OpenSpecSpecificationProvider.ID, "constraint", externalId)),
                    changeId,
                    item.text(),
                    OpenSpecEvidence.provenance(externalId, source, itemEvidence.id())));
        }
    }

    private void normalizeDecisions(
            Path workspaceRoot,
            Path changeRoot,
            String identityKey,
            ChangeId changeId,
            EntityIdentityResolver identities,
            List<DesignDecision> decisions,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        Path designFile = changeRoot.resolve("design.md");
        if (!OpenSpecDirectoryBoundary.holdsDocument(workspaceRoot, designFile)) {
            return;
        }
        List<String> lines = OpenSpecSourceText.readAllLines(workspaceRoot, designFile, budget);
        SourceLocator source = locator(workspaceRoot, designFile);
        OpenSpecCodeFences fences = OpenSpecCodeFences.of(lines);
        List<Integer> headings = headingIndexes(lines, fences, DECISION_HEADING);
        for (int index = 0; index < headings.size(); index++) {
            int start = headings.get(index);
            int end = index + 1 < headings.size()
                    ? headings.get(index + 1)
                    : nextLevelTwoHeadingOutsideFences(lines, fences, start + 1);
            Matcher matcher = DECISION_HEADING.matcher(lines.get(start));
            if (!matcher.matches()) {
                throw new IllegalStateException("design decision heading mismatch");
            }
            String title = OpenSpecSourceText.strip(matcher.group(1));
            String decision = OpenSpecSourceText.joinContent(lines, start + 1, end);
            if (decision.isBlank()) {
                throw new IllegalArgumentException("OpenSpec design decision has no body: " + title);
            }
            String externalId = "design-decision:" + identityKey + ":" + StableKey.fromTitle(title);
            Evidence itemEvidence = OpenSpecEvidence.evidence(identities, externalId, source, lines, start + 1, end, budget);
            evidence.add(itemEvidence);
            decisions.add(new DesignDecision(
                    new DesignDecisionId(identities.resolve(OpenSpecSpecificationProvider.ID, "design-decision", externalId)),
                    changeId,
                    title,
                    decision,
                    OpenSpecEvidence.provenance(externalId, source, itemEvidence.id())));
        }
    }

    private void normalizeTasks(
            Path workspaceRoot,
            OpenSpecChangeRoot change,
            ChangeId changeId,
            EntityIdentityResolver identities,
            List<ImplementationTask> tasks,
            List<Evidence> evidence,
            ProviderIngestionBudget.Session budget) {
        Path tasksFile = change.directory().resolve("tasks.md");
        if (!OpenSpecDirectoryBoundary.holdsDocument(workspaceRoot, tasksFile)) {
            return;
        }
        List<String> lines = OpenSpecSourceText.readAllLines(workspaceRoot, tasksFile, budget);
        SourceLocator source = locator(workspaceRoot, tasksFile);
        int ordinal = 0;
        for (int index = 0; index < lines.size(); index++) {
            Matcher matcher = TASK.matcher(lines.get(index));
            if (!matcher.matches()) {
                continue;
            }
            ordinal++;
            String externalId = "task:" + change.identityKey() + ":" + ordinal;
            Evidence itemEvidence = OpenSpecEvidence.evidence(identities, externalId, source, lines, index + 1, index + 1, budget);
            evidence.add(itemEvidence);
            tasks.add(new ImplementationTask(
                    new TaskId(identities.resolve(OpenSpecSpecificationProvider.ID, "task", externalId)),
                    changeId,
                    Optional.of(change.key() + "/task-" + ordinal),
                    matcher.group(2).trim(),
                    !matcher.group(1).isBlank(),
                    OpenSpecEvidence.provenance(externalId, source, itemEvidence.id())));
        }
    }

    private Optional<String> proposalTitle(List<String> lines) {
        return lines.stream()
                .map(PROPOSAL_TITLE::matcher)
                .filter(Matcher::matches)
                .map(matcher -> OpenSpecSourceText.strip(matcher.group(1)))
                .findFirst();
    }

    private Optional<String> sectionBody(List<String> lines, String title) {
        int start = sectionStart(lines, title);
        if (start < 0) {
            return Optional.empty();
        }
        int end = nextLevelTwoHeading(lines, start + 1);
        String body = OpenSpecSourceText.joinContent(lines, start + 1, end);
        return body.isBlank() ? Optional.empty() : Optional.of(body);
    }

    private List<String> bulletSection(List<String> lines, String title) {
        return bulletSectionItems(lines, title).stream().map(LineItem::text).toList();
    }

    private List<LineItem> bulletSectionItems(List<String> lines, String title) {
        int start = sectionStart(lines, title);
        if (start < 0) {
            return List.of();
        }
        int end = nextLevelTwoHeading(lines, start + 1);
        List<LineItem> items = new ArrayList<>();
        for (int index = start + 1; index < end; index++) {
            String line = lines.get(index).trim();
            if (line.startsWith("- ")) {
                items.add(new LineItem(index + 1, line.substring(2).trim()));
            }
        }
        return List.copyOf(items);
    }

    private int sectionStart(List<String> lines, String title) {
        for (int index = 0; index < lines.size(); index++) {
            if (OpenSpecSourceText.isSectionNamed(lines.get(index), title)) {
                return index;
            }
        }
        return -1;
    }

    private int nextLevelTwoHeading(List<String> lines, int from) {
        for (int index = from; index < lines.size(); index++) {
            if (OpenSpecSourceText.isSectionHeading(lines.get(index))) {
                return index;
            }
        }
        return lines.size();
    }

    private int nextLevelTwoHeadingOutsideFences(List<String> lines, OpenSpecCodeFences fences, int from) {
        for (int index = from; index < lines.size(); index++) {
            if (!fences.isFenced(index) && OpenSpecSourceText.isSectionHeading(lines.get(index))) {
                return index;
            }
        }
        return lines.size();
    }

    /** The headings that match outside a fenced code block, as the current specification and delta readers read them. */
    private List<Integer> headingIndexes(List<String> lines, OpenSpecCodeFences fences, Pattern pattern) {
        List<Integer> indexes = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            if (!fences.isFenced(index) && pattern.matcher(lines.get(index)).matches()) {
                indexes.add(index);
            }
        }
        return indexes;
    }

    private SourceLocator locator(Path workspaceRoot, Path source) {
        return SourceLocator.file(workspaceRoot.relativize(source).toString());
    }

    private record LineItem(int lineNumber, String text) {
    }
}
