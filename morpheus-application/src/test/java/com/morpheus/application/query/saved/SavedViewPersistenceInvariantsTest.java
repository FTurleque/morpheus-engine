package com.morpheus.application.query.saved;

import com.morpheus.application.query.dsl.ProjectQueryScope;
import com.morpheus.application.query.dsl.QueryBudgets;
import com.morpheus.application.query.dsl.QueryDefinition;
import com.morpheus.application.query.dsl.QueryEntityType;
import com.morpheus.application.query.dsl.QueryPage;
import com.morpheus.domain.project.ProjectSpecificationId;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The rules a saved-view write obeys whatever the storage: both stores ask the types, none writes them again. */
class SavedViewPersistenceInvariantsTest {
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final SavedViewId id = SavedViewId.generate();
    private final ProjectSpecificationId project = ProjectSpecificationId.generate();

    @Test
    void aFirstVersionMustBeOfTheSameViewAndTheSameRevision() {
        SavedViewDefinition definition = definition(id, project, 1);
        String refusal = "saved view definition/version identity or revision mismatch";

        assertDoesNotThrow(() -> definition.requireRecordedBy(version(id, 1)));
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> definition.requireRecordedBy(version(SavedViewId.generate(), 1))).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> definition.requireRecordedBy(version(id, 2))).getMessage());
    }

    @Test
    void aReplacementMustBeOfTheViewItReplaces() {
        SavedViewDefinition replacement = definition(id, project, 2);
        String refusal = "saved view replacement identity mismatch";

        assertDoesNotThrow(() -> replacement.requireReplacementOf(id, version(id, 2)));
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(SavedViewId.generate(), version(id, 2))).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireReplacementOf(id, version(SavedViewId.generate(), 2))).getMessage());
    }

    @Test
    void aReplacementCannotMoveTheViewToAnotherScope() {
        SavedViewDefinition current = definition(id, project, 1);

        assertDoesNotThrow(() -> current.requireSameScopeAs(definition(id, project, 2)));
        assertEquals("saved view scope is immutable", assertThrows(IllegalArgumentException.class,
                () -> current.requireSameScopeAs(definition(id, ProjectSpecificationId.generate(), 2))).getMessage());
    }

    @Test
    void aReplacementAndItsVersionMustAdvanceTheRevisionByExactlyOne() {
        SavedViewDefinition replacement = definition(id, project, 3);
        String refusal = "saved view replacement must advance revision by exactly one";

        assertDoesNotThrow(() -> replacement.requireNextRevision(2, version(id, 3)));
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireNextRevision(1, version(id, 3))).getMessage());
        assertEquals(refusal, assertThrows(IllegalArgumentException.class,
                () -> replacement.requireNextRevision(2, version(id, 2))).getMessage());
    }

    @Test
    void aScopeRefusesASavedViewBeyondItsBudgetOnly() {
        assertDoesNotThrow(() -> QueryBudgets.requireRoomForSavedView(QueryBudgets.MAX_SAVED_VIEWS_PER_SCOPE - 1));
        String refusal = "saved view budget exceeded for scope: " + QueryBudgets.MAX_SAVED_VIEWS_PER_SCOPE;
        assertEquals(refusal, assertThrows(IllegalStateException.class,
                () -> QueryBudgets.requireRoomForSavedView(QueryBudgets.MAX_SAVED_VIEWS_PER_SCOPE)).getMessage());
        assertEquals(refusal, QueryBudgets.savedViewBudgetExceeded().getMessage());
    }

    private SavedViewDefinition definition(SavedViewId viewId, ProjectSpecificationId scopeProject, long revision) {
        return new SavedViewDefinition(viewId, "view", query(scopeProject), revision, SavedViewStatus.ACTIVE, NOW, NOW);
    }

    private SavedViewVersion version(SavedViewId viewId, long revision) {
        return new SavedViewVersion(viewId, revision, "view", query(project), SavedViewStatus.ACTIVE, NOW);
    }

    private QueryDefinition query(ProjectSpecificationId scopeProject) {
        return QueryDefinition.all(new ProjectQueryScope(scopeProject), QueryEntityType.CHANGE, QueryPage.first(10));
    }
}
