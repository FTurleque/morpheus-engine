package com.morpheus.application.read;

import java.util.Objects;

/**
 * Deterministic fail-closed signal that a bound of the ingestion budget is exceeded. It aborts the complete ingestion
 * attempt, except under the budget of an archive, whose reader leaves out what does not fit and says so.
 */
public final class ProviderIngestionLimitException extends IllegalArgumentException {
    private final String metric;
    private final String amount;
    private final boolean exceededAlone;

    public ProviderIngestionLimitException(String message, String metric, String amount, boolean exceededAlone) {
        super(message);
        this.metric = Objects.requireNonNull(metric, "metric");
        this.amount = Objects.requireNonNull(amount, "amount");
        this.exceededAlone = exceededAlone;
    }

    /** The quantity whose bound is exceeded, such as {@code line count}. */
    public String metric() {
        return metric;
    }

    /** What was counted and its maximum, without the file at which the read stopped. */
    public String amount() {
        return amount;
    }

    /**
     * True when one item, a document or a batch of blocks or entities, exceeds the bound whatever was read before it:
     * {@link #amount()} is then its own. False when only the total of the read does.
     */
    public boolean exceededAlone() {
        return exceededAlone;
    }
}
