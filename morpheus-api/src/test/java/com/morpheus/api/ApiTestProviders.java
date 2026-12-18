package com.morpheus.api;

import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationContentReader;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationProvider;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
}
