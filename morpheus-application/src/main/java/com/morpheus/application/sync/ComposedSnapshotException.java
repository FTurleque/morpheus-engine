package com.morpheus.application.sync;

import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * A plain synchronization refused because the ACTIVE snapshot holds the content of a provider that is not the one of
 * the project: publishing the project provider alone would remove it.
 *
 * <p>The message names the providers and the command that refreshes a composition. It names no location and no option
 * that replaces a composition, because it also reaches callers that have none; the surface that offers one adds it.</p>
 */
public final class ComposedSnapshotException extends IllegalStateException {
    private final transient ProviderId projectProvider;

    ComposedSnapshotException(ProjectSpecificationId projectId, ProviderId projectProvider, List<ProviderId> others) {
        super("the ACTIVE snapshot of the project is a composition that holds the content of "
                + names(Objects.requireNonNull(others, "others")) + ", which a synchronization through "
                + Objects.requireNonNull(projectProvider, "projectProvider").value()
                + " alone would remove: refused, and retrying gives the same refusal. Its user refreshes this project "
                + "from the command line, on the machine that holds the MORPHEUS database: "
                + "morpheus composition sync --project "
                + Objects.requireNonNull(projectId, "projectId"));
        this.projectProvider = projectProvider;
    }

    /** The provider of the project, the only one a plain synchronization reads. */
    public ProviderId projectProvider() {
        return projectProvider;
    }

    private static String names(List<ProviderId> providers) {
        return providers.stream().map(ProviderId::value).collect(Collectors.joining(", "));
    }
}
