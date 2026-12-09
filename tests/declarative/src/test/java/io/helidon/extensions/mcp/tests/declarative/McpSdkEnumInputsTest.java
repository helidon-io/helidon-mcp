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

import java.util.List;
import java.util.Map;

import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertAll;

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
    void discoversMixedEnumItemAndScalarSchemas() {
        var tool = client.listTools().tools().stream()
                .filter(candidate -> candidate.name().equals("deploymentPlan"))
                .findFirst()
                .orElseThrow();

        var properties = (Map<?, ?>) tool.inputSchema().get("properties");
        var primary = (Map<?, ?>) properties.get("primary");
        var alternatives = (Map<?, ?>) properties.get("alternatives");
        var items = (Map<?, ?>) alternatives.get("items");
        assertAll(() -> assertThat(primary.get("type"), is("object")),
                  () -> assertThat(primary.get("$id"), is("https://example.com/deployment")),
                  () -> assertThat(alternatives.get("type"), is("array")),
                  () -> assertThat(items.get("type"), is("string")),
                  () -> assertThat(items.get("enum"), is(List.of("DEVELOPMENT", "PRODUCTION"))),
                  () -> assertThat(items.containsKey("$id"), is(false)));
    }

    @Test
    void bindsMixedEnumRepresentations() {
        Map<String, Object> arguments = Map.of("primary", Map.of("environment", "PRODUCTION"),
                                                "alternatives", List.of("DEVELOPMENT", "PRODUCTION"));

        var result = call("deploymentPlan", arguments);

        assertAll(() -> assertThat(result.isError(), is(false)),
                  () -> assertThat(text(result), is("PRODUCTION:DEVELOPMENT,PRODUCTION")));
    }

    @Test
    void bindsEnumVarargsInInputOrder() {
        Map<String, Object> arguments = Map.of("deployments", List.of("PRODUCTION", "DEVELOPMENT", "PRODUCTION"));

        var result = call("deploymentVarargs", arguments);

        assertAll(() -> assertThat(result.isError(), is(false)),
                  () -> assertThat(text(result), is("PRODUCTION,DEVELOPMENT,PRODUCTION")));
    }

    @Test
    void reportsOmittedRequiredDeclaredEnumAsToolError() {
        var result = call("requiredDeployment", Map.of());

        assertAll(() -> assertThat(result.isError(), is(true)),
                  () -> assertThat(text(result), is("Invalid argument 'primary': Value is required")));
    }

    @Test
    void reportsDeclaredEnumConversionFailureAsToolError() {
        var result = call("deployment", Map.of("deployment", "PRODUCTION"));

        assertAll(() -> assertThat(result.isError(), is(true)),
                  () -> assertThat(text(result), startsWith("Invalid argument 'deployment': ")));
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
