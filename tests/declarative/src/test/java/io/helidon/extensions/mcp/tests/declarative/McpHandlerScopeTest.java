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

import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.service.registry.Lookup;
import io.helidon.service.registry.Scopes;
import io.helidon.service.registry.Service;
import io.helidon.service.registry.ServiceRegistry;
import io.helidon.service.registry.ServiceRegistryManager;
import io.helidon.service.registry.Services;
import io.helidon.webserver.RequestScopeFeature;
import io.helidon.webserver.WebServer;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class McpHandlerScopeTest {
    private final ServiceRegistryManager manager = ServiceRegistryManager.create();
    private ServiceRegistry registry;
    private WebServer server;

    @BeforeEach
    void start() {
        registry = manager.registry();
        server = WebServer.builder()
                .host("127.0.0.1")
                .port(0)
                .addFeature(RequestScopeFeature.create(registry.supply(Scopes.class), true))
                .routing(routing -> routing
                        .addFeature(registry.get(McpHandlerScopeServer__McpServer.class))
                        .addFeature(registry.get(McpHandlerScopeServer_Standalone__McpServer.class))
                        .addFeature(registry.get(McpHandlerScopeServer_Second__McpServer.class)))
                .build()
                .start();
    }

    @AfterEach
    void stop() {
        try {
            if (server != null) {
                server.stop();
            }
        } finally {
            manager.shutdown();
        }
    }

    @Test
    void invokesDeclaredRequestOverload() {
        try (McpSyncClient client = client("/standalone-scope")) {
            client.initialize();
            assertThat(callTool(client, "general"), is("general"));
            assertThat(callTool(client, "specific"), is("specific"));
        }
    }

    @Test
    void independentLookupsDoNotShareEndpointState() {
        var consumer = registry.get(McpHandlerScopeServer.Consumer.class);
        assertNotSame(consumer.server, registry.get(McpHandlerScopeServer.Standalone.class));
        assertNotSame(registry.get(McpHandlerScopeServer.Second.class), registry.get(McpHandlerScopeServer.Second.class));
        assertThat(consumer.server.increment(), is("1"));
        try (McpSyncClient client = client("/standalone-scope")) {
            client.initialize();
            assertThat(callTool(client, "increment"), is("1"));
        }
    }

    @ParameterizedTest
    @ValueSource(classes = {McpHandlerScopeServer.Standalone.class, McpHandlerScopeServer.class})
    void retainsPerLookupServerStateAcrossToolAndResourceCalls(Class<?> serverType) {
        var services = registry.lookupServices(Lookup.create(serverType));
        assertThat(services.getFirst().scope(), is(Service.PerLookup.TYPE));
        try (McpSyncClient client = client(serverType.getAnnotation(Mcp.Path.class).value())) {
            client.initialize();
            assertThat(callTool(client, "increment"), is("1"));
            var read = client.readResource(new McpSchema.ReadResourceRequest("file://counter"));
            assertThat(((McpSchema.TextResourceContents) read.contents().getFirst()).text(), is("1"));
        }
    }

    @Test
    void sharesDefaultSingletonAcrossEndpointsInTheOwningRegistry() {
        var globalCounter = Services.get(McpHandlerScopeServer.SharedCounter.class);
        var localCounter = registry.get(McpHandlerScopeServer.SharedCounter.class);
        assertNotSame(globalCounter, localCounter);
        assertSame(localCounter, registry.get(McpHandlerScopeServer.SharedCounter.class));
        int originalGlobalCount = globalCounter.count();

        try (McpSyncClient first = client("/handler-scope"); McpSyncClient second = client("/shared-handler")) {
            first.initialize();
            second.initialize();
            assertThat(callTool(first, "shared-increment"), is("1"));
            assertThat(callTool(second, "shared-increment"), is("2"));
            assertThat(callTool(first, "shared-increment"), is("3"));
        }
        assertThat(localCounter.count(), is(3));
        assertThat(globalCounter.count(), is(originalGlobalCount));
    }

    @Test
    void resolvesExplicitRequestScopeDuringEachRequest() {
        var services = registry.lookupServices(Lookup.create(McpHandlerScopeServer.RequestCounter.class));
        assertThat(services.getFirst().scope(), is(Service.PerRequest.TYPE));
        try (McpSyncClient client = client("/handler-scope")) {
            client.initialize();
            assertThat(callTool(client, "request-increment"), is("1"));
            assertThat(callTool(client, "request-increment"), is("1"));
        }
    }

    private McpSyncClient client(String path) {
        return McpClient.sync(HttpClientSseClientTransport.builder("http://127.0.0.1:" + server.port())
                                      .sseEndpoint(path)
                                      .build())
                .build();
    }

    private static String callTool(McpSyncClient client, String name) {
        var result = client.callTool(new McpSchema.CallToolRequest(name, Map.of()));
        assertThat(result.isError(), is(false));
        return ((McpSchema.TextContent) result.content().getFirst()).text();
    }
}
