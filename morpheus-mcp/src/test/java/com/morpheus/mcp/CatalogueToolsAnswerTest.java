package com.morpheus.mcp;

import com.morpheus.application.ingestion.SnapshotPublicationSteps;
import com.morpheus.application.read.NormalizedProjectContent;
import com.morpheus.application.ingestion.ProjectSnapshotImportService;
import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.query.RequirementSearchQuery;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.domain.change.ChangeId;
import com.morpheus.domain.change.ChangeProposal;
import com.morpheus.domain.constraint.Constraint;
import com.morpheus.domain.constraint.ConstraintId;
import com.morpheus.domain.decision.DesignDecision;
import com.morpheus.domain.decision.DesignDecisionId;
import com.morpheus.domain.evidence.Evidence;
import com.morpheus.domain.evidence.EvidenceId;
import com.morpheus.domain.project.ProjectSpecification;
import com.morpheus.domain.project.ProjectSpecificationId;
import com.morpheus.domain.provenance.Provenance;
import com.morpheus.domain.provider.ProviderId;
import com.morpheus.domain.requirement.Requirement;
import com.morpheus.domain.requirement.RequirementId;
import com.morpheus.domain.scenario.Scenario;
import com.morpheus.domain.scenario.ScenarioId;
import com.morpheus.domain.source.SourceLocator;
import com.morpheus.domain.specification.Specification;
import com.morpheus.domain.specification.SpecificationId;
import com.morpheus.domain.task.ImplementationTask;
import com.morpheus.domain.task.TaskId;
import com.morpheus.mcp.server.MorpheusMcpServer;
import com.morpheus.store.sqlite.adapter.SqliteSnapshotBusinessContentStore;
import com.morpheus.store.sqlite.adapter.SqliteSpecificationKnowledgeStore;
import com.morpheus.store.sqlite.adapter.SqliteTraceabilityStore;
import com.morpheus.store.sqlite.adapter.SqliteVersionedRequirementStore;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogueToolsAnswerTest {

    @TempDir
    Path tempDirectory;

    @Test
    void aRequirementSearchBeyondTheTermBoundIsRefusedByNameAndOneAtTheBoundIsNot() {
        Path database = tempDirectory.resolve("morpheus.db");
        ServedTools served = new ServedTools(database);
        Map<String, Object> beyond = Map.of("projectId", McpToolCall.ABSENT_PROJECT_ID,
                "query", distinctTerms(RequirementSearchQuery.MAX_TERMS + 1));
        Map<String, Object> atTheBound = Map.of("projectId", McpToolCall.ABSENT_PROJECT_ID,
                "query", distinctTerms(RequirementSearchQuery.MAX_TERMS));

        McpSchema.CallToolResult refused = served.call("find_requirements", beyond);
        assertFalse(Files.exists(database), "a refused search is decided before the database is opened");
        McpSchema.CallToolResult reachedTheStore = served.call("find_requirements", atTheBound);

        assertTrue(Files.exists(database), "a search at the bound opens the database");
        assertTrue(refused.isError());
        assertContains(McpToolCall.text(refused), "at most " + RequirementSearchQuery.MAX_TERMS + " distinct terms");
        assertFalse(McpToolCall.text(reachedTheStore).contains("distinct terms"), McpToolCall.text(reachedTheStore));
    }

    @Test
    void anArchivedFilterThatIsNotABooleanIsRefusedBeforeTheDatabaseIsOpened() {
        Path database = tempDirectory.resolve("never-opened.db");
        ServedTools served = new ServedTools(database);

        McpSchema.CallToolResult refused = served.call("list_changes",
                Map.of("projectId", McpToolCall.ABSENT_PROJECT_ID, "archived", "yes"));

        assertTrue(refused.isError());
        assertContains(McpToolCall.text(refused), "archived must be a boolean when present");
        assertFalse(Files.exists(database), "a refused filter is decided before the database is opened");
    }

    private static String distinctTerms(int count) {
        return java.util.stream.IntStream.range(0, count).mapToObj(index -> "term" + index)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    @Test
    void executesEntireReadOnlyCatalogWithoutInventingUnavailableSemantics() {
        Path database = tempDirectory.resolve("morpheus.db");
        Fixture fixture = publish(database);
        ServedTools service = new ServedTools(database);
        String projectId = fixture.project.id().toString();
        String changeId = fixture.change.id().toString();

        assertContains(service.execute("get_current_specification", Map.of("projectId", projectId)), fixture.specification.title());
        String requirements = service.execute("find_requirements", Map.of("projectId", projectId, "query", "session"));
        assertContains(requirements, fixture.requirement.title());
        assertContains(requirements, "],\"limit\":" + MorpheusMcpToolCatalog.DEFAULT_LIMIT + ",\"offset\":0,\"query\":\"session\",");
        assertContains(service.execute("get_change", Map.of("projectId", projectId, "changeId", changeId)), fixture.change.title());
        assertContains(service.execute("list_changes", Map.of("projectId", projectId)), fixture.change.title());
        assertContains(service.execute("list_changes", Map.of("projectId", projectId, "archived", true)),
                "\"totalMatches\":0");
        assertContains(service.execute("get_constraints", Map.of("projectId", projectId, "changeId", changeId)), fixture.constraint.statement());

        String acceptance = service.execute("get_acceptance_criteria", Map.of("projectId", projectId, "changeId", changeId));
        assertContains(acceptance, "\"totalMatches\":0");
        assertContains(acceptance, "\"items\":[]");
        assertContains(acceptance, "\"hasMore\":false");
        assertFalse(acceptance.contains("UNAVAILABLE_IN_NORMALIZED_MODEL"));
        assertFalse(acceptance.contains(fixture.scenario.expectedOutcome()), "scenario must never be relabeled as acceptance criterion");

        assertContains(service.execute("get_design_decisions", Map.of("projectId", projectId, "changeId", changeId)), fixture.decision.title());
        assertContains(service.execute("get_implementation_tasks", Map.of("projectId", projectId, "changeId", changeId)), fixture.task.title());
        assertContains(service.execute("trace_requirement", Map.of(
                "projectId", projectId,
                "requirementId", fixture.requirement.id().toString(),
                "depth", 2)), fixture.requirement.title());
        assertContains(service.execute("get_change_context", Map.of(
                "projectId", projectId,
                "changeId", changeId,
                "depth", 2)), fixture.change.title());
        assertContains(service.execute("get_specification_context", Map.of(
                "projectId", projectId,
                "specificationId", fixture.specification.id().toString())), fixture.scenario.title());

        String status = service.execute("get_change_status", Map.of("projectId", projectId, "changeId", changeId));
        assertContains(status, "UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT");
        assertContains(status, "\"lifecycleState\":\"UNAVAILABLE\"");

        String blockers = service.execute("get_blocking_conditions", Map.of("projectId", projectId, "changeId", changeId));
        assertContains(blockers, "observableFacts");
        assertContains(blockers, "unavailableFacts");

        String sync = service.execute("get_sync_status", Map.of("projectId", projectId));
        assertContains(sync, projectId);
        assertContains(sync, "state");
    }

    @Test
    void aBoundedSliceOfSpecificationsIsReturnedForAnOffsetAndALimit() {
        Path database = tempDirectory.resolve("morpheus.db");
        Fixture fixture = publish(database, 3);
        ServedTools service = new ServedTools(database);
        String projectId = fixture.project.id().toString();
        List<Specification> ordered = fixture.specifications.stream()
                .sorted(Comparator.comparing(Specification::id))
                .toList();

        String middle = service.execute("get_current_specification",
                Map.of("projectId", projectId, "offset", 1, "limit", 1));
        assertContains(middle, "\"specifications\":{\"hasMore\":true,\"items\":[{");
        assertContains(middle, "}],\"limit\":1,\"offset\":1,\"totalMatches\":3}");
        assertContains(middle, ordered.get(1).description().orElseThrow());
        assertFalse(middle.contains(ordered.get(0).description().orElseThrow()), middle);
        assertFalse(middle.contains(ordered.get(2).description().orElseThrow()), middle);
        assertFalse(middle.contains("specificationCount"), middle);
        assertContains(middle, "\"requirementCount\":1,\"scenarioCount\":1,");

        String last = service.execute("get_current_specification",
                Map.of("projectId", projectId, "offset", 2, "limit", 1));
        assertContains(last, "\"specifications\":{\"hasMore\":false,");
        assertContains(last, ordered.get(2).description().orElseThrow());

        String firstPageByDefault = service.execute("get_current_specification", Map.of("projectId", projectId));
        assertContains(firstPageByDefault, "],\"limit\":" + MorpheusMcpToolCatalog.DEFAULT_LIMIT + ",\"offset\":0,");
        for (Specification specification : ordered) {
            assertContains(firstPageByDefault, specification.description().orElseThrow());
        }
    }

    private Fixture publish(Path database) {
        return publish(database, 1);
    }

    private Fixture publish(Path database, int specificationCount) {
        ProjectSpecificationId projectId = ProjectSpecificationId.generate();
        SpecificationId specificationId = SpecificationId.generate();
        RequirementId requirementId = RequirementId.generate();
        ChangeId changeId = ChangeId.generate();
        SourceLocator source = SourceLocator.file("openspec/specs/auth/spec.md");
        Evidence evidence = new Evidence(EvidenceId.generate(), source, Optional.empty(), Optional.empty());
        Provenance provenance = new Provenance(
                new ProviderId("m15-test"), Optional.of("1.0"), source,
                Optional.of("fixture"), Optional.empty(), evidence.id());
        ProjectSpecification project = new ProjectSpecification(projectId, "M15 fixture", SourceLocator.file("workspace"));
        Specification specification = new Specification(
                specificationId, projectId, "auth", "Authentication", Optional.of("Authentication behavior"), provenance);
        List<Specification> specifications = new ArrayList<>(List.of(specification));
        for (int index = 1; index < specificationCount; index++) {
            specifications.add(new Specification(
                    SpecificationId.generate(), projectId, "area-" + index, "Area " + index,
                    Optional.of("Behavior of area " + index), provenance));
        }
        Requirement requirement = new Requirement(
                requirementId, specificationId, Optional.of("auth/session"),
                "Session expiration", "The system SHALL expire inactive sessions.", provenance);
        Scenario scenario = new Scenario(
                ScenarioId.generate(), Optional.of(requirementId), "Expire idle session",
                List.of("A session is authenticated"), "The inactivity timeout elapses",
                "The session is invalidated", provenance);
        ChangeProposal change = ChangeProposal.notArchived(
                changeId, projectId, Optional.of("tighten-session"), "Tighten session expiration",
                "Reduce exposure from idle sessions.", List.of("Session timeout"), List.of(), List.of(), provenance);
        Constraint constraint = Constraint.withUnknownSemantics(
                ConstraintId.generate(), changeId, "Timeout configuration must remain explicit.", provenance);
        DesignDecision decision = new DesignDecision(
                DesignDecisionId.generate(), changeId, "Use explicit timeout", "Store timeout as configuration.", provenance);
        ImplementationTask task = new ImplementationTask(
                TaskId.generate(), changeId, Optional.of("TASK-1"), "Implement timeout handling", false, provenance);
        NormalizedProjectContent content = NormalizedProjectContent.withoutAcceptanceCriteria(
                project,
                specifications,
                List.of(requirement),
                List.of(scenario),
                List.of(change),
                List.of(),
                List.of(constraint),
                List.of(decision),
                List.of(task),
                List.of(evidence),
                List.of());

        try (SqliteSpecificationKnowledgeStore snapshots = new SqliteSpecificationKnowledgeStore(database);
             SqliteVersionedRequirementStore requirements = new SqliteVersionedRequirementStore(database);
             SqliteSnapshotBusinessContentStore businessContent = new SqliteSnapshotBusinessContentStore(database);
             SqliteTraceabilityStore traceability = new SqliteTraceabilityStore(database)) {
            new ProjectSnapshotImportService(snapshots, requirements, businessContent, traceability)
                    .publishFull(content, Optional.of("m15-test"), Instant.parse("2026-07-26T10:00:00Z"),
                            SnapshotPublicationSteps.none());
        }
        return new Fixture(project, List.copyOf(specifications), specification, requirement, scenario, change, constraint, decision, task);
    }

    /** The tools as the server serves them, called the way the SDK calls them. */
    private static final class ServedTools {
        private final List<McpServerFeatures.SyncToolSpecification> specifications;

        private ServedTools(Path database) {
            this.specifications = MorpheusMcpServer.toolSpecifications(
                    database,
                    new ExternalReferenceResolverRegistry(List.of()),
                    McpServerTestDefaults.unconfiguredTechnicalContext(),
                    McpServerTestDefaults.deniedWriteCapability(),
                    OperationalRecorder.noop(),
                    McpServerTestDefaults.noProviders());
        }

        McpSchema.CallToolResult call(String tool, Map<String, Object> arguments) {
            return McpToolCall.call(specifications, tool, arguments);
        }

        String execute(String tool, Map<String, Object> arguments) {
            McpSchema.CallToolResult result = call(tool, arguments);
            String text = McpToolCall.text(result);
            assertFalse(result.isError(), () -> tool + " refused: " + text);
            return text;
        }
    }

    private void assertContains(String actual, String expected) {
        assertTrue(actual.contains(expected), () -> "expected <" + expected + "> in: " + actual);
    }

    private record Fixture(
            ProjectSpecification project,
            List<Specification> specifications,
            Specification specification,
            Requirement requirement,
            Scenario scenario,
            ChangeProposal change,
            Constraint constraint,
            DesignDecision decision,
            ImplementationTask task) {
    }
}
