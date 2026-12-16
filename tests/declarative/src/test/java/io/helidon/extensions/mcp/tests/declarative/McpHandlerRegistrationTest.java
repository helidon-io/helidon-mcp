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
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;

@ServerTest
class McpHandlerRegistrationTest {
    @AutoClose
    private final McpSyncClient client;

    McpHandlerRegistrationTest(WebServer server) {
        client = McpClient.sync(HttpClientSseClientTransport.builder("http://localhost:" + server.port())
                                        .sseEndpoint("/handler-registration")
                                        .build())
                .build();
        client.initialize();
    }

    @Test
    void discoversComponentsWithoutServerSideRegistrations() {
        assertThat(client.getServerInfo().name(), is("handler-registration"));
        assertThat(client.listTools().tools().stream().map(McpSchema.Tool::name).toList(), contains("greet"));
        var resources = client.listResources().resources();
        assertThat(resources.stream().map(McpSchema.Resource::uri).toList(), contains("file://greeting"));
        assertThat(client.listPrompts().prompts().stream().map(McpSchema.Prompt::name).toList(), contains("introduce"));
    }

    @Test
    void invokesSelfRegisteredToolAndResource() {
        var call = client.callTool(new McpSchema.CallToolRequest("greet", Map.of("name", "Alice")));
        assertThat(call.isError(), is(false));
        assertThat(((McpSchema.TextContent) call.content().getFirst()).text(), is("hello Alice"));

        var read = client.readResource(new McpSchema.ReadResourceRequest("file://greeting"));
        assertThat(((McpSchema.TextResourceContents) read.contents().getFirst()).text(), is("hello"));
    }

    @Test
    void invokesSelfRegisteredPrompt() {
        var prompt = client.getPrompt(new McpSchema.GetPromptRequest("introduce", Map.of("name", "Alice")));
        assertThat(((McpSchema.TextContent) prompt.messages().getFirst().content()).text(), is("meet Alice"));
    }

    @Test
    void completesSelfRegisteredPrompt() {
        var reference = new McpSchema.PromptReference("introduce");
        var argument = new McpSchema.CompleteRequest.CompleteArgument("name", "Alice");
        var result = client.completeCompletion(new McpSchema.CompleteRequest(reference, argument));
        assertThat(result.completion().values(), contains("Alice Smith"));
    }
}
