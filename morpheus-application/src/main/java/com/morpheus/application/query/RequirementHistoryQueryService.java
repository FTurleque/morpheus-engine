package com.morpheus.application.query;

import com.morpheus.application.query.RequirementHistoryResult.Entry;
import com.morpheus.application.query.RequirementHistoryResult.Origin;
import com.morpheus.application.query.RequirementHistoryResult.UnknownOriginReason;
import com.morpheus.application.store.FiledRequirementWriting;
import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.requirement.RequirementWritingKind;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The declared writings of a current requirement of the ACTIVE snapshot, followed back through its renamings (ADR-0195).
 *
 * <p>Two writings are ordered with certainty only by the dates of their changes. A former title is another requirement
 * identity, which a later change may give to another requirement: of its writings, those that certainly follow the
 * renaming are not of this history. A writing of the renaming change itself follows it only when it adds the former
 * title again.</p>
 */
public final class RequirementHistoryQueryService {
    /** How many former identities one history follows; the next one makes the origin unknown. */
    private static final int MAX_RENAMINGS = 20;

    private static final Comparator<FiledRequirementWriting> OLDEST_FIRST = Comparator
            .comparing((FiledRequirementWriting filed) -> filed.archivedOn().orElse(LocalDate.MAX))
            .thenComparing(filed -> filed.changeKey().orElse(filed.writing().changeId().toString()))
            .thenComparing(filed -> filed.writing().changeId().toString())
            .thenComparingInt(filed -> filed.writing().ordinal());

    private final SpecificationKnowledgeStore snapshotStore;
    private final VersionedRequirementStore requirementStore;
    private final SnapshotBusinessContentStore contentStore;

    public RequirementHistoryQueryService(
            SpecificationKnowledgeStore snapshotStore,
            VersionedRequirementStore requirementStore,
            SnapshotBusinessContentStore contentStore) {
        this.snapshotStore = Objects.requireNonNull(snapshotStore, "snapshotStore");
        this.requirementStore = Objects.requireNonNull(requirementStore, "requirementStore");
        this.contentStore = Objects.requireNonNull(contentStore, "contentStore");
    }

