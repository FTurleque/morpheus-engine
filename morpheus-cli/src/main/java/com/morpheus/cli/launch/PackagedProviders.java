package com.morpheus.cli.launch;

import com.morpheus.application.provider.PublishableProvider;
import com.morpheus.application.provider.PublishableProviderCatalog;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationContentReader;
import com.morpheus.provider.markdown.StructuredMarkdownSpecificationProvider;
import com.morpheus.provider.openspec.OpenSpecSpecificationContentReader;
import com.morpheus.provider.openspec.OpenSpecSpecificationProvider;

import java.util.List;

/**
 * The providers this launcher packages, and the priority that settles which one a workspace is registered with when
 * several support it: the one place the process names a provider for the commands and the servers to read through.
 */
public final class PackagedProviders {
    static final int OPENSPEC_PRIORITY = 100;
    static final int STRUCTURED_MARKDOWN_PRIORITY = 50;

    private PackagedProviders() {
    }

    public static PublishableProviderCatalog catalog() {
        return new PublishableProviderCatalog(List.of(
                new PublishableProvider(
                        new OpenSpecSpecificationProvider(),
                        new OpenSpecSpecificationContentReader(),
                        OpenSpecSpecificationProvider.SOURCE_DIRECTORIES,
                        OPENSPEC_PRIORITY),
                new PublishableProvider(
                        new StructuredMarkdownSpecificationProvider(),
                        new StructuredMarkdownSpecificationContentReader(),
                        StructuredMarkdownSpecificationProvider.SOURCE_DIRECTORIES,
                        STRUCTURED_MARKDOWN_PRIORITY)));
    }
}
