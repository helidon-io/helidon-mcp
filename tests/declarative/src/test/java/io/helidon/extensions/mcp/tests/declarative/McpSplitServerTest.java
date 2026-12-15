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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ServerTest
class McpSplitServerTest {
    private final int port;

    McpSplitServerTest(WebServer server) {
        port = server.port();
    }

    @ParameterizedTest
    @CsvSource({"split-server, local", "reverse-server, reverse"})
    void registersAndCallsHandlersOnOneServer(String serverName, String localResult) {
        try (McpSyncClient client = client("/" + serverName)) {
            assertThat(client.initialize().serverInfo().name(), is(serverName));

            var tools = client.listTools().tools();
            assertThat(tools.stream().map(McpSchema.Tool::name).toList(), containsInAnyOrder("local-update", "update", "note"));
            var update = tools.stream().filter(tool -> tool.name().equals("update")).findFirst().orElseThrow();
            assertThat(((Map<?, ?>) update.inputSchema().get("properties")).containsKey("entry"), is(true));
            assertThat(callTool(client, "local-update", Map.of()), is(localResult));
            assertThat(callTool(client, "note", Map.of("text", "from note")), is("from note"));
            assertThat(callTool(client, "update", Map.of("entry", Map.of("value", serverName))), is(serverName));

            var resources = client.listResources().resources();
            assertThat(resources.stream().map(McpSchema.Resource::uri).toList(),
                       containsInAnyOrder("file://split-state", "file://note"));
            assertThat(readResource(client, "file://split-state"), is(serverName));
            assertThat(readResource(client, "file://note"), is("note"));
            assertThat(readResource(client, "file://note/hello"), is("hello"));

            var prompts = client.listPrompts().prompts();
            assertThat(prompts.stream().map(McpSchema.Prompt::name).toList(), containsInAnyOrder("note-prompt", "state-prompt"));
            assertThat(prompt(client, "note-prompt"), is("note: hello"));
            assertThat(prompt(client, "state-prompt"), is(serverName + ": hello"));

            assertThat(complete(client, new McpSchema.PromptReference("state-prompt")), contains("prompt: he"));
            assertThat(complete(client, new McpSchema.ResourceReference("file://note/{text}")), contains(serverName + ": he"));
        }
    }

    @Test
    void splitHandlersAreUnavailableOnAnUnrelatedServer() {
        // This server has local components of all four kinds, but no links to the split handlers.
        try (McpSyncClient client = client("/mcp")) {
            assertThat(client.initialize().serverInfo().name(), is("mcp-weather-server"));
            assertThat(assertThrows(McpError.class, () -> callTool(client, "update", Map.of())).getJsonRpcError().code(),
                       is(-32602));
            assertThat(assertThrows(McpError.class, () -> readResource(client, "file://split-state")).getJsonRpcError().code(),
                       is(-32002));
            assertThat(assertThrows(McpError.class, () -> prompt(client, "state-prompt")).getJsonRpcError().code(), is(-32602));
            var promptRef = new McpSchema.PromptReference("state-prompt");
            var resourceRef = new McpSchema.ResourceReference("file://note/{text}");
            assertThat(assertThrows(McpError.class, () -> complete(client, promptRef)).getJsonRpcError().code(), is(-32602));
            assertThat(assertThrows(McpError.class, () -> complete(client, resourceRef)).getJsonRpcError().code(), is(-32602));
        }
    }

    private McpSyncClient client(String path) {
        return McpClient.sync(HttpClientSseClientTransport.builder("http://localhost:" + port)
                                      .sseEndpoint(path)
                                      .build())
                .build();
    }

    private static String prompt(McpSyncClient client, String name) {
        var result = client.getPrompt(new McpSchema.GetPromptRequest(name, Map.of("text", "hello")));
        return ((McpSchema.TextContent) result.messages().getFirst().content()).text();
    }

    private static List<String> complete(McpSyncClient client, McpSchema.CompleteReference reference) {
        var argument = new McpSchema.CompleteRequest.CompleteArgument("text", "he");
        return client.completeCompletion(new McpSchema.CompleteRequest(reference, argument)).completion().values();
    }

    private static String readResource(McpSyncClient client, String uri) {
        var read = client.readResource(new McpSchema.ReadResourceRequest(uri));
        return ((McpSchema.TextResourceContents) read.contents().getFirst()).text();
    }

    private static String callTool(McpSyncClient client, String name, Map<String, Object> args) {
        var call = client.callTool(new McpSchema.CallToolRequest(name, args));
        assertThat(call.isError(), is(false));
        return ((McpSchema.TextContent) call.content().getFirst()).text();
    }
}
