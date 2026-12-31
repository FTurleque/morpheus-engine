package com.morpheus.provider.openspec;

import java.util.List;

/** The change directories a read may walk, and the attributed refusal of each one a link leads to. */
record OpenSpecChangeListing(List<OpenSpecChangeRoot> roots, List<RuntimeException> refusals) {
    OpenSpecChangeListing {
        roots = List.copyOf(roots);
        refusals = List.copyOf(refusals);
    }

    /** The roots, for a reader that contains no failure: the first refusal is thrown. */
    List<OpenSpecChangeRoot> rootsOrFirstRefusal() {
        if (!refusals.isEmpty()) {
            throw refusals.getFirst();
        }
        return roots;
    }
}
