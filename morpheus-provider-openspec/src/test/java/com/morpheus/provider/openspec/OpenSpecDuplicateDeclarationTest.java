package com.morpheus.provider.openspec;

import com.morpheus.application.identity.EntityIdentityResolver;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.read.ProviderReadRequest;
import com.morpheus.application.read.ReadCategory;
import com.morpheus.domain.diagnostic.DiagnosticCode;
import com.morpheus.domain.identity.DomainIdentity;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provider.ProviderId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** What the current and delta readers take for a second declaration, what they do not, and the refusal they raise. */
class OpenSpecDuplicateDeclarationTest {
    private static final String STEPS = "- **WHEN** it runs\n- **THEN** it holds\n\n";

    @TempDir
    Path workspace;

    @BeforeEach
    void declareTheSchema() throws Exception {
        write("openspec/config.yaml", "schema: spec-driven\n");
    }

    @Test
    void aRequirementTitleThatDiffersByCaseOnlyIsASecondDeclaration() throws Exception {
        writeCurrent("auth", requirement("Session expiration") + requirement("Logout") + requirement("SESSION Expiration"));

        assertEquals(
                "openspec/specs/auth/spec.md: OpenSpec specification declares the same requirement twice: SESSION Expiration",
                currentRefusal(UnaryOperator.identity()));
    }

    @Test
    void aScenarioTitleThatDiffersByCaseOnlyIsASecondDeclaration() throws Exception {
        writeCurrent("auth", requirement("Session expiration")
                + scenario("Idle session") + scenario("Active session") + scenario("IDLE session"));

        assertEquals(
                "openspec/specs/auth/spec.md: OpenSpec specification declares the same scenario twice: IDLE session",
                currentRefusal(UnaryOperator.identity()));
    }

    @Test
    void theSameTitlesInTwoFilesOrTwoRequirementsAreDistinctAndKeepTheirSourceOrder() throws Exception {
        writeCurrent("billing", requirement("Zulu") + scenario("Same") + requirement("Alpha") + scenario("Same"));
        writeCurrent("auth", requirement("Zulu") + scenario("Same") + requirement("Alpha") + scenario("Same"));

        NormalizedProjectContent content = readCurrent(UnaryOperator.identity());

        assertEquals(List.of("auth/zulu", "auth/alpha", "billing/zulu", "billing/alpha"),
                content.requirements().stream().map(requirement -> requirement.key().orElseThrow()).toList());
        assertEquals(
                List.of("scenario:auth/zulu/same", "scenario:auth/alpha/same",
                        "scenario:billing/zulu/same", "scenario:billing/alpha/same"),
                content.scenarios().stream().map(scenario -> scenario.provenance().externalId().orElseThrow()).toList());
    }

    @Test
    void aRequirementIdentityAlreadyReadInAnotherFileIsRefusedInTheSecondFile() throws Exception {
        writeCurrent("auth", requirement("Session expiration"));
        writeCurrent("billing", requirement("Invoice"));

        assertEquals(
                "openspec/specs/billing/spec.md: OpenSpec specification declares the same requirement twice: Invoice",
                currentRefusal(id -> id.equals("requirement:billing/invoice")
                        ? "requirement:auth/session-expiration" : id));
    }

    @Test
    void aScenarioIdentityAlreadyReadInAnotherFileIsRefusedInTheSecondFile() throws Exception {
        writeCurrent("auth", requirement("Session expiration") + scenario("Idle session"));
        writeCurrent("billing", requirement("Invoice") + scenario("Paid"));

        assertEquals(
                "openspec/specs/billing/spec.md: OpenSpec specification declares the same scenario twice: Paid",
                currentRefusal(id -> id.equals("scenario:billing/invoice/paid")
                        ? "scenario:auth/session-expiration/idle-session" : id));
    }

    @Test
    void aDeltaRequirementTitleThatDiffersByCaseOnlyIsASecondDeclaration() throws Exception {
        writeDelta("change", "auth", "## ADDED Requirements\n\n"
                + requirement("Session expiration") + requirement("Logout") + requirement("SESSION Expiration"));

        assertEquals(
                "openspec/changes/change/specs/auth/spec.md: "
                        + "OpenSpec delta declares the same requirement twice: SESSION Expiration",
                deltaRefusal(UnaryOperator.identity()));
    }

    @Test
    void aDeltaScenarioTitleThatDiffersByCaseOnlyIsASecondDeclaration() throws Exception {
        writeDelta("change", "auth", "## ADDED Requirements\n\n" + requirement("Session expiration")
                + scenario("Idle session") + scenario("Active session") + scenario("IDLE session"));

        assertEquals(
                "openspec/changes/change/specs/auth/spec.md: OpenSpec delta declares the same scenario twice "
                        + "in requirement Session expiration: IDLE session",
                deltaRefusal(UnaryOperator.identity()));
    }

