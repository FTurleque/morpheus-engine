package com.morpheus.mcp;

/** The parameters several tool families take, described once. */
final class SharedToolProperties {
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

    static McpToolProperty offset(int maximum) {
        return McpToolProperty.integer("offset",
                "Number of items to skip, 0 by default; add the limit to it to read the next page while hasMore is true.",
                0, maximum);
    }

    static McpToolProperty limit(int defaultLimit, int maximum) {
        return McpToolProperty.integer("limit",
                "Largest number of items in the page, " + defaultLimit + " by default.", 1, maximum);
    }

    static McpToolProperty portfolioId() {
        return McpToolProperty.nonEmptyText("portfolioId",
                "Portfolio identifier (UUID), as create_portfolio returns it or `morpheus portfolio list` prints it.");
    }
}
