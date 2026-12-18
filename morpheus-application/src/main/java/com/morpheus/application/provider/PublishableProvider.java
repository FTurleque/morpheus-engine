package com.morpheus.application.provider;

import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.domain.provider.ProviderId;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * A provider the launcher packages, with what a publication needs from it: the reader of its content, the directories
 * a synchronization scans, and the priority that settles which provider a workspace is registered with when several
 * support it.
 *
 * <p>An empty list of directories is a provider that states none: its sources are searched in the whole workspace.</p>
 */
public record PublishableProvider(
        SpecificationProvider provider,
        SpecificationContentReader reader,
        List<Path> sourceDirectories,
        int priority) {

    public PublishableProvider {
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(reader, "reader");
        sourceDirectories = List.copyOf(Objects.requireNonNull(sourceDirectories, "sourceDirectories"));
        if (!reader.providerId().equals(provider.id())) {
            throw new IllegalArgumentException("the reader of provider " + reader.providerId()
                    + " cannot publish for provider " + provider.id());
        }
        if (priority < 0) {
            throw new IllegalArgumentException("provider priority must not be negative: " + priority);
        }
    }

    public ProviderId id() {
        return provider.id();
    }
}
