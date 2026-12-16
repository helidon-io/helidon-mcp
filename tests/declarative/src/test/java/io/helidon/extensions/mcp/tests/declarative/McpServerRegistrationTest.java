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
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ServerTest
class McpServerRegistrationTest {
    @AutoClose
    private final McpSyncClient client;

    McpServerRegistrationTest(WebServer server) {
        client = McpClient.sync(HttpClientSseClientTransport.builder("http://localhost:" + server.port())
                                        .sseEndpoint("/server-registration")
                                        .build())
                .build();
        client.initialize();
    }

    @Test
    void exposesBothHandlersOnOneEndpoint() {
        assertThat(client.getServerInfo().name(), is("server-registration"));
        var tools = client.listTools().tools();
        assertThat(tools.stream().map(McpSchema.Tool::name).toList(),
                   containsInAnyOrder("find-by-title", "find-by-id", "boxed-id", "available", "boxed-available", "match"));
        assertThat(client.listPrompts().prompts().stream().map(McpSchema.Prompt::name).toList(), contains("recommend"));
        var templates = client.listResourceTemplates().resourceTemplates();
        assertThat(templates.stream().map(McpSchema.ResourceTemplate::uriTemplate).toList(), contains("book://{title}"));
    }

    @Test
    void invokesOverloadedToolsByPublishedName() {
        var byTitle = client.callTool(new McpSchema.CallToolRequest("find-by-title", Map.of("title", "Helidon")));
        assertThat(byTitle.isError(), is(false));
        assertThat(((McpSchema.TextContent) byTitle.content().getFirst()).text(), is("book: Helidon"));

        var byId = client.callTool(new McpSchema.CallToolRequest("find-by-id", Map.of("id", 42)));
        assertThat(byId.isError(), is(false));
        assertThat(((McpSchema.TextContent) byId.content().getFirst()).text(), is("book #42"));

        var boxed = client.callTool(new McpSchema.CallToolRequest("boxed-id", Map.of("id", 42)));
        assertThat(((McpSchema.TextContent) boxed.content().getFirst()).text(), is("boxed #42"));
    }

    @Test
    void distinguishesBooleanOverloads() {
        var primitive = client.callTool(new McpSchema.CallToolRequest("available", Map.of("available", true)));
        var boxed = client.callTool(new McpSchema.CallToolRequest("boxed-available", Map.of("available", true)));
        assertThat(((McpSchema.TextContent) primitive.content().getFirst()).text(), is("boolean:true"));
        assertThat(((McpSchema.TextContent) boxed.content().getFirst()).text(), is("Boolean:true"));
    }

    @Test
    void convertsBothListArguments() {
        var args = Map.<String, Object>of("titles", List.of("Helidon"), "ids", List.of(42));
        var result = client.callTool(new McpSchema.CallToolRequest("match", args));
        assertThat(((McpSchema.TextContent) result.content().getFirst()).text(), is("[Helidon]:[42]"));
    }

    @Test
    void handlesMissingAndEmptyLists() {
        var result = client.callTool(new McpSchema.CallToolRequest("match", Map.of("ids", List.of())));
        assertThat(((McpSchema.TextContent) result.content().getFirst()).text(), is("[]:[]"));
    }

    @Test
    void rejectsInvalidListElement() {
        var request = new McpSchema.CallToolRequest("match", Map.of("ids", List.of("bad")));
        assertThat(assertThrows(McpError.class, () -> client.callTool(request)).getJsonRpcError().code(), is(-32603));
    }

    @Test
    void readsBookByTitle() {
        var read = client.readResource(new McpSchema.ReadResourceRequest("book://Helidon"));
        assertThat(((McpSchema.TextResourceContents) read.contents().getFirst()).text(), is("Helidon"));
    }

    @Test
    void invokesPromptOnSuggestions() {
        var prompt = client.getPrompt(new McpSchema.GetPromptRequest("recommend", Map.of("title", "Helidon")));
        assertThat(((McpSchema.TextContent) prompt.messages().getFirst().content()).text(), is("read: Helidon"));
    }

    @Test
    void completesTemplateDeclaredByAnotherHandler() {
        var reference = new McpSchema.ResourceReference("book://{title}");
        var argument = new McpSchema.CompleteRequest.CompleteArgument("title", "new");
        var result = client.completeCompletion(new McpSchema.CompleteRequest(reference, argument));
        assertThat(result.completion().values(), contains("new book"));
    }
}