    /** Empty when the ACTIVE snapshot does not hold the requirement as a current one: its history is not asked then. */
    public Optional<RequirementHistoryResult> active(
            ProjectSpecificationId projectId, RequirementId requirementId, PageRequest pageRequest) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(requirementId, "requirementId");
        Objects.requireNonNull(pageRequest, "pageRequest");
        Optional<KnowledgeSnapshotMetadata> snapshot = snapshotStore.activeSnapshot(projectId);
        if (snapshot.isEmpty()) {
            return Optional.empty();
        }
        KnowledgeSnapshotId snapshotId = snapshot.orElseThrow().id();
        return requirementStore.currentRequirement(snapshotId, requirementId.value())
                .map(RequirementVersionRecord::entityVersion)
                .map(version -> history(snapshotId, version.content(), pageRequest));
    }

    private RequirementHistoryResult history(
            KnowledgeSnapshotId snapshotId, Requirement requirement, PageRequest pageRequest) {
        Walk walk = walk(snapshotId, requirement.id());
        List<FiledRequirementWriting> writings = walk.writings();
        Origin origin = origin(
                contentStore.findRequirementHistoryCoverage(snapshotId, requirement.provenance().providerId()),
                walk.depthReached(),
                writings);
        int from = Math.min(pageRequest.offset(), writings.size());
        int to = Math.min(from + pageRequest.limit(), writings.size());
        Map<LocalDate, Set<ChangeId>> changesByDate = new HashMap<>();
        writings.forEach(filed -> filed.archivedOn().ifPresent(date -> changesByDate
                .computeIfAbsent(date, ignored -> new HashSet<>())
                .add(filed.writing().changeId())));
        List<Entry> items = writings.subList(from, to).stream()
                .map(filed -> new Entry(filed, filed.archivedOn()
                        .map(date -> changesByDate.get(date).size() == 1)
                        .orElse(false)))
                .toList();
        return new RequirementHistoryResult(
                snapshotId,
                requirement.id(),
                requirement.title(),
                origin,
                contentStore.findArchivedChangesLeftOut(snapshotId),
                pageRequest,
                writings.size(),
                to < writings.size(),
                items);
    }

    /** The writings of the history, oldest first, and whether a former identity was left unread. */
    private record Walk(List<FiledRequirementWriting> writings, boolean depthReached) {
    }

    /**
     * A former identity reached by several renamings keeps every writing one of them does not certainly precede, so the
     * history does not depend on the order in which the renamings are met. Each writing enters the history once, which
     * ends the walk of renamings that loop.
     */
    private Walk walk(KnowledgeSnapshotId snapshotId, RequirementId requirementId) {
        Map<List<Object>, FiledRequirementWriting> history = new LinkedHashMap<>();
        Map<RequirementId, List<FiledRequirementWriting>> read = new HashMap<>();
        read.put(requirementId, contentStore.requirementWritings(snapshotId, requirementId));
        Deque<FiledRequirementWriting> renamings = new ArrayDeque<>();
        keep(read.get(requirementId), history, renamings);
        boolean depthReached = false;
        while (!renamings.isEmpty()) {
            FiledRequirementWriting renaming = renamings.remove();
            RequirementId former = renaming.writing().previousRequirementId().orElseThrow();
            if (!read.containsKey(former)) {
                if (read.size() > MAX_RENAMINGS) {
                    depthReached = true;
                    continue;
                }
                read.put(former, contentStore.requirementWritings(snapshotId, former));
            }
            keep(read.get(former).stream()
                    .filter(earlier -> !certainlyAfter(earlier, renaming))
                    .toList(), history, renamings);
        }
        return new Walk(history.values().stream().sorted(OLDEST_FIRST).toList(), depthReached);
    }

    /** Adds what the history does not hold yet, and queues the renamings among it, the latest first. */
    private static void keep(
            List<FiledRequirementWriting> found,
            Map<List<Object>, FiledRequirementWriting> history,
            Deque<FiledRequirementWriting> renamings) {
        found.stream().sorted(OLDEST_FIRST.reversed()).forEach(filed -> {
            boolean added = history.putIfAbsent(
                    List.of(filed.writing().changeId(), filed.writing().ordinal()), filed) == null;
            if (added && filed.writing().previousRequirementId().isPresent()) {
                renamings.add(filed);
            }
        });
    }

    private static boolean certainlyAfter(FiledRequirementWriting writing, FiledRequirementWriting renaming) {
        if (writing.writing().changeId().equals(renaming.writing().changeId())) {
            return writing.writing().kind() == RequirementWritingKind.ADDED;
        }
        return datedAfter(writing, renaming);
    }

    private static boolean datedAfter(FiledRequirementWriting writing, FiledRequirementWriting other) {
        return writing.archivedOn().isPresent() && other.archivedOn().isPresent()
                && writing.archivedOn().orElseThrow().isAfter(other.archivedOn().orElseThrow());
    }

    private static Origin origin(
            Optional<RequirementHistoryCoverage> coverage,
            boolean depthReached,
            List<FiledRequirementWriting> writings) {
        if (coverage.isEmpty()) {
            return unknown(UnknownOriginReason.HISTORY_NOT_READ);
        }
        if (coverage.orElseThrow() == RequirementHistoryCoverage.PARTIAL) {
            return unknown(UnknownOriginReason.HISTORY_PARTIALLY_READ);
        }
        if (depthReached) {
            return unknown(UnknownOriginReason.RENAMING_DEPTH_REACHED);
        }
        if (writings.isEmpty()) {
            return unknown(UnknownOriginReason.NO_WRITING_FOUND);
        }
        List<FiledRequirementWriting> additions = writings.stream()
                .filter(filed -> filed.writing().kind() == RequirementWritingKind.ADDED)
                .toList();
        if (additions.size() != 1) {
            return unknown(additions.isEmpty()
                    ? UnknownOriginReason.ADDITION_NOT_FOUND
                    : UnknownOriginReason.SEVERAL_ADDITIONS);
        }
        FiledRequirementWriting addition = additions.getFirst();
        boolean first = writings.stream()
                .filter(other -> !other.writing().changeId().equals(addition.writing().changeId()))
                .allMatch(other -> datedAfter(other, addition));
        return first
                ? new Origin(Optional.of(addition), Optional.empty())
                : unknown(UnknownOriginReason.ADDITION_NOT_FIRST);
    }

    private static Origin unknown(UnknownOriginReason reason) {
        return new Origin(Optional.empty(), Optional.of(reason));
    }
}
