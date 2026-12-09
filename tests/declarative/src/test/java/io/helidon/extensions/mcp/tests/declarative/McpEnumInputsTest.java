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

import io.helidon.json.JsonArray;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonValue;
import io.helidon.jsonrpc.core.JsonRpcError;
import io.helidon.webclient.jsonrpc.JsonRpcClient;
import io.helidon.webclient.jsonrpc.JsonRpcClientResponse;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;

@ServerTest
class McpEnumInputsTest {
    private final JsonRpcClient client;

    McpEnumInputsTest(WebServer server) {
        client = JsonRpcClient.create(config -> config.baseUri("http://localhost:" + server.port() + "/enum-inputs"));
    }

    @Test
    void generatesSchemaForUnannotatedEnum() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{
                  "projectName":{"type":"string"},
                  "flavor":{"type":"string","description":"Choose \\"SE\\" or \\"MP\\"\\tby name","enum":["SE","MP"]}
                }}
                """).readJsonObject();

        JsonObject schema = schema("createProject");

        assertThat(schema, is(expected));
    }

    @Test
    void preservesRequiredEnumParameter() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{"flavor":{"type":"string","enum":["SE","MP"]}},
                 "required":["flavor"]}
                """).readJsonObject();

        JsonObject schema = schema("requiredFlavor");

        assertThat(schema, is(expected));
    }

    @Test
    void generatesSchemaForDependencyEnum() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{"day":{"type":"string",
                 "enum":["MONDAY","TUESDAY","WEDNESDAY","THURSDAY","FRIDAY","SATURDAY","SUNDAY"]}}}
                """).readJsonObject();

        JsonObject schema = schema("day");

        assertThat(schema, is(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"flavors", "flavorCollection"})
    void generatesSchemaForEnumCollection(String tool) {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{"flavors":{"type":"array","description":"Helidon flavors",
                 "items":{"type":"string","enum":["SE","MP"]}}}}
                """).readJsonObject();

        JsonObject schema = schema(tool);

        assertThat(schema, is(expected));
    }

    @Test
    void generatesSchemaForEnumArray() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{"flavors":{"type":"array","description":"Helidon flavors",
                 "items":{"type":"string","enum":["SE","MP"]}}}}
                """).readJsonObject();

        JsonObject schema = schema("flavorArray");

        assertThat(schema, is(expected));
    }

    @Test
    void generatesSchemaForEnumsWithoutConstants() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{
                  "option":{"type":"string","not":{}},
                  "options":{"type":"array","items":{"type":"string","not":{}}},
                  "reserved":{"type":"array","items":{"title":"Reserved option","type":"string","not":{}}}
                }}
                """).readJsonObject();

        JsonObject schema = schema("emptyOptions");

        assertThat(schema, is(expected));
    }

    @Test
    void acceptsOmittedEmptyEnumAndEmptyCollections() {
        JsonObject input = JsonParser.create("""
                {"options":[],"reserved":[]}
                """).readJsonObject();

        JsonObject result = call("emptyOptions", input);

        assertThat(text(result), is("unspecified,[],[]"));
    }

    @Test
    void embedsDeclaredSchemaWithoutResourceId() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","title":"Reserved option"}
                """).readJsonObject();

        JsonObject option = schema("reservedOption").objectValue("properties").orElseThrow()
                .objectValue("option").orElseThrow();

        assertThat(option, is(expected));
    }

    @Test
    void preservesExplicitEnumSchema() {
        JsonObject expected = JsonParser.create("""
                {"$schema":"https://json-schema.org/draft/2020-12/schema","$id":"https://example.com/deployment",
                 "type":"object","title":"Deployment environment","description":"Deployment target","maxProperties":1}
                """).readJsonObject();

        JsonObject deployment = schema("deployment").objectValue("properties").orElseThrow()
                .objectValue("deployment").orElseThrow();

        assertThat(deployment, is(expected));
    }

    @Test
    void distinguishesScalarAndCollectionEnumSchemas() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{
                  "primary":{"$schema":"https://json-schema.org/draft/2020-12/schema","$id":"https://example.com/deployment",
                             "type":"object","title":"Deployment environment",
                             "description":"Deployment target","maxProperties":1},
                  "alternatives":{"type":"array","items":{"type":"string","title":"Deployment environment",
                                                         "description":"Deployment target",
                                                         "enum":["DEVELOPMENT","PRODUCTION"]}},
                  "fallback":{"$ref":"https://example.com/deployment"}
                }}
                """).readJsonObject();

        JsonObject actual = schema("deploymentPlan");

        assertThat(actual, is(expected));
    }

    @Test
    void sharesIdentifiedSchemaAcrossEnumCollections() {
        JsonObject properties = schema("deploymentGroups").objectValue("properties").orElseThrow();
        JsonObject first = properties.objectValue("primary").orElseThrow().objectValue("items").orElseThrow();
        JsonObject second = properties.objectValue("fallback").orElseThrow().objectValue("items").orElseThrow();

        assertAll(() -> assertThat(first.stringValue("$id").orElseThrow(), is("https://example.com/deployment")),
                  () -> assertThat(second.containsKey("$id"), is(false)),
                  () -> assertThat(second.stringValue("$ref").orElseThrow(), is(first.stringValue("$id").orElseThrow())));
    }

    @Test
    void bindsScalarAndCollectionEnumInputs() {
        JsonObject input = JsonParser.create("""
                {"primary":{"environment":"DEVELOPMENT"},"alternatives":["PRODUCTION"]}
                """).readJsonObject();

        JsonObject result = call("deploymentPlan", input);

        assertThat(text(result), is("DEVELOPMENT:PRODUCTION"));
    }

    @Test
    void bindsExplicitEnumUsingRegisteredDeserializer() {
        JsonObject input = JsonParser.create("""
                {"deployment":{"environment":"PRODUCTION"}}
                """).readJsonObject();

        JsonObject result = call("deployment", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("PRODUCTION")));
    }

    @Test
    void reportsDeclaredEnumConversionError() {
        JsonObject input = JsonObject.builder().set("deployment", "PRODUCTION").build();

        JsonRpcError error = callError("deployment", input);

        assertThat(error.code(), is(JsonRpcError.INTERNAL_ERROR));
    }

    @Test
    void preservesNullFallbackForEnumWithDeclaredSchema() {
        JsonObject input = JsonParser.create("""
                {"deployment":null}
                """).readJsonObject();

        JsonObject result = call("deployment", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("unspecified")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deploymentList", "deploymentArray", "deploymentVarargs"})
    void preservesExplicitEnumItemSchema(String tool) {
        JsonObject items = schema(tool).objectValue("properties").orElseThrow()
                .objectValue("deployments").orElseThrow().objectValue("items").orElseThrow();

        assertAll(() -> assertThat(items.stringValue("title").orElseThrow(), is("Deployment environment")),
                  () -> assertThat(items.stringValue("$schema").orElseThrow(),
                                   is("https://json-schema.org/draft/2020-12/schema")),
                  () -> assertThat(items.stringValue("$id").orElseThrow(), is("https://example.com/deployment")),
                  () -> assertThat(items.stringValue("type").orElseThrow(), is("string")),
                  () -> assertThat(items.arrayValue("enum").orElseThrow(),
                                   is(JsonArray.createStrings(List.of("DEVELOPMENT", "PRODUCTION")))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"deploymentList", "deploymentArray", "deploymentVarargs"})
    void bindsDeploymentNames(String tool) {
        JsonObject input = JsonParser.create("""
                {"deployments":["PRODUCTION","DEVELOPMENT"]}
                """).readJsonObject();

        JsonObject result = call(tool, input);

        assertThat(text(result), is("PRODUCTION,DEVELOPMENT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SE", "MP"})
    void bindsEnumByConstantName(String flavor) {
        JsonObject input = JsonObject.builder().set("projectName", "example").set("flavor", flavor).build();

        JsonObject result = call("createProject", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("example:" + flavor)));
    }

    @Test
    void bindsDependencyEnum() {
        JsonObject input = JsonObject.builder().set("day", "MONDAY").build();

        JsonObject result = call("day", input);

        assertThat(text(result), is("MONDAY"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"flavors", "flavorCollection"})
    void bindsEnumCollection(String tool) {
        JsonObject input = JsonParser.create("""
                {"flavors":["MP","SE"]}
                """).readJsonObject();

        JsonObject result = call(tool, input);

        assertThat(text(result), is("MP,SE"));
    }

    @Test
    void bindsEmptyEnumList() {
        JsonObject input = JsonParser.create("""
                {"flavors":[]}
                """).readJsonObject();

        JsonObject result = call("flavors", input);

        assertThat(text(result), is(""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"flavors", "flavorCollection"})
    void preservesMissingEnumCollectionFallback(String tool) {
        JsonObject input = JsonObject.empty();

        JsonObject result = call(tool, input);

        assertThat(text(result), is(""));
    }

    @Test
    void bindsEnumArray() {
        JsonObject input = JsonParser.create("""
                {"flavors":["MP","SE","MP"]}
                """).readJsonObject();

        JsonObject result = call("flavorArray", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("MP,SE,MP")));
    }

    @Test
    void bindsEmptyEnumArray() {
        JsonObject input = JsonParser.create("""
                {"flavors":[]}
                """).readJsonObject();

        JsonObject result = call("flavorArray", input);

        assertThat(text(result), is(""));
    }

    @Test
    void preservesMissingEnumArrayFallback() {
        JsonObject input = JsonObject.empty();

        JsonObject result = call("flavorArray", input);

        assertThat(text(result), is("unspecified"));
    }

    @Test
    void rejectsNullEnumArray() {
        JsonObject input = JsonParser.create("""
                {"flavors":null}
                """).readJsonObject();

        assertCallError("flavorArray", input, "Expected an array of HelidonFlavor constant names");
    }

    @Test
    void rejectsUnknownEnumArrayValue() {
        JsonObject input = JsonParser.create("""
                {"flavors":["SE","UNKNOWN"]}
                """).readJsonObject();

        assertCallError("flavorArray", input, "Unknown HelidonFlavor constant: UNKNOWN");
    }

    @Test
    void preservesMissingEnumFallback() {
        JsonObject input = JsonObject.builder().set("projectName", "example").build();

        JsonObject result = call("createProject", input);

        assertThat(text(result), is("example:unspecified"));
    }

    @Test
    void rejectsNullEnum() {
        JsonObject input = JsonParser.create("""
                {"projectName":"example","flavor":null}
                """).readJsonObject();

        assertCallError("createProject", input, "Expected a string naming a HelidonFlavor constant");
    }

    @Test
    void rejectsUnknownEnumName() {
        JsonObject input = JsonObject.builder().set("projectName", "example").set("flavor", "UNKNOWN").build();

        assertCallError("createProject", input, "Unknown HelidonFlavor constant: UNKNOWN");
    }

    @Test
    void rejectsNullEnumList() {
        JsonObject input = JsonParser.create("""
                {"flavors":null}
                """).readJsonObject();

        assertCallError("flavors", input, "Expected an array of HelidonFlavor constant names");
    }

    @ParameterizedTest
    @ValueSource(strings = {"flavors", "flavorArray"})
    void rejectsNullEnumItem(String tool) {
        JsonObject input = JsonParser.create("""
                {"flavors":["SE",null]}
                """).readJsonObject();

        assertCallError(tool, input, "Expected a string naming a HelidonFlavor constant");
    }

    @Test
    void rejectsMissingRequiredEnum() {
        JsonObject input = JsonObject.empty();

        JsonObject result = call("requiredFlavor", input);

        assertToolError(result, "Invalid argument 'flavor': Value is required");
    }

    @Test
    void distinguishesMissingRequiredEnumListFromAnEmptyList() {
        JsonObject emptyList = JsonObject.builder().set("flavors", JsonArray.empty()).build();

        JsonObject omitted = call("requiredFlavors", JsonObject.empty());
        JsonObject supplied = call("requiredFlavors", emptyList);

        assertToolError(omitted, "Invalid argument 'flavors': Value is required");
        assertAll(() -> assertThat(supplied.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(supplied), is("")));
    }

    private static void assertToolError(JsonObject result, String message) {
        assertAll(() -> assertThat(result.booleanValue("isError").orElseThrow(), is(true)),
                  () -> assertThat(text(result), is(message)));
    }

    private static String text(JsonObject result) {
        return result.arrayValue("content").orElseThrow().get(0).orElseThrow().asObject().stringValue("text").orElseThrow();
    }

    private JsonObject call(String tool, JsonObject arguments) {
        try (var response = submitCall(tool, arguments)) {
            return response.result().orElseThrow().asJsonObject();
        }
    }

    private void assertCallError(String tool, JsonObject arguments, String message) {
        JsonRpcError error = callError(tool, arguments);
        assertAll(() -> assertThat(error.code(), is(JsonRpcError.INTERNAL_ERROR)),
                  () -> assertThat(error.message(), is(message)));
    }

    private JsonRpcError callError(String tool, JsonObject arguments) {
        try (var response = submitCall(tool, arguments)) {
            return response.error().orElseThrow(() -> new AssertionError("Expected a JSON-RPC error for tool " + tool));
        }
    }

    private JsonRpcClientResponse submitCall(String tool, JsonObject arguments) {
        return client.rpcMethod("tools/call")
                .rpcId(1)
                .param("name", tool)
                .param("arguments", arguments)
                .submit();
    }

    private JsonObject schema(String toolName) {
        try (var response = client.rpcMethod("tools/list").rpcId(1).submit()) {
            return response.result().orElseThrow().asJsonObject().arrayValue("tools").orElseThrow().values().stream()
                    .map(JsonValue::asObject)
                    .filter(tool -> tool.stringValue("name").orElseThrow().equals(toolName))
                    .findFirst().orElseThrow()
                    .objectValue("inputSchema").orElseThrow();
        }
    }
}
