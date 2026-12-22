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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import io.helidon.common.GenericType;
import io.helidon.extensions.mcp.server.McpServerFeature;
import io.helidon.extensions.mcp.server.McpToolResult;
import io.helidon.json.JsonException;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonValue;
import io.helidon.webclient.jsonrpc.JsonRpcClient;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.http.HttpRouting;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpRoute;

import io.modelcontextprotocol.json.schema.JsonSchemaValidator;
import io.modelcontextprotocol.json.schema.jackson3.DefaultJsonSchemaValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ServerTest
@Isolated("Other servers also read the named note schema during setup while these tests temporarily replace it")
class McpOptionalInputsTest {
    private static final JsonSchemaValidator SCHEMA_VALIDATOR = new DefaultJsonSchemaValidator();

    private final int port;

    McpOptionalInputsTest(WebServer server) {
        port = server.port();
    }

    @SetUpRoute
    static void routing(HttpRouting.Builder routing) {
        McpOptionalInputsServer delegate = new McpOptionalInputsServer();
        routing.addFeature(McpServerFeature.builder()
                                   .path("/imperative-optional-inputs")
                                   .stateless(true)
                                   .addTool(tool -> tool.name("update")
                                           .description("Update a note with optional values")
                                           .schema("""
                                                   {"type":"object","properties":{"id":{"type":"string"},
                                                   "title":{"anyOf":[{"type":"string"},{"type":"null"}]},
                                                   "limit":{"anyOf":[{"type":"integer"},{"type":"null"}]},
                                                   "enabled":{"anyOf":[{"type":"boolean"},{"type":"null"}]}},
                                                   "required":["id"]}
                                                   """)
                                           .tool(request -> McpToolResult.create(delegate.update(
                                                   request.arguments().get("id").asString().orElseThrow(),
                                                   request.arguments().get("title").asString().asOptional(),
                                                   request.arguments().get("limit").asInteger().asOptional(),
                                                   request.arguments().get("enabled").asBoolean().asOptional()))))
                                   .addTool(tool -> tool.name("collection")
                                           .description("Read an optional collection")
                                           .schema("""
                                                   {"type":"object","properties":{"values":{
                                                   "anyOf":[{"type":"array","items":{"type":"string"}},
                                                   {"type":"null"}]}}}
                                                   """)
                                           .tool(request -> McpToolResult.create(delegate.collection(
                                                   request.arguments().get("values")
                                                           .as(new GenericType<List<String>>() { }).asOptional()))))
                                   .addTool(tool -> tool.name("object")
                                           .description("Read an optional object")
                                           .schema("""
                                                   {"type":"object","properties":{"note":{"anyOf":[{"type":"object",
                                                   "properties":{"title":{"type":"string"}}},{"type":"null"}]}}}
                                                   """)
                                           .tool(request -> McpToolResult.create(delegate.object(
                                                   request.arguments().get("note")
                                                           .as(McpOptionalInputsServer.Note.class).asOptional())))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void usesDefaultsForMissingOptionalArguments(String path) {
        JsonObject input = JsonObject.builder().set("id", "1").build();

        JsonObject result = call(path, "update", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("1|keep|20|true")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void preservesExplicitEmptyZeroAndFalse(String path) {
        JsonObject input = JsonParser.create("""
                {"id":"1","title":"","limit":0,"enabled":false}
                """).readJsonObject();

        JsonObject result = call(path, "update", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("1|set[]|0|false")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsSuppliedOptionalArguments(String path) {
        JsonObject input = JsonParser.create("""
                {"id":"1","title":"new","limit":5,"enabled":true}
                """).readJsonObject();

        JsonObject result = call(path, "update", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("1|set[new]|5|true")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void usesDefaultsForNullOptionalArguments(String path) {
        JsonObject input = JsonParser.create("""
                {"id":"1","title":null,"limit":null,"enabled":null}
                """).readJsonObject();

        JsonObject result = call(path, "update", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("1|keep|20|true")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsMissingOptionalCollection(String path) {
        JsonObject input = JsonObject.empty();

        JsonObject result = call(path, "collection", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("missing")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void preservesEmptyOptionalCollection(String path) {
        JsonObject input = JsonParser.create("""
                {"values":[]}
                """).readJsonObject();

        JsonObject result = call(path, "collection", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("[]")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsSuppliedOptionalCollection(String path) {
        JsonObject input = JsonParser.create("""
                {"values":["a","b"]}
                """).readJsonObject();

        JsonObject result = call(path, "collection", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("[a, b]")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsNullOptionalCollection(String path) {
        JsonObject input = JsonParser.create("""
                {"values":null}
                """).readJsonObject();

        JsonObject result = call(path, "collection", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("missing")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsMissingOptionalObject(String path) {
        JsonObject input = JsonObject.empty();

        JsonObject result = call(path, "object", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("missing")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsSuppliedOptionalObject(String path) {
        JsonObject input = JsonParser.create("""
                {"note":{"title":"new"}}
                """).readJsonObject();

        JsonObject result = call(path, "object", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("new")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void bindsNullOptionalObject(String path) {
        JsonObject input = JsonParser.create("""
                {"note":null}
                """).readJsonObject();

        JsonObject result = call(path, "object", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElse(false), is(false)),
                  () -> assertThat(text(result), is("missing")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/optional-inputs", "/imperative-optional-inputs"})
    void handlesOmittedArgumentsObject(String path) {
        JsonRpcClient client = client(path);

        try (var response = client.rpcMethod("tools/call").rpcId(1).param("name", "collection").submit()) {
            JsonObject result = response.result().orElseThrow().asJsonObject();

            assertThat(text(result), is("missing"));
        }
    }

    @Test
    void preservesLegacyFallbacks() {
        JsonObject result = call("/optional-inputs", "legacy", JsonObject.empty());

        assertThat(text(result), is("[]|false|null|[]|null"));
    }

    @Test
    void bindsMissingOptionalNumbers() {
        JsonObject result = call("/optional-inputs", "numbers", JsonObject.empty());

        assertThat(text(result), is("missing|missing|missing|missing|missing"));
    }

    @Test
    void bindsSuppliedOptionalNumbers() {
        JsonObject input = JsonParser.create("""
                {"small":1,"medium":2,"large":3,"decimal":4.5,"precise":6.5}
                """).readJsonObject();

        JsonObject result = call("/optional-inputs", "numbers", input);

        assertThat(text(result), is("1|2|3|4.5|6.5"));
    }

    @ParameterizedTest
    @CsvSource({
            "small,-129,false", "small,-128,true", "small,127,true", "small,128,false",
            "small,1.0,true", "small,1.5,false",
            "medium,-32769,false", "medium,-32768,true", "medium,32767,true", "medium,32768,false",
            "large,-9223372036854775809,false", "large,-9223372036854775808,true",
            "large,9223372036854775807,true", "large,9223372036854775808,false"
    })
    void validatesOptionalIntegerRanges(String name, String value, boolean valid) {
        String arguments = "{\"" + name + "\":" + value + "}";
        var validation = validate("numbers", arguments);
        JsonObject result = call("/optional-inputs", "numbers", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(valid)),
                  () -> assertThat(text(result), result.booleanValue("isError").orElseThrow(), is(!valid)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[[-128,127]] | false", "[[1.0]] | false", "[] | false", "[[128]] | true", "[[1.5]] | true",
            "[[null]] | true", "[1] | true"
    })
    void validatesNestedByteArguments(String rows, boolean error) {
        String arguments = "{\"rows\":" + rows + "}";
        var validation = validate("byteRows", arguments);
        JsonObject result = call("/optional-inputs", "byteRows", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(!error)),
                  () -> assertThat(text(result), result.booleanValue("isError").orElseThrow(), is(error)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[120000,10000]", "[1.2e5,1e4]"})
    void bindsIntegralListValuesExactly(String values) {
        String arguments = "{\"values\":" + values + "}";
        var validation = validate("integers", arguments);
        JsonObject result = call("/optional-inputs", "integers", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(true)),
                  () -> assertThat(text(result), is("[120000, 10000]")));
    }

    @ParameterizedTest
    @CsvSource({
            "decimal,3.4028235e38,true", "decimal,-3.4028235e38,true",
            "decimal,1e39,false", "decimal,-1e39,false",
            "decimal,340282356779733661637539395458142568447,true",
            "decimal,340282356779733661637539395458142568448,false",
            "precise,1.7976931348623157e308,true", "precise,-1.7976931348623157e308,true",
            "precise,1e309,false", "precise,-1e309,false"
    })
    void acceptsOnlyFiniteFloatingPointConversions(String name, String number, boolean valid) {
        String arguments = "{\"" + name + "\":" + number + "}";
        var validation = validate("numbers", arguments);
        JsonObject result = call("/optional-inputs", "numbers", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(valid)),
                  () -> assertThat(text(result), result.booleanValue("isError").orElseThrow(), is(!valid)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void enforcesExactDoubleMaximum(int offset) {
        BigDecimal value = new BigDecimal(Double.MAX_VALUE).add(BigDecimal.valueOf(offset));
        String arguments = "{\"precise\":" + value.toPlainString() + "}";
        var validation = validate("numbers", arguments);
        JsonObject result = call("/optional-inputs", "numbers", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(offset == 0)),
                  () -> assertThat(text(result), result.booleanValue("isError").orElseThrow(), is(offset != 0)));
    }

    @Test
    void generatesSchemasForWrappedTypes() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{"id":{"type":"string"},
                "title":{"description":"New title","anyOf":[{"type":"string"},{"type":"null"}]},
                "limit":{"anyOf":[{"type":"integer","minimum":-2147483648,"maximum":2147483647},{"type":"null"}]},
                "enabled":{"anyOf":[{"type":"boolean"},{"type":"null"}]}},"required":["id"]}
                """).readJsonObject();

        JsonObject schema = schema("update");

        assertThat(schema, is(expected));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{} | missing", "{\"values\":null} | missing", "{\"values\":[]} | []",
            "{\"values\":[\"first\",\"second\"]} | [first, second]"
    })
    void bindsDeclaredCollection(String arguments, String expected) {
        var validation = validate("declaredCollection", arguments);
        JsonObject result = call("/optional-inputs", "declaredCollection", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(true)),
                  () -> assertThat(text(result), is(expected)));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"[true,false,true] | true", "[\"false\"] | false"})
    void bindsOnlyJsonBooleanItems(String values, boolean valid) {
        String arguments = "{\"values\":" + values + "}";
        var validation = validate("flags", arguments);
        JsonObject result = call("/optional-inputs", "flags", JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.errorMessage(), validation.valid(), is(valid)),
                  () -> assertThat(result.booleanValue("isError").orElseThrow(), is(!valid)),
                  () -> assertThat(text(result), valid ? is("2") : containsString("'values'")));
    }

    @Test
    void bindsNestedCollectionShapesWithDeclaredElementTypes() {
        var input = JsonParser.create("{\"rows\":[[1.2e5],[],[7,7]]}").readJsonObject();

        JsonObject result = call("/optional-inputs", "collectionRows", input);

        assertThat(text(result), is("[[120000], [], [7, 7]]"));
    }

    @Test
    void generatesSchemaForOptionalCollection() {
        JsonObject expected = JsonParser.create("""
                {"type":"object","properties":{"values":{"anyOf":[
                {"type":"array","items":{"type":"string"}},{"type":"null"}]}}}
                """).readJsonObject();

        JsonObject schema = schema("collection");

        assertThat(schema, is(expected));
    }

    @Test
    void generatesSchemaForOptionalObject() {
        JsonObject schema = schema("object");

        JsonObject note = schema.objectValue("properties").orElseThrow().objectValue("note").orElseThrow()
                .arrayValue("anyOf").orElseThrow().get(0).orElseThrow().asObject();

        assertAll(() -> assertThat(note.stringValue("type").orElseThrow(), is("object")),
                  () -> assertThat(note.objectValue("properties").orElseThrow().objectValue("title").orElseThrow()
                                           .stringValue("type").orElseThrow(), is("string")),
                  () -> assertThat(schema.containsKey("required"), is(false)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/conflicting-input-schemas", "/fragment-conflict"})
    void rejectsDistinctSchemasClaimingTheSameId(String path) {
        try (var response = client(path).rpcMethod("tools/list").rpcId(1).submit()) {
            assertThat(response.error().orElseThrow().message(),
                       containsString("Conflicting tool input schemas for urn:helidon:test:conflict"));
        }
    }

    @Test
    void referencesEquivalentSchemasWithAndWithoutAnEmptyFragment() {
        JsonObject properties = schema("equivalentNotes").objectValue("properties").orElseThrow();
        JsonObject first = properties.objectValue("first").orElseThrow();
        JsonObject second = properties.objectValue("second").orElseThrow();

        assertAll(() -> assertThat(first.stringValue("$id").orElseThrow(), is("urn:helidon:test:conflict")),
                  () -> assertThat(first.objectValue("properties").orElseThrow().containsKey("title"), is(true)),
                  () -> assertThat(second, is(JsonObject.builder().set("$ref", "urn:helidon:test:conflict").build())));
    }

    @Test
    void embedsAnonymousEntitySchemasAtBothInputPositions() {
        var note = schema("object").objectValue("properties").orElseThrow().objectValue("note").orElseThrow()
                .arrayValue("anyOf").orElseThrow().get(0).orElseThrow().asObject();
        var item = schema("notes").objectValue("properties").orElseThrow().objectValue("notes").orElseThrow()
                .arrayValue("anyOf").orElseThrow().get(0).orElseThrow().asObject().objectValue("items").orElseThrow()
                .arrayValue("allOf").orElseThrow().get(0).orElseThrow().asObject();

        assertAll(() -> assertThat(note.containsKey("$schema"), is(false)),
                  () -> assertThat(item.containsKey("$schema"), is(false)),
                  () -> assertThat(item, is(note)));
    }

    @Test
    void preservesReservedArgumentNames() {
        JsonObject input = JsonParser.create("""
                {"request":"client request","delegate":"client delegate","argument0":"client argument","requestValue":"value"}
                """).readJsonObject();

        JsonObject result = call("/optional-inputs", "reservedNames", input);

        assertThat(text(result), is("client request|client delegate|client argument|value|reservedNames"));
    }

    @Test
    void bindsMissingArgumentsWithReservedNames() {
        JsonObject input = JsonObject.empty();

        JsonObject result = call("/optional-inputs", "reservedNames", input);

        assertThat(text(result), is("missing|missing|||reservedNames"));
    }

    @Test
    void preservesReservedNamesInSchema() {
        JsonObject schema = schema("reservedNames");

        var names = schema.objectValue("properties").orElseThrow().keysAsStrings();

        assertThat(names, containsInAnyOrder("request", "delegate", "argument0", "requestValue"));
    }

    @Test
    void bindsOptionalObjectList() {
        JsonObject input = JsonParser.create("""
                {"notes":[{"title":"first"},{"title":"second"}]}
                """).readJsonObject();

        JsonObject result = call("/optional-inputs", "notes", input);

        assertThat(text(result), is("first,second"));
    }

    @Test
    void bindsEmptyOptionalObjectList() {
        JsonObject input = JsonParser.create("""
                {"notes":[]}
                """).readJsonObject();

        JsonObject result = call("/optional-inputs", "notes", input);

        assertThat(text(result), is(""));
    }

    @Test
    void bindsMissingOptionalObjectList() {
        JsonObject input = JsonObject.empty();

        JsonObject result = call("/optional-inputs", "notes", input);

        assertThat(text(result), is("missing"));
    }

    @Test
    void bindsNullOptionalObjectList() {
        JsonObject input = JsonParser.create("""
                {"notes":null}
                """).readJsonObject();

        JsonObject result = call("/optional-inputs", "notes", input);

        assertThat(text(result), is("missing"));
    }

    @Test
    void acceptsOmittedOptionalArgumentsInSchema() {
        String arguments = """
                {"id":"1"}
                """;

        var validation = validate("update", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void acceptsNullOptionalArgumentsInSchema() {
        String arguments = """
                {"id":"1","title":null,"limit":null,"enabled":null}
                """;

        var validation = validate("update", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "update | title   | 42", "update  | enabled | 42",
            "numbers | decimal | true", "numbers | precise | true"
    })
    void reportsToolErrorForWrongScalarType(String tool, String name, String value) {
        JsonObject arguments = JsonParser.create("{\"id\":\"1\",\"" + name + "\":" + value + "}").readJsonObject();

        JsonObject result = call("/optional-inputs", tool, arguments);

        assertAll(() -> assertThat(result.booleanValue("isError").orElseThrow(), is(true)),
                  () -> assertThat(text(result), containsString("'" + name + "'")));
    }

    @Test
    void rejectsWrongOptionalArgumentTypeInSchema() {
        String arguments = """
                {"id":"1","title":42}
                """;

        var validation = validate("update", arguments);

        assertThat(validation.valid(), is(false));
    }

    @ParameterizedTest
    @CsvSource({"collection,values", "notes,notes", "namedNotes,notes"})
    void rejectsNullItemInPresentList(String tool, String name) {
        String arguments = "{\"" + name + "\":[null]}";

        var validation = validate(tool, arguments);
        JsonObject result = call("/optional-inputs", tool, JsonParser.create(arguments).readJsonObject());

        assertAll(() -> assertThat(validation.valid(), is(false)),
                  () -> assertThat(result.booleanValue("isError").orElseThrow(), is(true)),
                  () -> assertThat(text(result), containsString("'" + name + "'")));
    }

    @Test
    void rejectsNullEntityInsideNestedListInSchema() {
        String arguments = """
                {"rows":[[null]]}
                """;

        var validation = validate("namedNotes", arguments);

        assertThat(validation.valid(), is(false));
    }

    @Test
    void acceptsNonNullEntitiesFromNullableProviderInSchema() {
        String arguments = """
                {"notes":[{"title":"first"}],"rows":[[{"title":"second"}]]}
                """;

        var validation = validate("namedNotes", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void acceptsNullOptionalCollectionInSchema() {
        String arguments = """
                {"values":null}
                """;

        var validation = validate("collection", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void acceptsNullOptionalObjectInSchema() {
        String arguments = """
                {"note":null}
                """;

        var validation = validate("object", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void acceptsOptionalObjectListInSchema() {
        String arguments = """
                {"notes":[{"title":"first"},{"title":"second"}]}
                """;

        var validation = validate("notes", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void acceptsNullOptionalObjectListInSchema() {
        String arguments = """
                {"notes":null}
                """;

        var validation = validate("notes", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void rejectsWrongOptionalObjectListItemInSchema() {
        String arguments = """
                {"notes":["not an object"]}
                """;

        var validation = validate("notes", arguments);

        assertThat(validation.valid(), is(false));
    }

    @Test
    void rejectsMissingRequiredOptionalArgument() {
        JsonObject result = call("/optional-inputs", "requiredOptional", JsonObject.empty());

        assertAll(() -> assertThat(result.booleanValue("isError").orElseThrow(), is(true)),
                  () -> assertThat(text(result), is("Missing required argument: title")));
    }

    @Test
    void bindsExplicitNullRequiredOptionalArgument() {
        JsonObject input = JsonParser.create("{\"title\":null}").readJsonObject();

        JsonObject result = call("/optional-inputs", "requiredOptional", input);

        assertAll(() -> assertThat(result.booleanValue("isError").orElseThrow(), is(false)),
                  () -> assertThat(text(result), is("missing")));
    }

    @Test
    void acceptsNullRequiredOptionalArgumentInSchema() {
        String arguments = """
                {"title":null}
                """;

        var validation = validate("requiredOptional", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(true));
    }

    @Test
    void rejectsMissingRequiredOptionalArgumentInSchema() {
        String arguments = "{}";

        var validation = validate("requiredOptional", arguments);

        assertThat(validation.valid(), is(false));
    }

    @Test
    void preservesNonOptionalSchemaTypes() {
        String arguments = """
                {"title":null}
                """;

        var validation = validate("legacy", arguments);

        assertThat(validation.valid(), is(false));
    }

    @Test
    void preservesSpecialCharactersInOptionalParameterDescription() {
        JsonObject properties = schema("describedTitle").objectValue("properties").orElseThrow();

        String description = properties.objectValue("title").orElseThrow().stringValue("description").orElseThrow();

        assertThat(description, is("Use \"auto\" for C:\\notes.\nOtherwise supply a title."));
    }

    @Test
    void generatesSchemasForExternalNoteAndListItems() {
        JsonObject properties = schema("externalNotes").objectValue("properties").orElseThrow();

        JsonObject note = properties.objectValue("note").orElseThrow()
                .arrayValue("anyOf").orElseThrow().get(0).orElseThrow().asObject();
        JsonObject list = properties.objectValue("notes").orElseThrow()
                .arrayValue("anyOf").orElseThrow().get(0).orElseThrow().asObject();

        assertAll(() -> assertThat(note.stringValue("$id").orElseThrow(), is("urn:helidon:test:external-note")),
                  () -> assertThat(note.objectValue("properties").orElseThrow().objectValue("title").orElseThrow()
                                           .stringValue("type").orElseThrow(), is("string")),
                  () -> assertThat(list.stringValue("type").orElseThrow(), is("array")),
                  () -> assertThat(list.objectValue("items").orElseThrow().arrayValue("allOf").orElseThrow()
                                           .get(0).orElseThrow().asObject().stringValue("$ref").orElseThrow(),
                                   is("urn:helidon:test:external-note")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"notes\":[{\"title\":\"note\"}]} | true",
            "{\"notes\":[42]} | false"
    })
    void validatesRepeatedEmbeddedEntitySchema(String arguments, boolean valid) {
        var validation = validate("externalNotes", arguments);

        assertThat(validation.errorMessage(), validation.valid(), is(valid));
    }

    @Test
    void rejectsMalformedInputSchemaDuringSetup() {
        var server = new McpOptionalInputsServer__McpServer();
        var routing = HttpRouting.builder();
        String original = McpOptionalInputsServer.NoteSchemaProvider.schemaText;
        try {
            McpOptionalInputsServer.NoteSchemaProvider.schemaText = "{invalid}";

            assertThrows(JsonException.class, () -> server.setup(routing));
        } finally {
            McpOptionalInputsServer.NoteSchemaProvider.schemaText = original;
        }
    }

    @Test
    void reflectsProviderChangeToBooleanSchemaAfterListingTools() {
        String original = McpOptionalInputsServer.NoteSchemaProvider.schemaText;
        schema("namedNote");
        try {
            McpOptionalInputsServer.NoteSchemaProvider.schemaText = "false";

            JsonValue note = schema("namedNote").objectValue("properties").orElseThrow().objectValue("note").orElseThrow()
                    .arrayValue("anyOf").orElseThrow().get(0).orElseThrow();

            assertThat(note.asBoolean().value(), is(false));
        } finally {
            McpOptionalInputsServer.NoteSchemaProvider.schemaText = original;
        }
    }

    @Test
    void usesSchemaProviderRegisteredForEntityType() {
        var valid = validate("namedNote", "{\"note\":{\"title\":\"entry\"}}");
        var invalid = validate("namedNote", "{\"note\":{\"title\":\"\"}}");

        assertAll(() -> assertThat(valid.errorMessage(), valid.valid(), is(true)),
                  () -> assertThat(invalid.valid(), is(false)));
    }

    @Test
    void bindsOptionalExternalNoteAndListItems() {
        JsonObject input = JsonParser.create("""
                {"note":{"title":"first"},"notes":[{"title":"second"},{"title":"third"}]}
                """).readJsonObject();

        JsonObject result = call("/optional-inputs", "externalNotes", input);

        assertThat(text(result), is("first|second,third"));
    }

    private static String text(JsonObject result) {
        return result.arrayValue("content").orElseThrow().get(0).orElseThrow().asObject().stringValue("text").orElseThrow();
    }

    private JsonSchemaValidator.ValidationResponse validate(String tool, String arguments) {
        Map<String, Object> inputSchema = JsonMapper.shared()
                .readValue(schema(tool).toString(), new TypeReference<Map<String, Object>>() { });
        return SCHEMA_VALIDATOR.validate(inputSchema, arguments);
    }

    private JsonObject call(String path, String tool, JsonObject arguments) {
        try (var response = client(path).rpcMethod("tools/call")
                .rpcId(1)
                .param("name", tool)
                .param("arguments", arguments)
                .submit()) {
            return response.result().orElseThrow().asJsonObject();
        }
    }

    private JsonObject schema(String toolName) {
        try (var response = client("/optional-inputs").rpcMethod("tools/list").rpcId(1).submit()) {
            return response.result().orElseThrow().asJsonObject().arrayValue("tools").orElseThrow().values().stream()
                    .map(JsonValue::asObject)
                    .filter(tool -> tool.stringValue("name").orElseThrow().equals(toolName))
                    .findFirst().orElseThrow()
                    .objectValue("inputSchema").orElseThrow();
        }
    }

    private JsonRpcClient client(String path) {
        return JsonRpcClient.create(config -> config.baseUri("http://localhost:" + port + path));
    }
}
