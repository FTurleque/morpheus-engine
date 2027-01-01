package com.morpheus.application.provider;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ProviderReadResult;
import com.morpheus.application.read.SpecificationContentReader;
import com.morpheus.application.store.ProjectStoreEntry;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PublishableProviderCatalogTest {
    private static final Path WORKSPACE = Path.of("workspace");

    @Test
    void theProvidersAreListedInTheOrderOfTheirIdentifiersWhateverTheOrderTheyWereGiven() {
        PublishableProviderCatalog catalog = new PublishableProviderCatalog(List.of(
                FixedPublishableProvider.supporting("zeta").publishedAt(1),
                FixedPublishableProvider.supporting("alpha").publishedAt(2)));

        assertEquals(
                List.of(new ProviderId("alpha"), new ProviderId("zeta")),
                catalog.providers().stream().map(PublishableProvider::id).toList());
    }

    @Test
    void twoProvidersWithTheSameIdentifierAreRefused() {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new PublishableProviderCatalog(List.of(
                        FixedPublishableProvider.supporting("same").publishedAt(1),
                        FixedPublishableProvider.supporting("same").publishedAt(2))));

        assertTrue(refused.getMessage().contains("duplicate provider id: same"), refused.getMessage());
    }

    @Test
    void aReaderThatBelongsToAnotherProviderIsRefused() {
        SpecificationContentReader foreign = new SpecificationContentReader() {
            @Override public ProviderId providerId() { return new ProviderId("other"); }
            @Override public ProviderReadResult read(ProviderReadRequest request, EntityIdentityResolver resolver) {
                throw new UnsupportedOperationException();
            }
        };

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> new PublishableProvider(FixedPublishableProvider.supporting("mine"), foreign, List.of(), 1));

        assertTrue(refused.getMessage().contains("other"), refused.getMessage());
        assertTrue(refused.getMessage().contains("mine"), refused.getMessage());
    }

    @Test
    void aProjectIsReadThroughTheProviderItWasRegisteredWith() {
        PublishableProvider markdown = FixedPublishableProvider.supporting("structured-markdown").publishedAt(50);
        PublishableProviderCatalog catalog = new PublishableProviderCatalog(List.of(
                FixedPublishableProvider.supporting("openspec").publishedAt(100), markdown));
        ProjectStoreEntry project = new ProjectStoreEntry(
                ProjectSpecificationId.generate(), SourceLocator.file("workspace"),
                new ProviderId("structured-markdown"));

        assertSame(markdown, catalog.providerOf(project));
    }

    @Test
    void aProjectWhoseProviderTheCatalogDoesNotHoldIsRefusedByNameAndNeverReadByAnotherProvider() {
        FixedPublishableProvider markdown = FixedPublishableProvider.supporting("structured-markdown");
        FixedPublishableProvider openspec = FixedPublishableProvider.supporting("openspec");
        PublishableProviderCatalog catalog = new PublishableProviderCatalog(List.of(
                markdown.publishedAt(50), openspec.publishedAt(100)));

        var retired = projectOf("retired");
        ProviderNotPackagedException refused = assertThrows(
                ProviderNotPackagedException.class, () -> catalog.providerOf(retired));

        assertEquals("the provider of this project is not packaged by this launcher: retired"
                + "; packaged providers: openspec, structured-markdown", refused.getMessage());
        assertEquals(Optional.empty(), catalog.find(new ProviderId("retired")));
        assertEquals(List.of(), openspec.probedRoots());
        assertEquals(List.of(), markdown.probedRoots());
    }

    @Test
    void aCatalogThatPackagesNoProviderSaysNoneBesideTheProviderOfTheProject() {
        PublishableProviderCatalog empty = PublishableProviderCatalog.none();
        var retired = projectOf("retired");
        ProviderNotPackagedException refused = assertThrows(ProviderNotPackagedException.class,
                () -> empty.providerOf(retired));

        assertEquals("the provider of this project is not packaged by this launcher: retired"
                + "; packaged providers: none", refused.getMessage());
    }

    @Test
    void anEmptyCatalogSupportsNoWorkspace() {
        assertEquals(List.of(), PublishableProviderCatalog.none().supporting(WORKSPACE));
    }

    @Test
    void onlyTheProvidersThatSupportTheWorkspaceAreReported() {
        PublishableProviderCatalog catalog = new PublishableProviderCatalog(List.of(
                FixedPublishableProvider.supporting("openspec").publishedAt(100),
                FixedPublishableProvider.unsupported("structured-markdown").publishedAt(50)));

        assertEquals(
                List.of(new ProviderId("openspec")),
                catalog.supporting(WORKSPACE).stream().map(PublishableProvider::id).toList());
    }

    private static ProjectStoreEntry projectOf(String provider) {
        return new ProjectStoreEntry(
                ProjectSpecificationId.generate(), SourceLocator.file("workspace"), new ProviderId(provider));
    }
}
