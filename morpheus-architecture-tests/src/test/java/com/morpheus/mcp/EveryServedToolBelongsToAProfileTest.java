package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.application.reference.ExternalReferenceResolverRegistry;
import com.morpheus.architecture.McpServerTestDefaults;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.m21.PublicSurfaceManifest;
import com.morpheus.mcp.server.MorpheusMcpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every tool of the complete wiring declares the profile that serves it, and the short profile holds the tools the
 * maintainer decided on.
 *
 * <p>The profile is a component of {@link McpToolDefinition}, which refuses to be built without one, and
 * {@link McpToolFamily} refuses a tool served without a definition: either way the server is not built and this test
 * fails with the name of the tool. The list below is the decision, read here and nowhere in production: moving a tool
 * between profiles changes what a client launched with {@code --tools core} can call, so it is changed on purpose.</p>
 *
 * <p>Planted violations, each removed after it was seen to fail: {@code analyze_change} declared with a {@code null}
 * profile ("MCP tool without a profile: analyze_change"), {@code get_quality_report} declared {@code ALL} (missing from
 * the short profile), {@code list_portfolio_references} declared {@code CORE} (added to it).</p>
 */
class EveryServedToolBelongsToAProfileTest {
    private static final Set<String> CORE = Set.of(
            "get_current_specification", "find_requirements", "get_change", "list_changes", "get_constraints",
            "get_acceptance_criteria", "get_design_decisions", "get_implementation_tasks", "trace_requirement",
            "get_requirement_history",
            "get_change_context", "get_specification_context", "get_change_status", "get_blocking_conditions",
            "get_sync_status",
            "list_projects", "sync_project",
            "get_quality_report", "analyze_change",
            "get_product_info",
            "get_composition_status", "list_composition_conflicts",
            "get_change_orchestration_state", "evaluate_change_transition",
            "list_external_references", "resolve_external_reference",
            "get_augmented_requirement_context", "get_augmented_change_context");

    @TempDir
    Path temporaryDirectory;

    @Test
    void theShortProfileHoldsExactlyTheDecidedTools() {
        assertEquals(new TreeSet<>(CORE), names(served(McpToolProfile.CORE)));
    }

    @Test
    void theCompleteProfileHoldsEveryToolOfTheManifestAndThoseOfTheShortOne() throws IOException {
        Set<String> all = names(served(McpToolProfile.ALL));
        Set<String> declared = PublicSurfaceManifest.rows(RepositoryRoot.locate()).stream()
                .map(columns -> columns[PublicSurfaceManifest.MCP].trim())
                .filter(cell -> !cell.startsWith("EXPLICITLY_"))
                .collect(Collectors.toCollection(TreeSet::new));

        assertTrue(all.size() > CORE.size(), "the complete profile adds no tool to the short one: " + all);
        assertEquals(declared, all);
        assertTrue(all.containsAll(names(served(McpToolProfile.CORE))));
    }

    /** The instructions of the short profile say so: a second one that writes would make them wrong. */
    @Test
    void theShortProfileWritesThroughOneToolOnly() {
        assertEquals(Set.of("sync_project"), served(McpToolProfile.CORE).stream()
                .filter(tool -> !tool.annotations().readOnlyHint())
                .map(McpSchema.Tool::name)
                .collect(Collectors.toSet()));
    }

    private static Set<String> names(List<McpSchema.Tool> tools) {
        return tools.stream().map(McpSchema.Tool::name).collect(Collectors.toCollection(TreeSet::new));
    }

    private List<McpSchema.Tool> served(McpToolProfile profile) {
        return MorpheusMcpServer.toolSpecifications(
                        temporaryDirectory.resolve("profiles.db").toAbsolutePath().normalize(),
                        new ExternalReferenceResolverRegistry(List.of()),
                        McpServerTestDefaults.unconfiguredTechnicalContext(),
                        McpServerTestDefaults.deniedWriteCapability(), OperationalRecorder.noop(),
                        McpServerTestDefaults.noProviders(), profile)
                .stream()
                .map(McpServerFeatures.SyncToolSpecification::tool)
                .toList();
    }
}
