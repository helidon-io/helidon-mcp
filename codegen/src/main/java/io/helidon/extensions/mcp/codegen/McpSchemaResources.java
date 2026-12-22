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

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.codegen.classmodel.ContentBuilder;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.json.JsonObject;

/**
 * Emits one resolver per server for the schemas supplied by the application's service registry.
 */
final class McpSchemaResources {
    private boolean providers;
    private boolean resources;
    private boolean shared;

    void resolve(ContentBuilder<?> target, String tool, JsonObject schema, JsonObject bindings, int references) {
        providers = true;
        resources |= references > 0;
        shared |= references > 1;

        var template = JsonObject.builder().from(schema).set("providers", bindings);
        if (references > 0) {
            template.set("scope", UUID.nameUUIDFromBytes(tool.getBytes(StandardCharsets.UTF_8)).toString());
        }
        if (references > 1) {
            template.set("shared", true);
        }
        target.addContent("resolveInputSchema(");
        McpToolInputSchema.literal(target, template.build().toString());
        target.addContent(")");
    }

    void addResolver(ClassModel.Builder server) {
        if (!providers) {
            return;
        }
        server.addMethod(this::resolveInputSchema);
        if (resources) {
            server.addMethod(McpSchemaResources::anonymousResource);
        }
    }

    private static void anonymousResource(Method.Builder method) {
        var jsonObject = TypeName.create(JsonObject.class);
        method.name("anonymousResource")
                .accessModifier(AccessModifier.PRIVATE)
                .isStatic(true)
                .returnType(jsonObject)
                .addParameter(param -> param.name("schema").type(jsonObject))
                .addParameter(param -> param.name("scope").type(TypeNames.STRING))
                .addContent("""
                    var bytes = (scope + schema).getBytes(@java.nio.charset.StandardCharsets@.UTF_8);
                    var id = "https://" + @java.util.UUID@.nameUUIDFromBytes(bytes) + ".mcp-schema.invalid/schema";
                    var resource = @io.helidon.json.JsonObject@.builder().from(schema).set("$id", id);
                    schema.value("$ref").ifPresent(ref -> {
                        var clauses = new @java.util.ArrayList@<>(schema.arrayValue("allOf")
                                .orElseGet(@io.helidon.json.JsonArray@::empty).values());
                        clauses.add(@io.helidon.json.JsonObject@.builder().set("$ref", ref).build());
                        resource.unset("$ref").set("allOf", @io.helidon.json.JsonArray@.create(clauses));
                    });
                    return resource.build();
                    """);
    }

    private void resolveInputSchema(Method.Builder method) {
        method.name("resolveInputSchema")
                .accessModifier(AccessModifier.PRIVATE)
                .isStatic(true)
                .returnType(TypeNames.STRING)
                .addParameter(param -> param.name("template").type(TypeNames.STRING))
                .addContent("""
                    var root = @io.helidon.json.JsonParser@.create(template).readJsonObject();
                    var bindings = root.objectValue("providers").orElseThrow();
                    var inputs = root.objectValue("properties").orElseThrow();
                    var properties = @io.helidon.json.JsonObject@.builder().from(inputs);
                    var result = @io.helidon.json.JsonObject@.builder().from(root).unset("providers");
                    """);
        if (resources) {
            method.addContent("""
                    result.unset("scope").unset("shared");
                    var definitions = @io.helidon.json.JsonObject@.builder();
                    """);
        }
        if (shared) {
            method.addContent("""
                    record Definition(@java.lang.String@ key, @io.helidon.json.JsonObject@ schema) { }
                    var byId = new @java.util.HashMap@<@java.lang.String@, Definition>();
                    """);
        }
        method.addContent("""
                for (var name : bindings.keysAsStrings()) {
                    var binding = bindings.objectValue(name).orElseThrow();
                    var provider = @io.helidon.service.registry.Services@.getNamed(
                            @io.helidon.json.schema.spi.JsonSchemaProvider@.class, name);
                    var value = @io.helidon.json.JsonParser@.create(provider.jsonSchema()).readJsonValue();
                    if (value instanceof @io.helidon.json.JsonObject@ schema) {
                        if (!schema.containsKey("$id") && schema.containsKey("$schema")) {
                            var dialect = schema.stringValue("$schema").orElseThrow();
                            if (!dialect.equals("https://json-schema.org/draft/2020-12/schema")
                                    && !dialect.equals("https://json-schema.org/draft/2020-12/schema#")) {
                                throw new @java.lang.IllegalStateException@(
                                        "Cannot embed anonymous schema with dialect " + dialect + " for " + name);
                            }
                            schema = @io.helidon.json.JsonObject@.builder().from(schema).unset("$schema").build();
                        }
                        value = schema;
                """);
        if (resources) {
            addResourceHandling(method);
        }
        method.addContent("""
                    } else if (!(value instanceof @io.helidon.json.JsonBoolean@)) {
                        throw new @java.lang.IllegalStateException@("Expected an object or boolean schema for " + name);
                    }
                    for (var input : binding.arrayValue("names").orElseThrow().values()) {
                        var property = input.asString().value();
                        var base = inputs.objectValue(property).orElseThrow();
                        if (base.containsKey("items")) {
                            var array = @io.helidon.json.JsonObject@.builder().from(base).set("items", value);
                            properties.set(property, array.build());
                        } else if (value instanceof @io.helidon.json.JsonBoolean@ allowed) {
                            var empty = @io.helidon.json.JsonObject@.empty();
                            properties.set(property, allowed.value()
                                    ? empty : @io.helidon.json.JsonObject@.builder().set("not", empty).build());
                        } else {
                            properties.set(property, value);
                        }
                    }
                }
                """);
        if (resources) {
            method.addContent("""
                    var defs = definitions.build();
                    if (defs.size() > 0) {
                        result.set("$defs", defs);
                    }
                    """);
        }
        method.addContentLine("return result.set(\"properties\", properties.build()).build().toString();");
    }

    private void addResourceHandling(Method.Builder method) {
        method.addContent("""
                        if (binding.containsKey("key")) {
                            var key = binding.stringValue("key").orElseThrow();
                            if (key.startsWith("enum")
                                    && schema.arrayValue("enum").filter(a -> a.size() == 0).isPresent()) {
                                schema = @io.helidon.json.JsonObject@.builder().from(schema).unset("enum")
                                        .set("not", @io.helidon.json.JsonObject@.empty()).build();
                                value = schema;
                            }
                            if (!schema.containsKey("$id") || root.booleanValue("shared").orElse(false)) {
                                if (!schema.containsKey("$id")) {
                                    var scope = root.stringValue("scope").orElseThrow() + "/" + key + "/";
                                    schema = anonymousResource(schema, scope);
                                }
                """);
        if (shared) {
            method.addContent("""
                                    var id = schema.stringValue("$id").orElseThrow();
                                    if (id.endsWith("#")) {
                                        id = id.substring(0, id.length() - 1);
                                        schema = @io.helidon.json.JsonObject@.builder()
                                                .from(schema).set("$id", id).build();
                                    }
                                    var previous = byId.putIfAbsent(id, new Definition(key, schema));
                                    if (previous != null) {
                                        if (!previous.schema().equals(schema)) {
                                            throw new @java.lang.IllegalStateException@(
                                                    "Conflicting tool input schemas for " + id);
                                        }
                                        key = previous.key();
                                    }
                    """);
        }
        method.addContent("""
                                definitions.set(key, schema);
                                value = @io.helidon.json.JsonObject@.builder().set("$ref", "#/$defs/" + key).build();
                            }
                        }
                """);
    }
}
