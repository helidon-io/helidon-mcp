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
class McpCrossPackageRegistrationTest {
    private final int port;
    @AutoClose
    private final McpSyncClient client;

    McpCrossPackageRegistrationTest(WebServer server) {
        port = server.port();
        client = McpClient.sync(HttpClientSseClientTransport.builder("http://localhost:" + port)
                                        .sseEndpoint("/package-registration")
                                        .build())
                .build();
        client.initialize();
    }

    @Test
    void discoversLocalAndExternalMethodsOnOneEndpoint() {
        assertThat(client.getServerInfo().name(), is("package-registration"));
        var tools = client.listTools().tools();
        assertThat(tools.stream().map(McpSchema.Tool::name).toList(), containsInAnyOrder("local-update", "update", "note"));
        var update = tools.stream().filter(tool -> tool.name().equals("update")).findFirst().orElseThrow();
        assertThat(((Map<?, ?>) update.inputSchema().get("properties")).containsKey("entry"), is(true));

        var resources = client.listResources().resources();
        assertThat(resources.stream().map(McpSchema.Resource::uri).toList(),
                   containsInAnyOrder("file://split-state", "file://note"));
        var prompts = client.listPrompts().prompts();
        assertThat(prompts.stream().map(McpSchema.Prompt::name).toList(), containsInAnyOrder("note-prompt", "state-prompt"));
    }

    @Test
    void routesSameNamedJavaMethodsToTheirDeclaringClasses() {
        var local = client.callTool(new McpSchema.CallToolRequest("local-update", Map.of()));
        assertThat(local.isError(), is(false));
        assertThat(((McpSchema.TextContent) local.content().getFirst()).text(), is("local"));

        var arguments = Map.<String, Object>of("entry", Map.of("value", "external"));
        var external = client.callTool(new McpSchema.CallToolRequest("update", arguments));
        assertThat(external.isError(), is(false));
        assertThat(((McpSchema.TextContent) external.content().getFirst()).text(), is("external"));
    }

    @Test
    void sharesInjectedStateBetweenToolAndResource() {
        var arguments = Map.<String, Object>of("entry", Map.of("value", "updated"));
        var call = client.callTool(new McpSchema.CallToolRequest("update", arguments));
        assertThat(call.isError(), is(false));

        var resource = client.readResource(new McpSchema.ReadResourceRequest("file://split-state"));
        assertThat(((McpSchema.TextResourceContents) resource.contents().getFirst()).text(), is("updated"));
    }

    @Test
    void usesInjectedStateInPromptAndTemplateCompletion() {
        var arguments = Map.<String, Object>of("entry", Map.of("value", "shared"));
        var call = client.callTool(new McpSchema.CallToolRequest("update", arguments));
        assertThat(call.isError(), is(false));

        var prompt = client.getPrompt(new McpSchema.GetPromptRequest("state-prompt", Map.of("text", "hello")));
        assertThat(((McpSchema.TextContent) prompt.messages().getFirst().content()).text(), is("shared: hello"));

        var reference = new McpSchema.ResourceReference("file://note/{text}");
        var argument = new McpSchema.CompleteRequest.CompleteArgument("text", "he");
        var result = client.completeCompletion(new McpSchema.CompleteRequest(reference, argument));
        assertThat(result.completion().values(), contains("shared: he"));
    }

    @Test
    void unrelatedEndpointCannotInvokeRegisteredHandlers() {
        var transport = HttpClientSseClientTransport.builder("http://localhost:" + port).sseEndpoint("/mcp").build();
        try (var other = McpClient.sync(transport).build()) {
            assertThat(other.initialize().serverInfo().name(), is("mcp-weather-server"));
            assertThat(other.listTools().tools().stream().noneMatch(tool -> tool.name().equals("update")), is(true));
            var tool = new McpSchema.CallToolRequest("update", Map.of("entry", Map.of("value", "external")));
            var read = new McpSchema.ReadResourceRequest("file://split-state");
            var prompt = new McpSchema.GetPromptRequest("state-prompt", Map.of("text", "hello"));
            assertThat(assertThrows(McpError.class, () -> other.callTool(tool)).getJsonRpcError().code(), is(-32602));
            assertThat(assertThrows(McpError.class, () -> other.readResource(read)).getJsonRpcError().code(), is(-32002));
            assertThat(assertThrows(McpError.class, () -> other.getPrompt(prompt)).getJsonRpcError().code(), is(-32602));

            var argument = new McpSchema.CompleteRequest.CompleteArgument("text", "he");
            var promptRef = new McpSchema.PromptReference("state-prompt");
            var resourceRef = new McpSchema.ResourceReference("file://note/{text}");
            var completePrompt = new McpSchema.CompleteRequest(promptRef, argument);
            var completeResource = new McpSchema.CompleteRequest(resourceRef, argument);
            assertThat(assertThrows(McpError.class, () -> other.completeCompletion(completePrompt)).getJsonRpcError().code(),
                       is(-32602));
            assertThat(assertThrows(McpError.class, () -> other.completeCompletion(completeResource)).getJsonRpcError().code(),
                       is(-32602));
        }
    }
}
