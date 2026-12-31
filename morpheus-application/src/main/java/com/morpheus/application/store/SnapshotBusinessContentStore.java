package com.morpheus.application.store;

import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.RequirementHistoryCoverage;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.snapshot.KnowledgeSnapshotId;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Technology-neutral persistence port for snapshot-owned non-Requirement business content. */
public interface SnapshotBusinessContentStore {
    void putSnapshotContent(SnapshotBusinessContent content);

    /**
     * Everything the snapshot holds, archived changes included: for a read that asks for them or that designates one
     * change. Every other read starts from {@link #findUnarchivedContent}.
     */
    Optional<SnapshotBusinessContent> findSnapshotContent(KnowledgeSnapshotId snapshotId);

    /**
     * The same content without its archived changes and what they carry, as
     * {@link SnapshotBusinessContent#withoutArchivedChanges} defines it. A store may leave them unread.
     */
    default Optional<SnapshotBusinessContent> findUnarchivedContent(KnowledgeSnapshotId snapshotId) {
        return findSnapshotContent(snapshotId).map(SnapshotBusinessContent::withoutArchivedChanges);
    }

    /**
     * The evidence of the snapshot among {@code evidenceIds}, ordered by identity, whichever change cites it, archived
     * ones included. An identity the snapshot does not hold is left out of the list; the answer is empty for a snapshot
     * without business content. A store may answer without reading the content.
     *
     * @throws KnowledgeStoreException when the store gives the content of another snapshot
     */
    default Optional<List<Evidence>> findEvidence(KnowledgeSnapshotId snapshotId, Set<EvidenceId> evidenceIds) {
        Objects.requireNonNull(evidenceIds, "evidenceIds");
        return findSnapshotContent(snapshotId).map(content -> {
            if (!content.snapshotId().equals(snapshotId)) {
                throw new KnowledgeStoreException(
                        "business-content projection belongs to another snapshot: " + content.snapshotId());
            }
            return content.evidence().stream()
                    .filter(evidence -> evidenceIds.contains(evidence.id()))
                    .toList();
        });
    }

    /**
     * The writings the snapshot holds of one requirement identity, each with its change, ordered by change identity then
     * ordinal; empty for a snapshot without business content. A store may answer without reading the content.
     */
    default List<FiledRequirementWriting> requirementWritings(
            KnowledgeSnapshotId snapshotId, RequirementId requirementId) {
        Objects.requireNonNull(requirementId, "requirementId");
        return findSnapshotContent(snapshotId).map(content -> content.requirementHistory().writings().stream()
                .filter(writing -> writing.requirementId().equals(requirementId))
                .map(writing -> FiledRequirementWriting.of(writing, content.changes().stream()
                        .filter(change -> change.id().equals(writing.changeId()))
                        .findFirst()
                        .orElseThrow()))
                .toList()).orElse(List.of());
    }

    /**
     * How much of the history the provider read when the snapshot was published: empty when it read none, as for a
     * snapshot without business content. A store may answer without reading the content.
     */
    default Optional<RequirementHistoryCoverage> findRequirementHistoryCoverage(
            KnowledgeSnapshotId snapshotId, ProviderId providerId) {
        Objects.requireNonNull(providerId, "providerId");
        return findSnapshotContent(snapshotId)
                .map(content -> content.requirementHistory().coverageByProvider().get(providerId));
    }

    /**
     * How many archived changes the publication of the snapshot left out, zero for a snapshot without business content:
     * the one fact a receipt, a page or a refusal needs, which a store may read without the content.
     */
    default int findArchivedChangesLeftOut(KnowledgeSnapshotId snapshotId) {
        return findSnapshotContent(snapshotId).map(SnapshotBusinessContent::archivedChangesLeftOut).orElse(0);
    }

    /**
     * Where the change stands in the snapshot. A store may answer without reading the content. A snapshot without business
     * content, unknown ones included, is refused, as is a store that cannot be read: neither says that a change is absent.
     */
    default NamedChangeStanding standingOf(KnowledgeSnapshotId snapshotId, ChangeId changeId) {
        SnapshotBusinessContent content = findSnapshotContent(snapshotId)
                .orElseThrow(() -> new KnowledgeStoreException(
                        "published snapshot has no business-content projection: " + snapshotId));
        return NamedChangeStanding.heldBy(content, changeId).orElse(NamedChangeStanding.ABSENT);
    }
}
