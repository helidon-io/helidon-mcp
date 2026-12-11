/*
 * Copyright (c) 2026 Oracle and/or its affiliates.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.helidon.extensions.mcp.tests.declarative;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ServerTest
class McpSdkEnumInputsTest {
    private final McpSyncClient client;

    McpSdkEnumInputsTest(WebServer server) {
        client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + server.port())
                                        .endpoint("/enum-inputs")
                                        .build())
                .build();
    }

    @BeforeEach
    void initializeClient() {
        client.initialize();
    }

    @AfterEach
    void closeClient() {
        client.close();
    }

    @Test
    void discoversSharedEnumItemAndScalarSchema() {
        var tool = client.listTools().tools().stream()
                .filter(candidate -> candidate.name().equals("deploymentPlan"))
                .findFirst()
                .orElseThrow();

        var properties = (Map<?, ?>) tool.inputSchema().get("properties");
        var primary = (Map<?, ?>) properties.get("primary");
        var alternatives = (Map<?, ?>) properties.get("alternatives");
        var items = (Map<?, ?>) alternatives.get("items");
        var definitions = (Map<?, ?>) tool.inputSchema().get("$defs");
        var definition = (Map<?, ?>) definitions.get("enum0");
        var reference = Map.of("$ref", "#/$defs/enum0");
        assertAll(() -> assertThat(primary, is(reference)),
                  () -> assertThat(alternatives.get("type"), is("array")),
                  () -> assertThat(items, is(reference)),
                  () -> assertThat(definition.get("type"), is("object")),
                  () -> assertThat(definition.get("$id"), is("https://example.com/deployment")));
    }

    @Test
    void bindsDeclaredEnumScalarsAndItems() {
        Map<String, Object> arguments = Map.of("primary", Map.of("environment", "PRODUCTION"),
                                                "alternatives", List.of(Map.of("environment", "DEVELOPMENT"),
                                                                        Map.of("environment", "PRODUCTION")));

        var result = call("deploymentPlan", arguments);

        assertAll(() -> assertThat(result.isError(), is(false)),
                  () -> assertThat(text(result), is("PRODUCTION:DEVELOPMENT,PRODUCTION")));
    }

    @Test
    void bindsEnumVarargsInInputOrder() {
        Map<String, Object> arguments = Map.of("deployments", List.of(Map.of("environment", "PRODUCTION"),
                                                                     Map.of("environment", "DEVELOPMENT"),
                                                                     Map.of("environment", "PRODUCTION")));

        var result = call("deploymentVarargs", arguments);

        assertAll(() -> assertThat(result.isError(), is(false)),
                  () -> assertThat(text(result), is("PRODUCTION,DEVELOPMENT,PRODUCTION")));
    }

    @Test
    void bindsOmittedAndExplicitNullForRequiredDeclaredEnum() {
        var omitted = call("requiredDeployment", Map.of());
        var supplied = call("requiredDeployment", Collections.singletonMap("primary", null));

        assertAll(() -> assertThat(omitted.isError(), is(false)),
                  () -> assertThat(text(omitted), is("unspecified")),
                  () -> assertThat(supplied.isError(), is(false)),
                  () -> assertThat(text(supplied), is("unspecified")));
    }

    @Test
    void reportsDeclaredEnumConversionFailureAsJsonRpcError() {
        var error = assertThrows(McpError.class, () -> call("deployment", Map.of("deployment", "PRODUCTION")));

        assertThat(error.getJsonRpcError().code(), is(McpSchema.ErrorCodes.INTERNAL_ERROR));
    }

    private static String text(McpSchema.CallToolResult result) {
        assertThat(result.content().size(), is(1));
        var content = result.content().getFirst();
        assertThat(content, instanceOf(McpSchema.TextContent.class));
        return ((McpSchema.TextContent) content).text();
    }

    private McpSchema.CallToolResult call(String tool, Map<String, Object> arguments) {
        return client.callTool(McpSchema.CallToolRequest.builder()
                                       .name(tool)
                                       .arguments(arguments)
                                       .build());
    }
}
