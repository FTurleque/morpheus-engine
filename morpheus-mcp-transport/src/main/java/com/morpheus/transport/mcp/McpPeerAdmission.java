package com.morpheus.transport.mcp;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The sessions one external peer may have open at once in this process. A session is a process of the peer and a
 * verified copy of its JAR, so the bound is what keeps a burst of readers from holding every worker of the server for
 * the whole deadline of the peer. An opening beyond the bound does not wait: it fails at once, in the peer's own
 * exception type, before anything is copied or launched.
 *
 * <p>One admission is shared by every request of the process that opens the same peer, whichever transport carried it.
 * Each peer has its own: a slow peer must not deprive the other.</p>
 */
public final class McpPeerAdmission {
    /** The sessions MORPHEUS keeps open at once towards one peer. */
    public static final int SESSIONS_PER_PEER = 2;

    private final int capacity;
    private final Semaphore places;

    public McpPeerAdmission(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("a peer admits at least one session");
        this.capacity = capacity;
        this.places = new Semaphore(capacity);
    }

    /**
     * A place for one session, to be handed to {@link McpPeerSession#open} or closed by whoever fails before it opens.
     * Refused at once, in the peer's exception type, when every place is taken.
     */
    public Permit admit(McpPeerSession.Peer peer) {
        if (!places.tryAcquire()) {
            throw peer.saturated(capacity);
        }
        return new Permit(places);
    }

    /** The places taken now. */
    public int openSessions() {
        return capacity - places.availablePermits();
    }

    /** One place, returned once whatever the number of times it is closed. */
    public static final class Permit implements AutoCloseable {
        private final Semaphore places;
        private final AtomicBoolean returned = new AtomicBoolean();

        private Permit(Semaphore places) {
            this.places = places;
        }

        @Override
        public void close() {
            if (returned.compareAndSet(false, true)) {
                places.release();
            }
        }
    }
}