    @Test
    void aDeltaIdentityAlreadyReadInAnotherFileIsRefusedInTheSecondFile() throws Exception {
        writeDelta("change", "auth", "## ADDED Requirements\n\n" + requirement("Session expiration"));
        writeDelta("change", "billing", "## ADDED Requirements\n\n" + requirement("Invoice"));

        assertEquals(
                "openspec/changes/change/specs/billing/spec.md: "
                        + "OpenSpec delta declares the same requirement twice: Invoice",
                deltaRefusal(id -> id.equals("requirement-delta:change:added:billing/invoice")
                        ? "requirement-delta:change:added:auth/session-expiration" : id));
    }

    @Test
    void aDeltaTitleRepeatedInAnotherKindFileOrChangeIsDistinctAndKeepsItsSourceOrder() throws Exception {
        String both = "## MODIFIED Requirements\n\n" + requirement("Same") + scenario("Zulu") + scenario("Alpha")
                + "## ADDED Requirements\n\n" + requirement("Same") + scenario("Zulu");
        writeDelta("one", "billing", both);
        writeDelta("one", "auth", both);
        writeDelta("two", "auth", both);

        var deltas = new OpenSpecRequirementDeltaReader()
                .read(workspace, new RewritingIdentityResolver(UnaryOperator.identity()))
                .requirementDeltas();

        assertEquals(
                List.of("one:modified:auth/same [Zulu, Alpha]", "one:added:auth/same [Zulu]",
                        "one:modified:billing/same [Zulu, Alpha]", "one:added:billing/same [Zulu]",
                        "two:modified:auth/same [Zulu, Alpha]", "two:added:auth/same [Zulu]"),
                deltas.stream()
                        .map(delta -> delta.provenance().externalId().orElseThrow().replace("requirement-delta:", "")
                                + " " + delta.scenarios().stream().map(scenario -> scenario.title()).toList())
                        .toList());
    }

    @Test
    void theWarningsOfADeltaFileThatRepeatsATitleAreAllKeptInSourceOrder() throws Exception {
        write("openspec/changes/change/proposal.md", "# Proposal: Change\n\n## Intent\n\nChange it.\n");
        writeDelta("change", "auth", requirement("Same") + requirement("Other") + requirement("Same"));

        var result = new OpenSpecSpecificationContentReader().read(
                new ProviderReadRequest(workspace, ProjectSpecificationId.generate(),
                        EnumSet.of(ReadCategory.REQUIREMENT_DELTAS)),
                new RewritingIdentityResolver(UnaryOperator.identity()));

        assertEquals(List.of("Same at 3", "Other at 6", "Same at 9"), result.diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.PARTIAL_INGESTION)
                .filter(diagnostic -> diagnostic.details().containsKey("requirement"))
                .map(diagnostic -> diagnostic.details().get("requirement") + " at " + diagnostic.details().get("line"))
                .toList());
    }

    private String currentRefusal(UnaryOperator<String> externalIds) {
        return assertThrows(IllegalArgumentException.class, () -> readCurrent(externalIds)).getMessage();
    }

    private String deltaRefusal(UnaryOperator<String> externalIds) {
        OpenSpecRequirementDeltaReader reader = new OpenSpecRequirementDeltaReader();
        RewritingIdentityResolver identities = new RewritingIdentityResolver(externalIds);
        return assertThrows(IllegalArgumentException.class, () -> reader.read(workspace, identities)).getMessage();
    }

    private NormalizedProjectContent readCurrent(UnaryOperator<String> externalIds) {
        return new OpenSpecCurrentSpecificationReader()
                .read(workspace, ProjectSpecificationId.generate(), new RewritingIdentityResolver(externalIds));
    }

    private static String requirement(String title) {
        return "### Requirement: " + title + "\nThe system SHALL hold.\n\n";
    }

    private static String scenario(String title) {
        return "#### Scenario: " + title + "\n" + STEPS;
    }

    private void writeCurrent(String key, String requirements) throws Exception {
        write("openspec/specs/" + key + "/spec.md", "# " + key + "\n\n## Requirements\n\n" + requirements);
    }

    private void writeDelta(String change, String key, String sections) throws Exception {
        write("openspec/changes/" + change + "/specs/" + key + "/spec.md", "# Delta\n\n" + sections);
    }

    private void write(String relativePath, String content) throws Exception {
        Path file = workspace.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    /** Gives two external identifiers one identity when {@code externalIds} rewrites one into the other. */
    private static final class RewritingIdentityResolver implements EntityIdentityResolver {
        private final Map<String, DomainIdentity> identities = new HashMap<>();
        private final UnaryOperator<String> externalIds;

        private RewritingIdentityResolver(UnaryOperator<String> externalIds) {
            this.externalIds = externalIds;
        }

        @Override
        public DomainIdentity resolve(ProviderId providerId, String entityType, String externalId) {
            return identities.computeIfAbsent(
                    entityType + "|" + externalIds.apply(externalId), ignored -> DomainIdentity.generate());
        }
    }
}
