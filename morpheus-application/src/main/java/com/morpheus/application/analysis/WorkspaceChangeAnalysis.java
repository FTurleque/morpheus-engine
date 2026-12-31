package com.morpheus.application.analysis;

import com.morpheus.application.identity.EntityIdentityStore;
import com.morpheus.application.identity.ReadOnlyEntityIdentityResolver;
import com.morpheus.application.ingestion.IncompleteProjectReadException;
import com.morpheus.application.ingestion.ProjectContentIngestion;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.store.SnapshotBusinessContentStore;
import com.morpheus.application.store.SpecificationKnowledgeStore;
import com.morpheus.application.store.TraceabilityStore;
import com.morpheus.application.store.VersionedRequirementStore;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.project.ProjectSpecificationId;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * The one analysis of a change proposed in a workspace, whatever surface asks for it: read the workspace through the
 * provider of the project, keep what belongs to the change, and compare it with the ACTIVE snapshot. The archive of the
 * workspace is not asked for: an archived change proposes nothing, so a defect of the archive refuses no analysis.
 *
 * <p>It is a read: it publishes nothing, leaves the synchronization state alone and records no identity.</p>
 */
public final class WorkspaceChangeAnalysis {
    private final SpecificationKnowledgeStore snapshots;
    private final EntityIdentityStore identities;
    private final ChangeAnalysisService analysis;

    public WorkspaceChangeAnalysis(
            SpecificationKnowledgeStore snapshots,
            SnapshotBusinessContentStore content,
            VersionedRequirementStore requirements,
            TraceabilityStore traceability,
            EntityIdentityStore identities) {
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.identities = Objects.requireNonNull(identities, "identities");
        this.analysis = new ChangeAnalysisService(snapshots, content, requirements, traceability);
    }

    /**
     * The impact of {@code changeId}, as {@code workspace} proposes it, on the ACTIVE snapshot of the project; empty,
     * and the workspace unread, when the project has none.
     *
     * @throws IncompleteProjectReadException when the provider could not read a category of the workspace
     */
    public Optional<ChangeAnalysisResult> analyze(
            ProjectSpecificationId projectId,
            PublishableProvider provider,
            Path workspace,
            ChangeId changeId,
            int maxDepth) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(provider, "provider");
        if (snapshots.activeSnapshot(projectId).isEmpty()) {
            return Optional.empty();
        }
        ProposedChangeSet proposal = ProposedChangeSet.from(
                new ProjectContentIngestion(provider.reader())
                        .readWithoutArchivedChanges(
                                workspace, projectId, new ReadOnlyEntityIdentityResolver(identities)),
                changeId);
        return analysis.analyzeActive(proposal, maxDepth);
    }
}
