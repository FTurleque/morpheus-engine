package com.morpheus.mcp;

import com.morpheus.application.operability.OperationalRecorder;
import com.morpheus.mcp.server.MorpheusMcpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorpheusPolicyMcpManagementToolsTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void exposesOnlyReadOnlyActivationDiscoveryWithStrictSchema() {
        var specifications = new MorpheusPolicyMcpManagementTools(
                temporaryDirectory.resolve("morpheus.db"), OperationalRecorder.noop()).specifications();

        assertEquals(1, specifications.size());
        assertEquals(MorpheusPolicyMcpManagementTools.LIST_ACTIVATIONS, specifications.getFirst().tool().name());
        Map<String, Object> schema = specifications.getFirst().tool().inputSchema();
        assertEquals(false, schema.get("additionalProperties"));
        assertTrue(schema.containsKey("required"));
        assertTrue(schema.containsKey("properties"));
    }

    @Test
    void serverBuildIncludesCoreAndReadOnlyPolicyManagementToolsWithoutCollision() {
        var server = assertDoesNotThrow(() -> MorpheusMcpServer.build(
                        temporaryDirectory.resolve("morpheus.db"),
                        java.io.InputStream.nullInputStream(),
                        java.io.OutputStream.nullOutputStream()),
                "construction validates schemas, unique names and complete registration");
        server.close();
    }
}
