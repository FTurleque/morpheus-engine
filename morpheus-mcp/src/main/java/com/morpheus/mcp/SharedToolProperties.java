package com.morpheus.mcp;

import com.morpheus.domain.change.lifecycle.ChangeAbandonmentReason;
import com.morpheus.domain.change.lifecycle.ChangeLifecycleState;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** The parameters several tool families take, described once. */
final class SharedToolProperties {
    private static final String OFFSET =
            "Number of items to skip, 0 by default; add the limit to it to read the next page while hasMore is true.";

    private SharedToolProperties() {
    }

    static McpToolProperty projectId() {
        return McpToolProperty.nonEmptyText("projectId",
                "MORPHEUS project identifier (UUID), as `morpheus projects list` prints it or get_portfolio_overview "
                        + "returns it for a portfolio member.");
    }

    static McpToolProperty changeId() {
        return McpToolProperty.nonEmptyText("changeId",
                "Change identifier (UUID) returned by list_changes; not the change key or its folder name.");
    }

    static McpToolProperty requirementId() {
        return McpToolProperty.nonEmptyText("requirementId",
                "Requirement identifier (UUID) returned by find_requirements; not the requirement key.");
    }

    static McpToolProperty scopeKind() {
        return McpToolProperty.oneOf("scopeKind",
                "PROJECT when scopeId is a projectId, PORTFOLIO when it is a portfolioId.", List.of("PROJECT", "PORTFOLIO"));
    }

    static McpToolProperty scopeId() {
        return McpToolProperty.nonEmptyText("scopeId",
                "Identifier (UUID) of the project or portfolio that scopeKind names; `morpheus projects list` and "
                        + "`morpheus portfolio list` print them.");
    }

    static McpToolProperty offset() {
        return McpToolProperty.integer("offset", OFFSET, 0);
    }

    static McpToolProperty offset(int maximum) {
        return McpToolProperty.integer("offset", OFFSET, 0, maximum);
    }

    static McpToolProperty limit(int defaultLimit, int maximum) {
        return McpToolProperty.integer("limit",
                "Largest number of items in the page, " + defaultLimit + " by default.", 1, maximum);
    }

    static McpToolProperty portfolioId() {
        return McpToolProperty.nonEmptyText("portfolioId",
                "Portfolio identifier (UUID), as create_portfolio returns it or `morpheus portfolio list` prints it.");
    }

    static McpToolProperty lifecycleState(String name, String description) {
        return McpToolProperty.oneOf(name, description,
                Arrays.stream(ChangeLifecycleState.values()).map(Enum::name).toList());
    }

    static McpToolProperty abandonmentReason(String name, String description) {
        return McpToolProperty.oneOf(name, description,
                Arrays.stream(ChangeAbandonmentReason.values()).map(Enum::name).toList());
    }

    /** The admitted values of a parameter whose schema does not list them, for its description. */
    static String names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.joining(", "));
    }
}
