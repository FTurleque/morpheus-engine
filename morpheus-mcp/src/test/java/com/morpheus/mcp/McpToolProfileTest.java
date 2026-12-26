package com.morpheus.mcp;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpToolProfileTest {
    @Test
    void aLaunchNamesAProfileByItsLowerCaseNameOnly() {
        assertEquals(List.of("core", "all"), McpToolProfile.launchNames());
        for (McpToolProfile profile : McpToolProfile.values()) {
            assertEquals(profile, McpToolProfile.named(profile.launchName()));
        }
        for (String unknown : List.of("tout", "CORE", "")) {
            IllegalArgumentException refused =
                    assertThrows(IllegalArgumentException.class, () -> McpToolProfile.named(unknown));
            assertEquals("unknown MCP tool profile: " + unknown + "; expected one of [core, all]", refused.getMessage());
        }
    }

    @Test
    void theCompleteProfileServesWhatTheShortOneServesAndNotTheReverse() {
        assertTrue(McpToolProfile.ALL.serves(McpToolProfile.CORE));
        assertTrue(McpToolProfile.ALL.serves(McpToolProfile.ALL));
        assertTrue(McpToolProfile.CORE.serves(McpToolProfile.CORE));
        assertFalse(McpToolProfile.CORE.serves(McpToolProfile.ALL));
    }

    @Test
    void aFamilyServesOnlyTheToolsOfTheProfileInTheirOrder() {
        McpToolFamily family = family(
                List.of(definition("kept_first", McpToolProfile.CORE), definition("left_out", McpToolProfile.ALL),
                        definition("kept_last", McpToolProfile.CORE)),
                "kept_first", "left_out", "kept_last");

        assertEquals(List.of("kept_first", "kept_last"), names(family.specifications(McpToolProfile.CORE)));
        assertEquals(List.of("kept_first", "left_out", "kept_last"), names(family.specifications(McpToolProfile.ALL)));
    }

    @Test
    void aToolServedWithoutADefinitionIsRefusedByNameWhateverTheProfile() {
        McpToolFamily family = family(List.of(definition("defined", McpToolProfile.CORE)), "defined", "undefined");

        for (McpToolProfile profile : McpToolProfile.values()) {
            IllegalStateException refused =
                    assertThrows(IllegalStateException.class, () -> family.specifications(profile));
            assertEquals("MCP tool served without a definition: undefined", refused.getMessage());
        }
    }

    private static McpToolDefinition definition(String name, McpToolProfile profile) {
        return new McpToolDefinition(name, "A tool of this test.", List.of(), List.of(), McpToolIntent.READ, profile);
    }

    private static List<String> names(List<McpServerFeatures.SyncToolSpecification> specifications) {
        return specifications.stream().map(specification -> specification.tool().name()).toList();
    }

    private static McpToolFamily family(List<McpToolDefinition> definitions, String... served) {
        return new McpToolFamily() {
            @Override
            public List<McpToolDefinition> definitions() {
                return definitions;
            }

            @Override
            public List<McpServerFeatures.SyncToolSpecification> specifications() {
                return List.of(served).stream()
                        .map(name -> McpServerFeatures.SyncToolSpecification.builder()
                                .tool(definition(name, McpToolProfile.CORE).toTool())
                                .callHandler((exchange, request) -> McpSchema.CallToolResult.builder().build())
                                .build())
                        .toList();
            }
        };
    }
}
