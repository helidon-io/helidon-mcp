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
import java.util.concurrent.atomic.AtomicInteger;

import io.helidon.common.Weighted;
import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.json.JsonArray;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonValue;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;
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

    @Test
    void rendersDeclaredSchemaOncePerToolInstance() {
        var reads = new AtomicInteger();
        var provider = new HandWrittenSchema() {
            @Override
            public String jsonSchema() {
                reads.incrementAndGet();
                return super.jsonSchema();
            }
        };
        Services.addNamed(JsonSchemaProvider.class, Weighted.DEFAULT_WEIGHT + 1, provider, Input.class.getCanonicalName());
        var server = serverBuilder().build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/custom-input"));
            for (int i = 0; i < 2; i++) {
                try (var response = client.rpcMethod("tools/list").rpcId(i + 1).submit()) {
                    JsonArray tools = response.result().orElseThrow().asJsonObject().arrayValue("tools").orElseThrow();
                    assertThat(properties(tools, "describe").objectValue("input").orElseThrow()
                                       .stringValue("title").orElseThrow(), is("Hand-written input schema"));
                }
            }
            assertThat(reads.get(), is(1));
        } finally {
            server.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
                    {"$id":"https://example.com/names","type":"string","enum":["dev","prod"],"minLength":2,
                     "title":"Environment","$ref":"#/$defs/name","$defs":{"name":{"type":"string","pattern":"^(dev|prod)$"}}}
                    """,
            """
                    {"type":"string","enum":["dev","prod"],"minLength":2,"title":"Environment",
                     "allOf":[{"pattern":"^(dev|prod)$"}]}
                    """
    })
    void distinguishesMixedEnumItemsFromCollectionOnlyProviderSchemas(String declaredSchema) {
        JsonArray tools = toolsForDeploymentSchema(declaredSchema);
        JsonObject item = properties(tools, "deploymentList")
                .objectValue("deployments").orElseThrow().objectValue("items").orElseThrow();
        JsonObject mixed = properties(tools, "deploymentPlan");
        JsonObject scalar = mixed.objectValue("primary").orElseThrow();
        JsonObject alternatives = mixed.objectValue("alternatives").orElseThrow().objectValue("items").orElseThrow();

        JsonObject expectedItem = JsonParser.create("""
                {"type":"string","enum":["DEVELOPMENT","PRODUCTION"],"minLength":2,"title":"Environment"}
                """).readJsonObject();
        JsonObject expectedScalar = JsonParser.create(declaredSchema).readJsonObject();
        JsonObject expectedCollectionOnly = JsonObject.builder().from(expectedScalar)
                .set("enum", expectedItem.arrayValue("enum").orElseThrow())
                .build();
        assertAll(() -> assertThat(item, is(expectedCollectionOnly)),
                  () -> assertThat(alternatives, is(expectedItem)),
                  () -> assertThat(scalar, is(expectedScalar)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void handlesBooleanEnumItemSchemas(boolean allowed) {
        JsonArray tools = toolsForDeploymentSchema(Boolean.toString(allowed));
        JsonObject first = properties(tools, "deploymentList").objectValue("deployments").orElseThrow();
        JsonObject repeated = properties(tools, "deploymentGroups").objectValue("fallback").orElseThrow();
        JsonObject.Builder expected = JsonObject.builder().set("type", "string")
                .setStrings("enum", List.of("DEVELOPMENT", "PRODUCTION"));
        if (!allowed) {
            expected.set("not", JsonObject.empty());
        }

        JsonObject expectedItem = expected.build();
        assertAll(() -> assertThat(first.value("items").orElseThrow(), is(expectedItem)),
                  () -> assertThat(repeated.value("items").orElseThrow(), is(expectedItem)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "[]", "null", "\"false\""})
    void rejectsInvalidSchemaRootDuringRegistration(String schema) {
        var failure = assertThrows(IllegalStateException.class, () -> toolsForDeploymentSchema(schema));

        assertThat(failure.getMessage(), is("Expected an object or boolean schema for "
                                                    + McpEnumInputsServer.Deployment.class.getCanonicalName()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"^[^]+$", "^[A&&PRODUCTION]+$", "^PR(O)DUCTI\\1N$"})
    void acceptsEnumNamesMatchingEcmaScriptPatterns(String pattern) {
        String schema = JsonObject.builder().set("type", "string").set("pattern", pattern).build().toString();
        var server = deploymentServer(schema).build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject arguments = JsonParser.create("{\"deployments\":[\"PRODUCTION\"]}").readJsonObject();

            JsonObject result = callTool(client, "deploymentList", arguments);

            assertThat(resultText(result), is("PRODUCTION"));
        } finally {
            server.stop();
        }
    }

    @Test
    void rejectsUnresolvedProviderReferencesDuringRegistration() {
        String schema = """
                {"type":"string","$ref":"https://example.invalid/external"}
                """;

        var error = assertThrows(IllegalArgumentException.class, () -> deploymentServer(schema).build());

        assertThat(error.getMessage(), containsString("Cannot validate"));
    }

    @Test
    void rejectsAnonymousProviderWithAnIncompatibleDialectDuringRegistration() {
        String schema = """
                {"$schema":"http://json-schema.org/draft-04/schema#","minimum":0,"exclusiveMinimum":true}
                """;

        var failure = assertThrows(IllegalStateException.class, () -> toolsForDeploymentSchema(schema));

        assertThat(failure.getMessage(), is("Cannot embed anonymous schema with dialect http://json-schema.org/draft-04/schema#"
                                                    + " for " + McpEnumInputsServer.Deployment.class.getCanonicalName()));
    }

    @Test
    void distinguishesRequiredNullFromMissingDeclaredEnum() {
        var server = deploymentServer("""
                {"type":"null"}
                """).build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject arguments = JsonParser.create("{\"primary\":null}").readJsonObject();
            JsonObject supplied = callTool(client, "requiredDeployment", arguments);
            JsonObject omitted = callTool(client, "requiredDeployment", JsonObject.empty());

            assertAll(() -> assertThat(supplied.booleanValue("isError").orElse(false), is(false)),
                      () -> assertThat(resultText(supplied), is("unspecified")),
                      () -> assertThat(omitted.booleanValue("isError").orElseThrow(), is(true)),
                      () -> assertThat(resultText(omitted), is("Invalid argument 'primary': Value is required")));
        } finally {
            server.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"deploymentList", "deploymentArray", "deploymentVarargs"})
    void rejectsNamesExcludedByThePublishedItemSchema(String tool) {
        var server = deploymentServer("""
                {"type":"string","enum":["PRODUCTION"],"pattern":"^PROD"}
                """).build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject invalid = JsonParser.create("""
                    {"deployments":["DEVELOPMENT"]}
                    """).readJsonObject();
            JsonObject valid = JsonParser.create("""
                    {"deployments":["PRODUCTION"]}
                    """).readJsonObject();

            JsonObject rejected = callTool(client, tool, invalid);
            JsonObject accepted = callTool(client, tool, valid);

            assertAll(() -> assertThat(resultText(accepted), is("PRODUCTION")),
                      () -> assertThat(resultText(rejected), is("Invalid argument 'deployments': "
                                                                       + "Value excluded by the item schema: DEVELOPMENT")),
                      () -> assertThat(rejected.booleanValue("isError").orElse(false), is(true)));
        } finally {
            server.stop();
        }
    }

    @Test
    void validatesReferencesInTheFullToolSchema() {
        var server = deploymentServer("""
                {"$id":"https://example.com/names","type":"string","$defs":{"name":{"pattern":"^PRO"}},
                 "allOf":[{"$ref":"#/$defs/name"}]}
                """).build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject invalid = JsonParser.create("""
                    {"primary":[],"fallback":["DEVELOPMENT"]}
                    """).readJsonObject();
            JsonObject valid = JsonParser.create("""
                    {"primary":["PRODUCTION"],"fallback":["PRODUCTION"]}
                    """).readJsonObject();
            JsonObject mixed = JsonParser.create("""
                    {"alternatives":["DEVELOPMENT"]}
                    """).readJsonObject();

            JsonObject rejected = callTool(client, "deploymentGroups", invalid);
            JsonObject accepted = callTool(client, "deploymentGroups", valid);
            JsonObject independent = callTool(client, "deploymentPlan", mixed);

            assertAll(() -> assertThat(rejected.booleanValue("isError").orElse(false), is(true)),
                      () -> assertThat(resultText(accepted), is("PRODUCTION:PRODUCTION")),
                      () -> assertThat(resultText(independent), is("unspecified:DEVELOPMENT")));
        } finally {
            server.stop();
        }
    }

    @Test
    void validatesFalseItemSchemaWithoutRejectingEmptyCollections() {
        var server = deploymentServer("false").build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject nonEmpty = JsonParser.create("{\"deployments\":[\"PRODUCTION\"]}").readJsonObject();
            JsonObject empty = JsonParser.create("{\"deployments\":[]}").readJsonObject();

            JsonObject rejected = callTool(client, "deploymentList", nonEmpty);
            JsonObject accepted = callTool(client, "deploymentList", empty);

            assertAll(() -> assertThat(rejected.booleanValue("isError").orElse(false), is(true)),
                      () -> assertThat(resultText(accepted), is("")));
        } finally {
            server.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"type\":\"object\"}",
            """
                    {"$id":"https://example.com/object","$defs":{"value":{"type":"object"}},"$ref":"#/$defs/value"}
                    """
    })
    void rejectsExplicitNullForNonNullableRequiredScalar(String schema) {
        var server = deploymentServer(schema).build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject arguments = JsonParser.create("{\"primary\":null}").readJsonObject();

            JsonObject result = callTool(client, "requiredDeployment", arguments);

            assertThat(result.booleanValue("isError").orElse(false), is(true));
        } finally {
            server.stop();
        }
    }

    private static JsonObject callTool(JsonRpcClient client, String name, JsonObject arguments) {
        try (var response = client.rpcMethod("tools/call")
                .rpcId(1)
                .param("name", name)
                .param("arguments", arguments)
                .submit()) {
            return response.result().orElseThrow().asJsonObject();
        }
    }

    private static String resultText(JsonObject result) {
        return result.arrayValue("content").orElseThrow().get(0).orElseThrow().asObject().stringValue("text").orElseThrow();
    }

    private static WebServerConfig.Builder deploymentServer(String declaredSchema) {
        var provider = new HandWrittenSchema() {
            @Override
            public Class<?> schemaClass() {
                return McpEnumInputsServer.Deployment.class;
            }

            @Override
            public String jsonSchema() {
                return declaredSchema;
            }
        };
        Services.addNamed(JsonSchemaProvider.class, Weighted.DEFAULT_WEIGHT + 1, provider,
                          provider.schemaClass().getCanonicalName());
        return WebServer.builder().port(0).featuresDiscoverServices(false)
                .routing(routing -> routing.addFeature(new McpEnumInputsServer__McpServer()));
    }

    private static JsonArray toolsForDeploymentSchema(String declaredSchema) {
        var server = deploymentServer(declaredSchema).build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            try (var response = client.rpcMethod("tools/list").rpcId(1).submit()) {
                return response.result().orElseThrow().asJsonObject().arrayValue("tools").orElseThrow();
            }
        } finally {
            server.stop();
        }
    }

    private static JsonObject properties(JsonArray tools, String toolName) {
        return tools.values().stream().map(JsonValue::asObject)
                .filter(tool -> tool.stringValue("name").orElseThrow().equals(toolName))
                .findFirst().orElseThrow()
                .objectValue("inputSchema").orElseThrow().objectValue("properties").orElseThrow();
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
