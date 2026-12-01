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

import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.json.JsonObject;
import io.helidon.json.binding.Json;
import io.helidon.json.schema.Schema;
import io.helidon.json.schema.spi.JsonSchemaProvider;
import io.helidon.service.registry.Service;
import io.helidon.service.registry.ServiceRegistryConfig;
import io.helidon.service.registry.ServiceRegistryManager;
import io.helidon.service.registry.Services;
import io.helidon.testing.junit5.Testing;
import io.helidon.webclient.jsonrpc.JsonRpcClient;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.WebServerConfig;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testing.Test(perMethod = true)
class McpSchemaProviderTest {
    @Test
    void rejectsMissingProviderDuringStartup() {
        var server = serverBuilder();
        var manager = ServiceRegistryManager.create(ServiceRegistryConfig.builder().discoverServices(false).build());
        try {
            Services.registry(manager.registry());

            var failure = assertThrows(IllegalStateException.class, server::build);

            assertThat(failure.getMessage(), is("Missing tool input schema provider for " + Input.class.getCanonicalName()));
        } finally {
            manager.shutdown();
        }
    }

    @Test
    void listsSchemaFromHandWrittenProvider() {
        var server = serverBuilder().build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/custom-input"));
            try (var response = client.rpcMethod("tools/list").rpcId(1).submit()) {
                JsonObject tool = response.result().orElseThrow().asJsonObject().arrayValue("tools").orElseThrow()
                        .get(0).orElseThrow().asObject();
                JsonObject input = tool.objectValue("inputSchema").orElseThrow().objectValue("properties").orElseThrow()
                        .objectValue("input").orElseThrow();

                assertThat(input.stringValue("title").orElseThrow(), is("Hand-written input schema"));
            }
        } finally {
            server.stop();
        }
    }

    private static WebServerConfig.Builder serverBuilder() {
        var tools = new McpSchemaProviderTest_Tools__McpServer();
        return WebServer.builder().port(0).featuresDiscoverServices(false)
                .routing(routing -> routing.addFeature(tools));
    }

    @Json.Entity
    record Input(String text) {
    }

    @Mcp.Server
    @Mcp.Stateless
    @Mcp.Path("/custom-input")
    static class Tools {
        @Mcp.Tool("Describe an input")
        String describe(Input input) {
            return input.text();
        }
    }

    @Service.Singleton
    @Service.NamedByType(Input.class)
    static class HandWrittenSchema implements JsonSchemaProvider {
        @Override
        public Class<?> schemaClass() {
            return Input.class;
        }

        @Override
        public String jsonSchema() {
            return """
                    {"type":"object","title":"Hand-written input schema"}
                    """;
        }

        @Override
        public Schema schema() {
            return Schema.parse(jsonSchema());
        }
    }
}
