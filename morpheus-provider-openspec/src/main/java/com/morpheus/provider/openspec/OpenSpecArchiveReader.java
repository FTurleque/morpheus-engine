package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.application.read.ProviderIngestionLimitException;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.domain.diagnostic.Diagnostic;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.requirement.RequirementWriting;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads the archived changes under a budget session of their own, the most recently archived first, each whole or not
 * at all.
 *
 * <p>Each change gives its metadata and the requirements it declares to have written.</p>
 *
 * <p>A cumulative bound stops the read: the change it stopped at and every older one are left out, for a smaller older
 * change read after it would leave a hole that depends on sizes. A change that exceeds a bound by itself, for one
 * document, its blocks or its entities, is left out alone: no order of reading would admit it. Both are counted and
 * said by a {@code PARTIAL_INGESTION} warning. A change whose files are malformed is rejected, as an active one is, and so
 * is one whose directory is a link; a link the read does not come to is counted with the changes left out.</p>
 */
final class OpenSpecArchiveReader {
    static final String SESSION = "archive";

    private final OpenSpecChangeMetadataReader changeReader;
    private final OpenSpecArchivedRequirementReader requirementReader = new OpenSpecArchivedRequirementReader();
    private final int maxDirectories;

    /** An archive of more than {@code maxDirectories} refuses the read: how many changes it leaves out is unknown. */
    OpenSpecArchiveReader(OpenSpecChangeMetadataReader changeReader, int maxDirectories) {
        this.changeReader = Objects.requireNonNull(changeReader, "changeReader");
        this.maxDirectories = maxDirectories;
    }

    /**
     * What the changes that fit state, the failure of each rejected one, and how many the budget left out.
     * {@code truncation} says that the read stopped before the oldest change; {@code warnings} say everything else.
     */
    record ArchiveRead(
            List<NormalizedProjectContent> changes,
            List<RuntimeException> rejectedChanges,
            int leftOut,
            Optional<Diagnostic> truncation,
            List<Diagnostic> warnings,
            List<RequirementWriting> writings,
            boolean writingsLeftAside) {
        ArchiveRead {
            Objects.requireNonNull(truncation, "truncation");
            changes = List.copyOf(changes);
            rejectedChanges = List.copyOf(rejectedChanges);
            warnings = List.copyOf(warnings);
            writings = List.copyOf(writings);
        }
    }

    ArchiveRead read(
            Path workspaceRoot,
            ProjectSpecificationId projectId,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            ProviderProbeResult probe) {
        OpenSpecWorkspaceListing.ArchiveWindow window =
                OpenSpecWorkspaceListing.archivedChangeRoots(workspaceRoot, budget.remainingFiles(), maxDirectories);
        List<NormalizedProjectContent> changes = new ArrayList<>();
        List<RuntimeException> rejected = new ArrayList<>(window.refusal().stream().toList());
        List<Diagnostic> warnings = new ArrayList<>();
        List<RequirementWriting> writings = new ArrayList<>();
        boolean writingsLeftAside = false;
        ProviderIngestionLimitException reached = directoriesBeyondTheFileBound(window, budget);
        int decided = 0;
        int leftOutAlone = 0;
        for (OpenSpecChangeRoot root : window.mostRecentFirst()) {
            Optional<RuntimeException> linked = OpenSpecDirectoryBoundary.refusal(workspaceRoot, root.directory());
            if (linked.isPresent()) {
                rejected.add(linked.orElseThrow());
            } else {
                try {
                    OpenSpecChangeMetadataReader.ContainedRead read = changeReader.readContained(
                            workspaceRoot, projectId, identityResolver, budget, probe, List.of(root));
                    writingsLeftAside |= addWritings(
                            read, workspaceRoot, root, identityResolver, budget, writings, warnings);
                    changes.add(read.content());
                    rejected.addAll(read.rejectedChanges());
                } catch (ProviderIngestionLimitException limit) {
                    if (!limit.exceededAlone()) {
                        reached = limit;
                        break;
                    }
                    leftOutAlone++;
                    warnings.add(leftOutAlone(root, limit));
                } catch (RuntimeException failure) {
                    rejected.add(OpenSpecSourceAttribution.requireAttributed(failure));
                }
            }
            decided++;
        }
        int beyond = window.directories() - decided;
        Optional<Diagnostic> truncation = truncation(beyond, reached);
        if (truncation.isEmpty()) {
            warnings.addAll(budget.halfUsedWarnings(OpenSpecSpecificationProvider.ID, SESSION));
        }
        return new ArchiveRead(
                changes, rejected, beyond + leftOutAlone, truncation, warnings, writings, writingsLeftAside);
    }

    /** Adds what the change states it wrote; true when a part of it was left aside. */
    private boolean addWritings(
            OpenSpecChangeMetadataReader.ContainedRead read,
            Path workspaceRoot,
            OpenSpecChangeRoot root,
            EntityIdentityResolver identityResolver,
            ProviderIngestionBudget.Session budget,
            List<RequirementWriting> writings,
            List<Diagnostic> warnings) {
        if (read.content().changes().isEmpty()) {
            return false;
        }
        OpenSpecArchivedRequirementReader.Writings written = requirementReader.read(
                workspaceRoot, root, read.content().changes().getFirst().id(), identityResolver, budget);
        writings.addAll(written.writings());
        warnings.addAll(written.leftAside());
        return !written.leftAside().isEmpty();
    }

    private static Optional<Diagnostic> truncation(int beyond, ProviderIngestionLimitException reached) {
        return beyond == 0
                ? Optional.empty()
                : Optional.of(truncated(beyond, Objects.requireNonNull(reached, "reached")));
    }

    /** The bound that leaves out the directories the window does not hold, or null when it holds them all. */
    private static ProviderIngestionLimitException directoriesBeyondTheFileBound(
            OpenSpecWorkspaceListing.ArchiveWindow window, ProviderIngestionBudget.Session budget) {
        try {
            budget.requireAdditionalFiles(window.directories(), OpenSpecWorkspaceListing.ARCHIVE_ROOT);
            return null;
        } catch (ProviderIngestionLimitException limit) {
            return limit;
        }
    }

    private static Diagnostic truncated(int count, ProviderIngestionLimitException reached) {
        return Diagnostic.warning(
                DiagnosticCode.PARTIAL_INGESTION,
                "The archive was read in part, older archived changes left out: " + count + "; the " + reached.metric()
                        + " exceeds the budget of the archive: " + reached.amount(),
                Map.of("provider", OpenSpecSpecificationProvider.ID.value(),
                        "group", SESSION,
                        "category", ReadCategory.ARCHIVES.name()));
    }

    private static Diagnostic leftOutAlone(OpenSpecChangeRoot root, ProviderIngestionLimitException limit) {
        return Diagnostic.warning(
                DiagnosticCode.PARTIAL_INGESTION,
                "An archived change was left out, too large by itself: " + limit.metric() + " " + limit.amount(),
                Map.of("provider", OpenSpecSpecificationProvider.ID.value(),
                        "group", SESSION,
                        "category", ReadCategory.ARCHIVES.name(),
                        "change", root.key()));
    }
}
