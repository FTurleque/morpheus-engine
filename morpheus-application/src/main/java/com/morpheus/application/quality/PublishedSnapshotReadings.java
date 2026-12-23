package com.morpheus.application.quality;

import com.morpheus.application.store.RequirementVersionRecord;
import com.morpheus.application.store.SnapshotBusinessContent;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.snapshot.KnowledgeSnapshotMetadata;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What the quality analyses of one published snapshot share: its business content and its current requirements. Both
 * are whole-snapshot reads, so a report that runs several analyses makes each of them once.
 */
record PublishedSnapshotReadings(
        KnowledgeSnapshotMetadata snapshot,
        SnapshotBusinessContent content,
        List<RequirementVersionRecord> currentRequirements) {

    PublishedSnapshotReadings {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(content, "content");
        currentRequirements = List.copyOf(currentRequirements);
    }

    Set<DomainIdentity> currentRequirementIdentities() {
        return identitiesOf(currentRequirements);
    }

    static Set<DomainIdentity> identitiesOf(List<RequirementVersionRecord> requirements) {
        return requirements.stream()
                .map(record -> record.entityVersion().content().id().value())
                .collect(Collectors.toUnmodifiableSet());
    }
}
