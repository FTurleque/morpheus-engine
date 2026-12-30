package com.morpheus.application.policy;

import com.morpheus.application.store.InMemorySnapshotStores;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.application.store.RegisteredProjects;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;

/** The registered projects are the given ones, whatever they published. */
final class RegisteredProjectsOf {
    private RegisteredProjectsOf() {
    }

    static RegisteredProjects these(ProjectSpecificationId... projectIds) {
        InMemorySnapshotStores stores = new InMemorySnapshotStores();
        for (ProjectSpecificationId projectId : projectIds) {
            stores.putProject(new ProjectStoreEntry(
                    projectId, SourceLocator.file("workspace-" + projectId), new ProviderId("openspec")));
        }
        return new RegisteredProjects(stores);
    }
}
