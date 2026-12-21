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

import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import io.helidon.common.Weighted;
import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.tests.declarative.model.ReservedOption;
import io.helidon.json.JsonArray;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonValue;
import io.helidon.json.binding.Json;
import io.helidon.json.schema.Schema;
import io.helidon.json.schema.spi.JsonSchemaProvider;
import io.helidon.service.registry.Service;
import io.helidon.service.registry.ServiceRegistryConfig;
import io.helidon.service.registry.ServiceRegistryException;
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
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Testing.Test(perMethod = true)
class McpSchemaProviderTest {
    private static volatile boolean deferredInitialized;

    @Test
    void discoversEnumNamesWithoutInitializingTheEnum() {
        var server = itemServer();

        JsonObject inputs = properties(listTools(server, "/item-inputs"), "deferred");

        JsonObject option = inputs.objectValue("option").orElseThrow();
        JsonArray expected = JsonArray.createStrings(List.of("READY"));
        assertAll(() -> assertThat(option.arrayValue("enum").orElseThrow(), is(expected)),
                  () -> assertThat(deferredInitialized, is(false)));
    }

    @Test
    void mergesProviderSchemaWithCompiledProperties() {
        var server = itemServer();
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{
                    "option":{"type":"string","enum":["READY"]},
                    "data":{"type":"object","title":"Hand-written input schema"},
                    "label":{"type":"string","description":"See @java.lang.String@"}
                },"required":["option","data"]}
                """).readJsonObject();

        JsonObject schema = inputSchema(listTools(server, "/item-inputs"), "mixed");

        assertThat(schema, is(expected));
    }

    @Test
    void keepsStandaloneObjectProvidersInline() {
        var server = itemServer();

        JsonObject inputs = properties(listTools(server, "/item-inputs"), "compare");

        JsonObject expected = JsonParser.create(new HandWrittenSchema().jsonSchema()).readJsonObject();
        assertAll(() -> assertThat(inputs.objectValue("first").orElseThrow(), is(expected)),
                  () -> assertThat(inputs.objectValue("second").orElseThrow(), is(expected)));
    }

    @Test
    void rejectsMissingProviderDuringStartup() {
        var server = serverBuilder();
        var manager = ServiceRegistryManager.create(ServiceRegistryConfig.builder().discoverServices(false).build());
        try {
            Services.registry(manager.registry());

            var failure = assertThrows(ServiceRegistryException.class, server::build);

            assertAll(() -> assertThat(failure.getMessage(), containsString(JsonSchemaProvider.class.getName())),
                      () -> assertThat(failure.getMessage(), containsString(Input.class.getCanonicalName())));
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
    void preservesLocalReferencesInAnonymousObjectItems() {
        var provider = new HandWrittenSchema() {
            @Override
            public String jsonSchema() {
                return """
                        {"$defs":{"Field":{"type":"string"}},"type":"object","properties":{"text":{"$ref":"#/$defs/Field"}}}
                        """;
            }
        };
        Services.addNamed(JsonSchemaProvider.class, Weighted.DEFAULT_WEIGHT + 1, provider, Input.class.getCanonicalName());

        JsonObject schema = inputSchema(listTools(itemServer(), "/item-inputs"), "describeAll");

        JsonObject items = schema.objectValue("properties").orElseThrow().objectValue("inputs").orElseThrow()
                .objectValue("items").orElseThrow();
        JsonObject definition = schema.objectValue("$defs").orElseThrow().objectValue("item0").orElseThrow();
        JsonObject expected = JsonParser.create(provider.jsonSchema()).readJsonObject();
        assertAll(() -> assertThat(items.stringValue("$ref").orElseThrow(), is("#/$defs/item0")),
                  () -> assertThat(URI.create(definition.stringValue("$id").orElseThrow()).isAbsolute(), is(true)),
                  () -> assertThat(JsonObject.builder().from(definition).unset("$id").build(), is(expected)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "#"})
    void sharesIdentifiedSchemaAcrossDifferentEnumTypes(String fragment) {
        Supplier<String> declared = () -> Services.firstNamed(JsonSchemaProvider.class,
                                                              McpEnumInputsServer.Deployment.class.getCanonicalName())
                .orElseThrow().jsonSchema();
        registerSchema(ReservedOption.class, () -> {
            JsonObject schema = JsonParser.create(declared.get()).readJsonObject();
            String id = schema.stringValue("$id").orElseThrow();
            return JsonObject.builder().from(schema).set("$id", id + fragment).build().toString();
        });

        JsonObject schema = inputSchema(listTools(itemServer(), "/item-inputs"), "modes");

        JsonObject properties = schema.objectValue("properties").orElseThrow();
        JsonObject definitions = schema.objectValue("$defs").orElseThrow();
        JsonObject expected = JsonParser.create(declared.get()).readJsonObject();
        JsonObject reference = JsonObject.builder().set("$ref", "#/$defs/enum0").build();
        assertAll(() -> assertThat(definitions.size(), is(1)),
                  () -> assertThat(definitions.objectValue("enum0").orElseThrow(), is(expected)),
                  () -> assertThat(properties.objectValue("mode").orElseThrow(), is(reference)),
                  () -> assertThat(properties.objectValue("fallbacks").orElseThrow().objectValue("items").orElseThrow(),
                                   is(reference)));
    }

    @Test
    void rejectsConflictingSchemasWithTheSameId() {
        registerSchema(ReservedOption.class, () -> """
                {"$id":"https://example.com/deployment","type":"string"}
                """);

        var failure = assertThrows(IllegalStateException.class, itemServer()::build);

        assertThat(failure.getMessage(), is("Conflicting tool input schemas for https://example.com/deployment"));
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
                    """,
            """
                    {"type":"object","const":{"environment":"PRODUCTION"}}
                    """
    })
    void preservesDeclaredSchemaForEnumScalarsAndItems(String declaredSchema) {
        JsonArray tools = toolsForDeploymentSchema(declaredSchema);
        JsonObject collectionSchema = inputSchema(tools, "deploymentList");
        JsonObject item = collectionSchema.objectValue("properties").orElseThrow()
                .objectValue("deployments").orElseThrow().objectValue("items").orElseThrow();
        JsonObject mixedSchema = inputSchema(tools, "deploymentPlan");
        JsonObject mixed = mixedSchema.objectValue("properties").orElseThrow();
        JsonObject scalar = mixed.objectValue("primary").orElseThrow();
        JsonObject alternatives = mixed.objectValue("alternatives").orElseThrow().objectValue("items").orElseThrow();

        JsonObject expected = JsonParser.create(declaredSchema).readJsonObject();
        JsonObject reference = JsonObject.builder().set("$ref", "#/$defs/enum0").build();
        JsonObject mixedDefinition = mixedSchema.objectValue("$defs").orElseThrow().objectValue("enum0").orElseThrow();
        assertAll(() -> assertThat(alternatives, is(reference)),
                  () -> assertThat(scalar, is(reference)));
        if (expected.containsKey("$id")) {
            assertThat(item, is(expected));
            assertThat(mixedDefinition, is(expected));
        } else {
            JsonObject collectionDefinition = collectionSchema.objectValue("$defs").orElseThrow()
                    .objectValue("enum0").orElseThrow();
            assertAll(() -> assertThat(item, is(reference)),
                      () -> assertThat(JsonObject.builder().from(collectionDefinition).unset("$id").build(), is(expected)),
                      () -> assertThat(JsonObject.builder().from(mixedDefinition).unset("$id").build(), is(expected)));
        }
    }

    @Test
    void preservesLocalReferencesInAnonymousScalarEnumSchemas() {
        JsonArray tools = toolsForDeploymentSchema("""
                {"$ref":"#/$defs/Name","$defs":{"Name":{"type":"string"}}}
                """);
        JsonObject schema = inputSchema(tools, "deployment");
        JsonObject property = schema.objectValue("properties").orElseThrow().objectValue("deployment").orElseThrow();
        assertThat(property.stringValue("$ref").orElseThrow(), is("#/$defs/enum0"));

        JsonObject definition = schema.objectValue("$defs").orElseThrow().objectValue("enum0").orElseThrow();
        JsonObject named = definition.objectValue("$defs").orElseThrow().objectValue("Name").orElseThrow();
        JsonArray expectedClause = JsonParser.create("[{\"$ref\":\"#/$defs/Name\"}]").readJsonArray();

        assertAll(() -> assertThat(definition.containsKey("$id"), is(true)),
                  () -> assertThat(definition.arrayValue("allOf").orElseThrow(), is(expectedClause)),
                  () -> assertThat(named.stringValue("type").orElseThrow(), is("string")));
    }

    @Test
    void preservesLocalReferencesInAnonymousEnumItemSchemas() {
        JsonArray tools = toolsForDeploymentSchema("""
                {"$ref":"#/$defs/Name","$defs":{"Name":{"type":"object","const":{"environment":"PRODUCTION"}}},
                 "allOf":[{"maxProperties":1}]}
                """);
        JsonObject schema = inputSchema(tools, "deploymentList");
        JsonObject items = schema.objectValue("properties").orElseThrow().objectValue("deployments").orElseThrow()
                .objectValue("items").orElseThrow();
        assertThat(items.stringValue("$ref").orElseThrow(), is("#/$defs/enum0"));

        JsonObject definition = schema.objectValue("$defs").orElseThrow().objectValue("enum0").orElseThrow();
        JsonObject namedSchema = definition.objectValue("$defs").orElseThrow().objectValue("Name").orElseThrow();
        JsonObject mixedDefinition = inputSchema(tools, "deploymentPlan").objectValue("$defs").orElseThrow()
                .objectValue("enum0").orElseThrow();
        JsonArray clauses = definition.arrayValue("allOf").orElseThrow();
        JsonArray expectedClauses = JsonParser.create("[{\"maxProperties\":1},{\"$ref\":\"#/$defs/Name\"}]").readJsonArray();
        String id = definition.stringValue("$id").orElseThrow();

        assertAll(() -> assertThat(URI.create(id).isAbsolute(), is(true)),
                  () -> assertThat(mixedDefinition.stringValue("$id").orElseThrow(), not(is(id))),
                  () -> assertThat(definition.containsKey("$ref"), is(false)),
                  () -> assertThat(clauses, is(expectedClauses)),
                  () -> assertThat(namedSchema.stringValue("type").orElseThrow(), is("object")),
                  () -> assertThat(namedSchema.objectValue("const").orElseThrow().stringValue("environment").orElseThrow(),
                                   is("PRODUCTION")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deployment", "deploymentList", "deploymentPlan"})
    void assignsAbsoluteIdToAnonymousEnumSchema(String toolName) {
        JsonArray tools = toolsForDeploymentSchema("{\"type\":\"string\"}");
        JsonObject definition = inputSchema(tools, toolName).objectValue("$defs").orElseThrow()
                .objectValue("enum0").orElseThrow();
        URI id = URI.create(definition.stringValue("$id").orElseThrow());

        assertThat("embedded schema has an absolute base URI", id.isAbsolute(), is(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deployment", "deploymentList"})
    void distinguishesResourceIdsForDifferentAnonymousSchemas(String toolName) {
        String template = """
                {"$ref":"/child.json","$defs":{"child":{"$id":"/child.json","const":"%s"}}}
                """;
        var declaredSchema = new AtomicReference<>(template.formatted("PRODUCTION"));
        registerDeploymentSchema(declaredSchema::get);
        JsonArray production = listDeploymentTools(deploymentServer());
        declaredSchema.set(template.formatted("DEVELOPMENT"));
        JsonArray development = listDeploymentTools(deploymentServer());
        JsonObject first = inputSchema(production, toolName).objectValue("$defs").orElseThrow()
                .objectValue("enum0").orElseThrow();
        JsonObject second = inputSchema(development, toolName).objectValue("$defs").orElseThrow()
                .objectValue("enum0").orElseThrow();
        JsonObject firstChild = first.objectValue("$defs").orElseThrow().objectValue("child").orElseThrow();
        JsonObject secondChild = second.objectValue("$defs").orElseThrow().objectValue("child").orElseThrow();
        URI firstId = URI.create(first.stringValue("$id").orElseThrow());
        URI secondId = URI.create(second.stringValue("$id").orElseThrow());
        URI firstChildId = firstId.resolve(firstChild.stringValue("$id").orElseThrow());
        URI secondChildId = secondId.resolve(secondChild.stringValue("$id").orElseThrow());

        assertAll(() -> assertThat(firstChild.stringValue("const").orElseThrow(), is("PRODUCTION")),
                  () -> assertThat(secondChild.stringValue("const").orElseThrow(), is("DEVELOPMENT")),
                  () -> assertThat(secondId, not(is(firstId))),
                  () -> assertThat(secondChildId, not(is(firstChildId))));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void handlesBooleanEnumItemSchemas(boolean allowed) {
        String declaredSchema = Boolean.toString(allowed);
        JsonArray tools = toolsForDeploymentSchema(declaredSchema);
        JsonObject first = properties(tools, "deploymentList").objectValue("deployments").orElseThrow();
        JsonObject repeated = properties(tools, "deploymentGroups").objectValue("fallback").orElseThrow();
        JsonObject mixed = properties(tools, "deploymentPlan").objectValue("alternatives").orElseThrow();

        JsonValue expectedItem = JsonParser.create(declaredSchema).readJsonValue();
        assertAll(() -> assertThat(first.value("items").orElseThrow(), is(expectedItem)),
                  () -> assertThat(repeated.value("items").orElseThrow(), is(expectedItem)),
                  () -> assertThat(mixed.value("items").orElseThrow(), is(expectedItem)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void publishesObjectSchemasForBooleanToolProperties(boolean allowed) {
        JsonArray tools = toolsForDeploymentSchema(Boolean.toString(allowed));
        JsonObject mixed = properties(tools, "deploymentPlan");
        JsonObject scalar = properties(tools, "deployment");

        JsonObject empty = JsonObject.empty();
        JsonValue expectedProperty = allowed ? empty : JsonObject.builder().set("not", empty).build();
        assertAll(() -> assertThat("standalone scalar", scalar.value("deployment").orElseThrow(), is(expectedProperty)),
                  () -> assertThat("mixed scalar", mixed.value("primary").orElseThrow(), is(expectedProperty)),
                  () -> assertThat("repeated mixed scalar", mixed.value("fallback").orElseThrow(), is(expectedProperty)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "[]", "null", "\"false\""})
    void rejectsInvalidSchemaRootDuringRegistration(String schema) {
        var failure = assertThrows(IllegalStateException.class, () -> toolsForDeploymentSchema(schema));

        assertThat(failure.getMessage(), is("Expected an object or boolean schema for "
                                                    + McpEnumInputsServer.Deployment.class.getCanonicalName()));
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
    void bindsOmittedAndExplicitNullForRequiredDeclaredEnum() {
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
                      () -> assertThat(omitted.booleanValue("isError").orElse(false), is(false)),
                      () -> assertThat(resultText(omitted), is("unspecified")));
        } finally {
            server.stop();
        }
    }

    @Test
    void bindsExplicitNullAsDeclaredEnumItem() {
        var server = deploymentServer("{\"type\":\"null\"}").build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
            JsonObject arguments = JsonParser.create("{\"deployments\":[null]}").readJsonObject();

            JsonObject result = callTool(client, "deploymentList", arguments);

            assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                      () -> assertThat(resultText(result), is("unspecified")));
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
        registerDeploymentSchema(() -> declaredSchema);
        return deploymentServer();
    }

    private static WebServerConfig.Builder deploymentServer() {
        return WebServer.builder().port(0).featuresDiscoverServices(false)
                .routing(routing -> routing.addFeature(new McpEnumInputsServer__McpServer()));
    }

    private static WebServerConfig.Builder itemServer() {
        return WebServer.builder().port(0).featuresDiscoverServices(false)
                .routing(routing -> routing.addFeature(new McpSchemaProviderTest_ItemTools__McpServer()));
    }

    private static void registerDeploymentSchema(Supplier<String> declaredSchema) {
        registerSchema(McpEnumInputsServer.Deployment.class, declaredSchema);
    }

    private static void registerSchema(Class<?> type, Supplier<String> declaredSchema) {
        var provider = new HandWrittenSchema() {
            @Override
            public Class<?> schemaClass() {
                return type;
            }

            @Override
            public String jsonSchema() {
                return declaredSchema.get();
            }
        };
        Services.addNamed(JsonSchemaProvider.class, Weighted.DEFAULT_WEIGHT + 2, provider,
                          provider.schemaClass().getCanonicalName());
    }

    private static JsonArray toolsForDeploymentSchema(String declaredSchema) {
        return listDeploymentTools(deploymentServer(declaredSchema));
    }

    private static JsonArray listDeploymentTools(WebServerConfig.Builder builder) {
        return listTools(builder, "/enum-inputs");
    }

    private static JsonArray listTools(WebServerConfig.Builder builder, String path) {
        var server = builder.build().start();
        try {
            var client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + path));
            try (var response = client.rpcMethod("tools/list").rpcId(1).submit()) {
                assertThat("tools/list error for " + path, response.error(), is(Optional.empty()));
                return response.result().orElseThrow().asJsonObject().arrayValue("tools").orElseThrow();
            }
        } finally {
            server.stop();
        }
    }

    private static JsonObject properties(JsonArray tools, String toolName) {
        return inputSchema(tools, toolName).objectValue("properties").orElseThrow();
    }

    private static JsonObject inputSchema(JsonArray tools, String toolName) {
        return tools.values().stream().map(JsonValue::asObject)
                .filter(tool -> tool.stringValue("name").orElseThrow().equals(toolName))
                .findFirst().orElseThrow()
                .objectValue("inputSchema").orElseThrow();
    }

    private static WebServerConfig.Builder serverBuilder() {
        var tools = new McpSchemaProviderTest_Tools__McpServer();
        return WebServer.builder().port(0).featuresDiscoverServices(false)
                .routing(routing -> routing.addFeature(tools));
    }

    enum Deferred {
        READY;

        static {
            deferredInitialized = true;
        }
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

    @Mcp.Server
    @Mcp.Stateless
    @Mcp.Path("/item-inputs")
    static class ItemTools {
        @Mcp.Tool("Describe an input with an option and label")
        String mixed(@Mcp.Required Deferred option,
                     @Mcp.Required Input data,
                     @Mcp.Description("See @java.lang.String@") String label) {
            return label + option.name() + data.text();
        }

        @Mcp.Tool("Compare inputs")
        String compare(Input first, Input second) {
            return first.equals(second) ? "same" : "different";
        }

        @Mcp.Tool("Report an option")
        String deferred(Deferred option) {
            return option.name();
        }

        @Mcp.Tool("Describe all inputs")
        String describeAll(List<Input> inputs) {
            return inputs.toString();
        }

        @Mcp.Tool("Choose a mode and fallbacks")
        String modes(McpEnumInputsServer.Deployment mode, List<ReservedOption> fallbacks) {
            return mode.name();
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
