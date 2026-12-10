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
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;

@ServerTest
class McpSplitServerTest {
    private final int port;

    McpSplitServerTest(WebServer server) {
        port = server.port();
    }

    @Test
    void registersAndCallsHandlersOnOneServer() {
        try (McpSyncClient client = McpClient.sync(HttpClientSseClientTransport.builder("http://localhost:" + port)
                                                          .sseEndpoint("/split-server")
                                                          .build())
                .build()) {
            assertThat(client.initialize().serverInfo().name(), is("split-server"));

            var tools = client.listTools().tools();
            assertThat(tools.stream().map(McpSchema.Tool::name).toList(), containsInAnyOrder("local-update", "update"));
            var update = tools.stream().filter(tool -> tool.name().equals("update")).findFirst().orElseThrow();
            assertThat(((Map<?, ?>) update.inputSchema().get("properties")).containsKey("entry"), is(true));
            assertThat(callTool(client, "local-update", Map.of()), is("local"));
            assertThat(callTool(client, "update", Map.of("entry", Map.of("value", "from tool"))), is("from tool"));

            var resources = client.listResources().resources();
            assertThat(resources.stream().map(McpSchema.Resource::uri).toList(), contains("file://split-state"));
            var read = client.readResource(new McpSchema.ReadResourceRequest("file://split-state"));
            assertThat(((McpSchema.TextResourceContents) read.contents().getFirst()).text(), is("from tool"));
        }
    }

    private static String callTool(McpSyncClient client, String name, Map<String, Object> args) {
        var call = client.callTool(new McpSchema.CallToolRequest(name, args));
        assertThat(call.isError(), is(false));
        return ((McpSchema.TextContent) call.content().getFirst()).text();
    }
}
