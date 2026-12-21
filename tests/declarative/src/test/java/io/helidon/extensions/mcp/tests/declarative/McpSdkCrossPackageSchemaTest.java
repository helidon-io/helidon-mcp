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

import java.util.Map;

import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertAll;

@ServerTest
class McpSdkCrossPackageSchemaTest {
    private static final Map<String, Object> EVENT_INPUT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of("name", Map.of("type", "string")));
    private static final Map<String, Object> EVENT_OUTPUT_SCHEMA = Map.of(
            "$schema", "https://json-schema.org/draft/2020-12/schema",
            "type", "object",
            "properties", Map.of("name", Map.of("type", "string")));

    private static McpSyncClient client;

    @BeforeAll
    static void initializeClient(WebServer server) {
        var transport = HttpClientStreamableHttpTransport.builder("http://localhost:" + server.port())
                .endpoint("/crossPackageSchema")
                .build();
        client = McpClient.sync(transport).build();
        client.initialize();
    }

    @AfterAll
    static void closeClient() {
        if (client != null) {
            client.close();
        }
    }

    @Test
    void testEventParameterOnly() {
        var tool = client.listTools().tools().stream()
                .filter(candidate -> "eventName".equals(candidate.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing tool eventName"));

        assertAll(
                () -> assertThat(tool.inputSchema().get("properties"), is(Map.of("event", EVENT_INPUT_SCHEMA))),
                () -> assertThat(tool.outputSchema(), is(nullValue())));
    }

    @Test
    void testEventNameArgument() {
        var request = new McpSchema.CallToolRequest("eventName", Map.of("event", Map.of("name", "Meeting")));

        var result = client.callTool(request);

        assertThat(((McpSchema.TextContent) result.content().getFirst()).text(), is("Meeting"));
    }

    @Test
    void testBillingEventArgument() {
        var request = new McpSchema.CallToolRequest("invoice", Map.of("event", Map.of("invoice", "INV-123")));

        var result = client.callTool(request);

        assertThat(((McpSchema.TextContent) result.content().getFirst()).text(), is("INV-123"));
    }

    @Test
    void testBillingEventSchema() {
        var billingSchema = Map.of(
                "$id", "https://example.com/billing/event",
                "$schema", "https://json-schema.org/draft/2020-12/schema",
                "type", "object",
                "properties", Map.of("invoice", Map.of("type", "string")));

        var tool = client.listTools().tools().stream()
                .filter(candidate -> "invoice".equals(candidate.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing tool invoice"));

        assertThat(tool.inputSchema().get("properties"), is(Map.of("event", billingSchema)));
    }

    @Test
    void testEventOutputSchemaOnly() {
        var tool = client.listTools().tools().stream()
                .filter(candidate -> "sampleEvent".equals(candidate.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing tool sampleEvent"));

        assertAll(
                () -> assertThat(tool.inputSchema().get("properties"), is(Map.of())),
                () -> assertThat(tool.outputSchema(), is(EVENT_OUTPUT_SCHEMA)));
    }

    @Test
    void testEventParameterAndOutputSchema() {
        var tool = client.listTools().tools().stream()
                .filter(candidate -> "echoEvent".equals(candidate.name()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing tool echoEvent"));

        assertAll(
                () -> assertThat(tool.inputSchema().get("properties"), is(Map.of("event", EVENT_INPUT_SCHEMA))),
                () -> assertThat(tool.outputSchema(), is(EVENT_OUTPUT_SCHEMA)));
    }
}
