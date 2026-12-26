package com.morpheus.application.sync;

import java.util.List;

/**
 * A synchronization refused because its scan could not observe every source: nothing was read nor published.
 *
 * <p>The message names no source, because it may reach a caller outside the machine. A surface says why by the
 * projection that suits its caller: {@link #failures()} for the operator of this machine, {@link #publicFailures()}
 * for anyone else.</p>
 */
public final class IncompleteSourceScanException extends IllegalStateException {
    private final transient SourceInventoryScanResult scan;

    IncompleteSourceScanException(SourceInventoryScanResult scan) {
        super("source scan is incomplete, nothing was published");
        this.scan = scan;
    }

    /** Every failure as the scan reported it, which may hold absolute pathnames. */
    public List<SourceInventoryScanResult.Failure> failures() {
        return scan.failures();
    }

    /** Every failure as it may leave the machine. */
    public List<SourceInventoryScanResult.PublicView> publicFailures() {
        return scan.publicFailures();
    }
}
