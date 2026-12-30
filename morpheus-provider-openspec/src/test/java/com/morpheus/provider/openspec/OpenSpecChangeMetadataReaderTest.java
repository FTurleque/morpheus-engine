package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderProjectRoot;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenSpecChangeMetadataReaderTest {

    @Test
    void normalizesProposalConstraintsDecisionsTasksAndEvidenceFromM0Fixture() {
        var content = new OpenSpecChangeMetadataReader().read(
                RepositoryRoot.fixture("openspec-basic"),
                ProjectSpecificationId.generate(),
                new StableTestIdentityResolver());

        assertEquals(1, content.changes().size());
        assertEquals(2, content.constraints().size());
        assertEquals(2, content.designDecisions().size());
        assertEquals(8, content.tasks().size());
        assertEquals(13, content.evidence().size());
        assertTrue(content.diagnostics().isEmpty());

        var change = content.changes().getFirst();
        assertEquals("add-remember-me", change.key().orElseThrow());
        assertEquals("Add remember-me sessions", change.title());
        assertTrue(change.intent().startsWith("Permettre à un utilisateur"));
        assertEquals(4, change.scope().size());
        assertEquals(4, change.outOfScope().size());
        assertEquals(3, change.risks().size());
        assertEquals("file:openspec/changes/add-remember-me/proposal.md", change.provenance().source().toString());

        assertEquals(
                "une session standard SHALL conserver le comportement courant par défaut ;",
                content.constraints().getFirst().statement());
        assertEquals("Separate persistent credential", content.designDecisions().getFirst().title());
        assertEquals("Explicit opt-in", content.designDecisions().get(1).title());
        assertTrue(content.tasks().stream().allMatch(task -> !task.completed()));
        assertEquals("Define the persistent-session data model", content.tasks().getFirst().title());

        content.evidence().forEach(item -> {
            assertTrue(item.range().isPresent());
            assertEquals(64, item.excerptHash().orElseThrow().length());
        });
    }

    @Test
    void aProposalWrittenFromTheCliTemplateTakesItsTitleFromTheDirectoryAndItsIntentFromWhy() {
        var content = new OpenSpecChangeMetadataReader().read(
                RepositoryRoot.fixture("openspec-upstream-cli"),
                ProjectSpecificationId.generate(),
                new StableTestIdentityResolver());

        var change = content.changes().getFirst();
        assertEquals(1, content.changes().size());
        assertEquals("add-remember-me", change.title());
        assertEquals(
                "Users who sign in from a personal device ask to stay authenticated across the 30-minute inactivity "
                        + "limit.",
                change.intent());
        assertTrue(content.constraints().isEmpty());
        assertTrue(content.designDecisions().isEmpty());
    }

    @Test
    void anonymousConstraintAndTaskKeysAreStructuralNotTextDerived() {
        var content = new OpenSpecChangeMetadataReader().read(
                RepositoryRoot.fixture("openspec-basic"),
                ProjectSpecificationId.generate(),
                new StableTestIdentityResolver());

        assertEquals("constraint:add-remember-me:1", content.constraints().getFirst().provenance().externalId().orElseThrow());
        assertEquals("constraint:add-remember-me:2", content.constraints().get(1).provenance().externalId().orElseThrow());
        assertEquals("task:add-remember-me:1", content.tasks().getFirst().provenance().externalId().orElseThrow());
        assertEquals("task:add-remember-me:8", content.tasks().get(7).provenance().externalId().orElseThrow());
        assertFalse(content.tasks().getFirst().provenance().externalId().orElseThrow().contains("persistent-session-data-model"));
    }

    /**
     * The project root is the workspace this reader received, spelled by the single point.
     *
     * <p>The architecture scan holds the argument to the forms it admits and follows a named root to its bindings
     * in this reader's file, but not through a method parameter, and it reads only the source; this test holds
     * what the reader actually publishes. The workspace is handed over un-normalized on purpose.</p>
     */
    @Test
    void publishesTheWorkspaceItReceivedAsProjectRoot() {
        Path workspace = RepositoryRoot.fixture("openspec-basic");

        var content = new OpenSpecChangeMetadataReader().read(
                workspace.resolve("openspec").resolve(".."),
                ProjectSpecificationId.generate(),
                new StableTestIdentityResolver());

        assertEquals(ProviderProjectRoot.locator(workspace), content.project().rootLocator());
    }

    @Test
    void repeatedReadWithSameIdentityResolverPreservesChangeFamilyIdentities() {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        StableTestIdentityResolver identities = new StableTestIdentityResolver();
        OpenSpecChangeMetadataReader reader = new OpenSpecChangeMetadataReader();

        var first = reader.read(RepositoryRoot.fixture("openspec-basic"), projectId, identities);
        var second = reader.read(RepositoryRoot.fixture("openspec-basic"), projectId, identities);

        assertEquals(first.changes().getFirst().id(), second.changes().getFirst().id());
        assertEquals(first.constraints().getFirst().id(), second.constraints().getFirst().id());
        assertEquals(first.designDecisions().getFirst().id(), second.designDecisions().getFirst().id());
        assertEquals(first.tasks().getFirst().id(), second.tasks().getFirst().id());
        assertEquals(first.evidence().getFirst().id(), second.evidence().getFirst().id());
    }

    /** A decision heading shown as an example inside a fence is no decision, as it is no requirement in the other readers. */
    @Test
    void aDecisionHeadingInsideAClosedCodeBlockIsNotADecisionAndALevelTwoHeadingInsideItDoesNotEndOne(
            @TempDir Path workspace) throws Exception {
        writeDesign(workspace, """
                ## Decisions

                ### Real decision
                Keep the format.

                ```markdown
                ### Example decision
                ## Example section
                ```

                Still the real decision.
                """);

        var content = new OpenSpecChangeMetadataReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals(1, content.designDecisions().size());
        var decision = content.designDecisions().getFirst();
        assertEquals("Real decision", decision.title());
        assertTrue(decision.decision().contains("Still the real decision."), decision.decision());
    }

    /** A fence that never closes masks the rest of the file, as in the current specification and delta readers. */
    @Test
    void aDecisionHeadingAfterACodeBlockThatNeverClosesIsNotADecision(@TempDir Path workspace) throws Exception {
        writeDesign(workspace, """
                ## Decisions

                ### Real decision
                Keep the format.

                ```markdown
                ### Swallowed decision
                Never closed.
                """);

        var content = new OpenSpecChangeMetadataReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals(List.of("Real decision"), content.designDecisions().stream().map(d -> d.title()).toList());
    }

    @Test
    void aSectionWhoseHashesAreFollowedByATabStartsAndEndsLikeAnyOther(@TempDir Path workspace) throws Exception {
        writeDesign(workspace, """
                ## Decisions

                ### Real decision
                Keep the format.

                ##\tOpen questions

                None of this is decided.
                """);
        Files.writeString(workspace.resolve("openspec/changes/demo/proposal.md"), """
                # Proposal: Demo

                ##\tIntent

                Read tabs.

                ##\tRisks

                - a risk

                ##\tConstraints

                - a constraint
                """);

        var content = new OpenSpecChangeMetadataReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals("Keep the format.", content.designDecisions().getFirst().decision());
        assertEquals("Read tabs.", content.changes().getFirst().intent());
        assertEquals(List.of("a risk"), content.changes().getFirst().risks());
        assertEquals(List.of("a constraint"), content.constraints().stream().map(c -> c.statement()).toList());
    }

    @Test
    void headingsSeparatedByAnyBlankOfUpstreamAreReadWithTheirTitleStripped(@TempDir Path workspace) throws Exception {
        writeDesign(workspace, """
                ## Decisions

                ### First decision
                Keep the format.

                ###\u00A0Second decision\u00A0
                Keep the reader.

                ##\u00A0Open questions

                None of this is decided.
                """);
        Files.writeString(workspace.resolve("openspec/changes/demo/proposal.md"), """
                #\u00A0Proposal:\u00A0Demo title\u00A0

                ##  Intent

                Read blanks.

                ##\u00A0Risks

                - a risk

                ##\t\tConstraints

                - a constraint
                """);

        var content = new OpenSpecChangeMetadataReader().read(
                workspace, ProjectSpecificationId.generate(), new StableTestIdentityResolver());

        assertEquals("Demo title", content.changes().getFirst().title());
        assertEquals("Read blanks.", content.changes().getFirst().intent());
        assertEquals(List.of("a risk"), content.changes().getFirst().risks());
        assertEquals(List.of("a constraint"), content.constraints().stream().map(c -> c.statement()).toList());
        assertEquals(List.of("First decision: Keep the format.", "Second decision: Keep the reader."),
                content.designDecisions().stream().map(d -> d.title() + ": " + d.decision()).toList());
    }

    private static void writeDesign(Path workspace, String design) throws Exception {
        Path change = Files.createDirectories(workspace.resolve("openspec/changes/demo"));
        Files.writeString(workspace.resolve("openspec/config.yaml"), "schema: spec-driven\n");
        Files.writeString(change.resolve("proposal.md"), "# Proposal: Demo\n\n## Intent\n\nExercise fences.\n");
        Files.writeString(change.resolve("design.md"), design);
    }

    private static final class StableTestIdentityResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            String key = providerId.value() + "|" + entityType + "|" + externalId;
            return identities.computeIfAbsent(key, ignored -> DomainIdentity.generate());
        }
    }
}
