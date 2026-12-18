package com.morpheus.application.provider;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.domain.provider.ProviderCapability;
import com.morpheus.domain.provider.ProviderCapabilitySet;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.provider.ProviderProbeResult;
import com.morpheus.domain.provider.ProviderProbeStatus;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A provider whose probe answers a fixed status and capabilities, and records the roots it was asked about. */
public final class FixedPublishableProvider implements SpecificationProvider {
    private final ProviderId id;
    private final ProviderProbeStatus status;
    private final ProviderCapabilitySet capabilities;
    private final List<Path> probedRoots = new ArrayList<>();

    private FixedPublishableProvider(ProviderId id, ProviderProbeStatus status, ProviderCapabilitySet capabilities) {
        this.id = id;
        this.status = status;
        this.capabilities = capabilities;
    }

    public static FixedPublishableProvider supporting(String id) {
        return new FixedPublishableProvider(new ProviderId(id), ProviderProbeStatus.SUPPORTED,
                ProviderCapabilitySet.of(ProviderCapability.READ_CHANGES));
    }

    public static FixedPublishableProvider unsupported(String id) {
        return new FixedPublishableProvider(new ProviderId(id), ProviderProbeStatus.UNSUPPORTED,
                ProviderCapabilitySet.of());
    }

    public static FixedPublishableProvider writer(String id) {
        return new FixedPublishableProvider(new ProviderId(id), ProviderProbeStatus.SUPPORTED,
                ProviderCapabilitySet.of(ProviderCapability.READ_CHANGES, ProviderCapability.WRITE_CHANGE));
    }

    public static FixedPublishableProvider unsupportedWriter(String id) {
        return new FixedPublishableProvider(new ProviderId(id), ProviderProbeStatus.UNSUPPORTED,
                ProviderCapabilitySet.of(ProviderCapability.READ_CHANGES, ProviderCapability.WRITE_CHANGE));
    }

    public List<Path> probedRoots() {
        return probedRoots;
    }

    public PublishableProvider publishedAt(int priority) {
        return new PublishableProvider(this, new NoContentReader(id), List.of(Path.of("sources")), priority);
    }

    @Override public ProviderId id() { return id; }
    @Override public String version() { return "1"; }
    @Override public boolean remote() { return false; }

    @Override
    public ProviderProbeResult probe(Path workspaceRoot) {
        probedRoots.add(workspaceRoot);
        return new ProviderProbeResult(id, "1", status, Optional.empty(), Optional.empty(), Optional.empty(),
                capabilities, false, List.of());
    }

    private record NoContentReader(ProviderId providerId) implements SpecificationContentReader {
        @Override
        public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identityResolver) {
            throw new UnsupportedOperationException();
        }
    }
}
