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
package io.helidon.extensions.mcp.codegen;

import java.io.IOException;
import java.io.StringWriter;

import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.JsonParser;

import org.junit.jupiter.api.Test;

import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_DESCRIPTION;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REQUIRED;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertAll;

class McpToolInputSchemaTest {
    @Test
    void compilesPrimitiveInputsInDeclarationOrder() {
        var schema = new McpToolInputSchema();
        schema.addPrimitive(input("query", String.class)
                                    .addAnnotation(Annotation.create(MCP_DESCRIPTION, "Search \"terms\"\nnext line"))
                                    .addAnnotation(Annotation.create(MCP_REQUIRED))
                                    .build());
        schema.addPrimitive(input("ids", long[].class).build());
        schema.addPrimitive(input("active", Boolean.class).build());
        schema.addPrimitive(input("threshold", double.class).addAnnotation(Annotation.create(MCP_REQUIRED)).build());
        schema.addPrimitive(input("weights", Float[].class).build());
        schema.addPrimitive(input("flags", boolean[].class).build());
        schema.addPrimitive(input("limit", Integer.class).build());
        var expected = JsonParser.create("""
                {"type":"object","properties":{
                    "query":{"type":"string","description":"Search \\"terms\\"\\nnext line"},
                    "ids":{"type":"array","items":{"type":"integer"}},
                    "active":{"type":"boolean"},
                    "threshold":{"type":"number"},
                    "weights":{"type":"array","items":{"type":"number"}},
                    "flags":{"type":"array","items":{"type":"boolean"}},
                    "limit":{"type":"integer"}
                },"required":["query","threshold"]}
                """).readJsonObject();

        var generated = schema.generate();

        assertThat(generated, is(expected));
    }

    @Test
    void emitsStaticInputsAsALiteralWithoutAResolver() throws IOException {
        var schema = new McpToolInputSchema();
        schema.addPrimitive(input("count", int.class).build());

        String source = render(schema);

        assertAll(() -> assertThat(source, containsString("inputSchema = \"{\\\"type\\\":\\\"object\\\"")),
                  () -> assertThat(source, not(containsString("resolveInputSchema"))),
                  () -> assertThat(source, not(containsString("JsonSchemaProvider"))));
    }

    @Test
    void splitsOversizedSchemaLiterals() throws IOException {
        var schema = new McpToolInputSchema();
        String description = "x".repeat(70_000);
        schema.addPrimitive(input("query", String.class)
                                    .addAnnotation(Annotation.create(MCP_DESCRIPTION, description))
                                    .build());

        String source = render(schema);

        assertAll(() -> assertThat(source, containsString("String.join(")),
                  () -> assertThat(source, not(containsString(description))));
    }

    @Test
    void qualifiesStringWhenApplicationTypeShadowsIt() throws IOException {
        var schema = new McpToolInputSchema();
        schema.addProvider(input("first", String[].class).build(), false);
        schema.addProvider(input("second", String[].class).build(), false);
        var model = ClassModel.builder().packageName("example").name("Generated");
        model.addField(field -> field.name("applicationValue").type(TypeName.create("example.String")));

        String source = render(schema, model);

        assertAll(() -> assertThat(source, containsString("record Definition(java.lang.String key,")),
                  () -> assertThat(source, containsString("HashMap<java.lang.String, Definition>")));
    }

    private static String render(McpToolInputSchema schema) throws IOException {
        return render(schema, ClassModel.builder().packageName("example").name("Generated"));
    }

    private static String render(McpToolInputSchema schema, ClassModel.Builder model) throws IOException {
        var resources = new McpSchemaResources();
        model.addField(field -> {
            field.name("inputSchema").type(String.class);
            schema.write(field, "example.Generated", resources);
        });
        resources.addResolver(model);
        var writer = new StringWriter();
        model.build().write(writer);
        return writer.toString();
    }

    private static TypedElementInfo.Builder input(String name, Class<?> type) {
        return TypedElementInfo.builder()
                .elementName(name)
                .typeName(TypeName.create(type))
                .kind(ElementKind.PARAMETER)
                .accessModifier(AccessModifier.PUBLIC);
    }
}
