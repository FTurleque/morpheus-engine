package com.morpheus.provider.openspec;

import com.morpheus.application.files.SafeWorkspaceFileResolver;
import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.ProviderIngestionBudget;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.SourceRange;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.source.SourceLocator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class OpenSpecEvidenceTest {
    @TempDir
    Path workspace;

    private static final SourceLocator SOURCE = SourceLocator.file("openspec/specs/auth/spec.md");
    private static final EntityIdentityResolver IDENTITIES = (providerId, entityType, externalId) -> DomainIdentity.generate();
    private static final List<String> LINES = List.of("one", "two", "three");

    @Test
    void anIntervalInsideTheDocumentCitesExactlyItsLines() throws Exception {
        Evidence evidence = cite(2, 3);

        assertEquals(Optional.of(new SourceRange(2, 3)), evidence.range());
        assertEquals(cite(2, 3).excerptHash(), evidence.excerptHash());
        assertNotEquals(cite(2, 2).excerptHash(), evidence.excerptHash());
    }

    @Test
    void anIntervalThatLeavesTheDocumentCitesThePartThatStays() throws Exception {
        assertEquals(Optional.of(new SourceRange(2, 3)), cite(2, 9).range());
        assertEquals(cite(2, 3).excerptHash(), cite(2, 9).excerptHash());
        assertEquals(Optional.of(new SourceRange(1, 2)), cite(0, 2).range());
        assertEquals(Optional.of(new SourceRange(3, 3)), cite(7, 9).range());
    }

    @Test
    void anIntervalWhoseEndPrecedesItsStartCitesTheStartLineOnly() throws Exception {
        assertEquals(Optional.of(new SourceRange(2, 2)), cite(2, 1).range());
    }

    @Test
    void theProvenanceNamesTheOpenSpecProviderTheEntityAndItsEvidence() throws Exception {
        Evidence evidence = cite(1, 1);

        Provenance provenance = OpenSpecEvidence.provenance("requirement:auth/login", SOURCE, evidence.id());

        assertEquals(OpenSpecSpecificationProvider.ID, provenance.providerId());
        assertEquals(Optional.of("requirement:auth/login"), provenance.externalId());
        assertEquals(evidence.id(), provenance.evidenceId());
        assertEquals(SOURCE, provenance.source());
    }

    private Evidence cite(int startLine, int endLine) throws Exception {
        Path document = workspace.resolve("spec.md");
        Files.writeString(document, String.join("\n", LINES));
        ProviderIngestionBudget.Session budget =
                ProviderIngestionBudget.DEFAULT.open(SafeWorkspaceFileResolver.rootedAt(workspace));
        budget.readDocument(Path.of("spec.md"));
        return OpenSpecEvidence.evidence(
                IDENTITIES, "requirement:auth/login", SOURCE, LINES, startLine, endLine, budget);
    }
}
