package com.morpheus.application.query.dsl;

/** Centralized hard limits for M24 query, saved-view and export contracts. */
public final class QueryBudgets {
    public static final int MAX_ENCODED_EXPRESSION_BYTES = 16 * 1024;
    public static final int MAX_AST_NODES = 128;
    public static final int MAX_BOOLEAN_DEPTH = 8;
    public static final int MAX_PREDICATES = 64;
    /** Values of one IN predicate: bounded at parse, validation and decode by this one constant. */
    public static final int MAX_PREDICATE_VALUES = 256;
    public static final int MAX_SORT_FIELDS = 8;
    public static final int MAX_PROJECTION_FIELDS = 32;
    public static final int MAX_PAGE_SIZE = 500;
    public static final int MAX_SOURCE_ROWS = 50_000;
    public static final int MAX_PORTFOLIO_PROJECTS = 1_000;
    public static final int MAX_EXPORT_ROWS = 10_000;
    public static final int MAX_EXPORT_BYTES = 10 * 1024 * 1024;
    public static final int MAX_SAVED_VIEWS_PER_SCOPE = 250;
    public static final int MAX_SAVED_VIEW_NAME = 160;

    private QueryBudgets() {
    }

    public static void requireRoomForSavedView(long savedViewsInScope) {
        if (savedViewsInScope >= MAX_SAVED_VIEWS_PER_SCOPE) {
            throw savedViewBudgetExceeded();
        }
    }

    /** For a storage that enforces the count atomically in its own write and learns of the refusal afterwards. */
    public static IllegalStateException savedViewBudgetExceeded() {
        return new IllegalStateException("saved view budget exceeded for scope: " + MAX_SAVED_VIEWS_PER_SCOPE);
    }
}
