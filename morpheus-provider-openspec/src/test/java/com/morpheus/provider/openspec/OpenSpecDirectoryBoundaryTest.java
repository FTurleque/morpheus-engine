package com.morpheus.provider.openspec;

import com.morpheus.application.read.ProviderIngestionLimitException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenSpecDirectoryBoundaryTest {
    private static final String REFUSAL =
            "symbolic workspace path is not allowed: openspec/changes";

    @TempDir
    Path workspace;
    @TempDir
    Path outside;

    private final TestLinks links = new TestLinks();
    private Path changes;

    @BeforeEach
    void aRealDirectoryOfChanges() throws IOException {
        changes = Files.createDirectories(workspace.resolve("openspec/changes"));
        Files.createDirectory(outside.resolve("dossier-client-alpha"));
    }

    @AfterEach
    void theLinksAreRemovedAndTheirTargetIsKept() throws IOException {
        links.close();
        assertTrue(Files.isDirectory(outside.resolve("dossier-client-alpha")));
    }

    @Test
    void aDirectoryReplacedByALinkAfterItsFirstCheckIsRefusedAndItsListIsDropped() {
        RuntimeException refusal = assertThrows(OpenSpecSourceAttribution.InvalidOpenSpecSource.class,
                () -> OpenSpecDirectoryBoundary.enumerate(workspace, changes, directory -> {
                    replaceByALink(directory);
                    List<String> seen = names(directory);
                    assertEquals(List.of("dossier-client-alpha"), seen);
                    return seen;
                }));

        assertEquals(REFUSAL, refusal.getMessage());
        assertNull(refusal.getCause());
    }

    @Test
    void theFailureOfAnEnumerationThroughALinkPutInPlaceMeanwhileIsReplacedByTheRefusal() {
        RuntimeException refusal = assertThrows(OpenSpecSourceAttribution.InvalidOpenSpecSource.class,
                () -> OpenSpecDirectoryBoundary.enumerate(workspace, changes, directory -> {
                    replaceByALink(directory);
                    throw new NoSuchFileException(outside.toString());
                }));

        assertEquals(REFUSAL, refusal.getMessage());
    }

    @Test
    void theFailureOfAnEnumerationWithoutALinkIsLeftAsItIs() {
        IOException failure = new IOException("unreadable");

        assertSame(failure, assertThrows(IOException.class,
                () -> OpenSpecDirectoryBoundary.enumerate(workspace, changes, directory -> {
                    throw failure;
                })));
    }

    @Test
    void aBudgetRefusalIsThrownAgainUnlessItCountedTheTargetOfALink() {
        ProviderIngestionLimitException limit = new ProviderIngestionLimitException(
                "too many directories", "directory count", "more than 2", false);

        assertSame(limit, assertThrows(ProviderIngestionLimitException.class,
                () -> OpenSpecDirectoryBoundary.enumerate(workspace, changes, directory -> {
                    throw limit;
                })));
        assertEquals(REFUSAL, assertThrows(OpenSpecSourceAttribution.InvalidOpenSpecSource.class,
                () -> OpenSpecDirectoryBoundary.enumerate(workspace, changes, directory -> {
                    replaceByALink(directory);
                    throw limit;
                })).getMessage());
    }

    @Test
    void aLinkedDirectoryIsNeverHandedToTheEnumeration() throws Exception {
        replaceByALink(changes);

        RuntimeException refusal = assertThrows(OpenSpecSourceAttribution.InvalidOpenSpecSource.class,
                () -> OpenSpecDirectoryBoundary.enumerate(workspace, changes, directory -> {
                    throw new AssertionError("enumerated " + directory);
                }));

        assertEquals(REFUSAL, refusal.getMessage());
    }

    @Test
    void theRefusalNamesTheFirstLinkOfThePath() throws Exception {
        replaceByALink(changes);

        Path archive = changes.resolve("archive");
        assertTrue(OpenSpecDirectoryBoundary.holdsDirectoryOrLink(workspace, archive));
        assertEquals(REFUSAL, OpenSpecDirectoryBoundary.refusal(workspace, archive).orElseThrow().getMessage());
    }

    @Test
    void aRealDirectoryIsAcceptedAndADirectoryThatDisappearedIsRefusedWithoutItsAbsolutePath() {
        Path gone = changes.resolve("gone");

        assertEquals(Optional.empty(), OpenSpecDirectoryBoundary.refusal(workspace, changes));
        assertFalse(OpenSpecDirectoryBoundary.holdsDirectoryOrLink(workspace, gone));
        RuntimeException refusal = OpenSpecDirectoryBoundary.refusal(workspace, gone).orElseThrow();
        assertEquals("openspec/changes/gone",
                assertInstanceOf(OpenSpecSourceAttribution.AttributedFailure.class, refusal).source());
        assertEquals("openspec/changes/gone: UncheckedIOException", refusal.getMessage());
    }

    private void replaceByALink(Path directory) throws IOException {
        Files.delete(directory);
        try {
            links.link(directory, outside);
        } catch (IOException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException(failure);
        }
    }

    private static List<String> names(Path directory) throws IOException {
        try (var paths = Files.list(directory)) {
            return paths.map(path -> path.getFileName().toString()).toList();
        }
    }
}
