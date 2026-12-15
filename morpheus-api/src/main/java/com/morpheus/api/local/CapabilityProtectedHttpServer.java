package com.morpheus.api.local;

import com.sun.net.httpserver.HttpServer;

import java.util.Objects;

/** Delegating HttpServer that capability-protects every context registered on it. */
final class CapabilityProtectedHttpServer extends RequestProtectedHttpServer {
    private final Runnable whenStopped;

    CapabilityProtectedHttpServer(HttpServer delegate, MorpheusInternalCapability capability) {
        this(delegate, capability, () -> { });
    }

    /** {@code whenStopped} runs once the decorated server has stopped: it retires what published the capability. */
    CapabilityProtectedHttpServer(HttpServer delegate, MorpheusInternalCapability capability, Runnable whenStopped) {
        super(delegate, Objects.requireNonNull(capability, "capability")::protect);
        this.whenStopped = Objects.requireNonNull(whenStopped, "whenStopped");
    }

    @Override
    void stopped() {
        whenStopped.run();
    }
}
