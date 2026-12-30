package com.morpheus.application.read;

import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A request includes the archive unless its caller says otherwise. */
class ProviderReadRequestTest {
    private static final ProjectSpecificationId PROJECT = ProjectSpecificationId.generate();

    @Test
    void aRequestIncludesTheArchivedChangesUntilItIsAskedToDoWithoutThem() {
        ProviderReadRequest request = request(ReadCategory.CHANGES, ReadCategory.IMPLEMENTATION_TASKS);

        ProviderReadRequest current = request.withoutArchivedChanges();

        assertTrue(request.includesArchivedChanges());
        assertTrue(ProviderReadRequest.all(Path.of("workspace"), PROJECT).includesArchivedChanges());
        assertFalse(current.includesArchivedChanges());
        assertEquals(request.workspaceRoot(), current.workspaceRoot());
        assertEquals(request.projectId(), current.projectId());
        assertEquals(request.requestedCategories(), current.requestedCategories());
    }

    @Test
    void aRequestWithoutArchiveThatAsksForTheArchivesIsRefusedBeforeAnyRead() {
        ProviderReadRequest archives = request(ReadCategory.CHANGES, ReadCategory.ARCHIVES);

        IllegalArgumentException refused =
                assertThrows(IllegalArgumentException.class, archives::withoutArchivedChanges);

        assertEquals("a request without archived changes cannot ask for ARCHIVES", refused.getMessage());
    }

    @Test
    void twoRequestsAreEqualWhenTheyAskForTheSameContentAndTheSameArchive() {
        ProviderReadRequest request = request(ReadCategory.CHANGES);

        assertEquals(request, request(ReadCategory.CHANGES));
        assertEquals(request.hashCode(), request(ReadCategory.CHANGES).hashCode());
        assertNotEquals(request, request(ReadCategory.REQUIREMENTS));
        assertNotEquals(request, request.withoutArchivedChanges());
        assertTrue(request.withoutArchivedChanges().toString().contains("includesArchivedChanges=false"));
    }

    private static ProviderReadRequest request(ReadCategory... categories) {
        return new ProviderReadRequest(Path.of("workspace"), PROJECT, Set.of(categories));
    }
}
