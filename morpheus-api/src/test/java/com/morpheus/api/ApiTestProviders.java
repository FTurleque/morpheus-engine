package com.morpheus.api;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationContentReader;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationProvider;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** The catalog the launcher hands the servers, rebuilt for tests: OpenSpec before Markdown, as the launcher ranks them. */
public final class ApiTestProviders {
    private ApiTestProviders() {
    }

    /** Makes {@code workspace} a directory the OpenSpec provider supports, without any specification in it. */
    public static Path openSpecWorkspace(Path workspace) throws IOException {
        Files.createDirectories(workspace.resolve("openspec"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n", StandardCharsets.UTF_8);
        return workspace;
    }

    public static PublishableProviderCatalog catalog() {
        return new PublishableProviderCatalog(List.of(
                new PublishableProvider(
                        new OpenSpecSpecificationProvider(),
                        new OpenSpecSpecificationContentReader(),
                        OpenSpecSpecificationProvider.SOURCE_DIRECTORIES,
                        100),
                new PublishableProvider(
                        new StructuredMarkdownSpecificationProvider(),
                        new StructuredMarkdownSpecificationContentReader(),
                        StructuredMarkdownSpecificationProvider.SOURCE_DIRECTORIES,
                        50)));
    }

    /** The OpenSpec provider alone, which hands {@code beforeRead} each workspace it is asked to read, before it reads it. */
    public static PublishableProviderCatalog openSpecCalling(Consumer<Path> beforeRead) {
        SpecificationContentReader openSpec = new OpenSpecSpecificationContentReader();
        SpecificationContentReader observed = new SpecificationContentReader() {
            @Override
            public ProviderId providerId() {
                return openSpec.providerId();
            }

            @Override
            public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver identities) {
                beforeRead.accept(request.workspaceRoot());
                return openSpec.read(request, identities);
            }
        };
        return new PublishableProviderCatalog(List.of(new PublishableProvider(new OpenSpecSpecificationProvider(),
                observed, OpenSpecSpecificationProvider.SOURCE_DIRECTORIES, 0)));
    }
}
