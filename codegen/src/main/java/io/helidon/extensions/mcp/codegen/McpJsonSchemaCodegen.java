/*
 * Copyright (c) 2025, 2026 Oracle and/or its affiliates.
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.classmodel.InnerClass;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.JsonArray;
import io.helidon.json.JsonBoolean;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonString;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getDescription;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isCollection;
import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA;
import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA_PROVIDER;
import static io.helidon.extensions.mcp.codegen.McpTypes.SERVICES;

/**
 * Generates the input schema and provider fields for a declarative tool.
 */
class McpJsonSchemaCodegen {
    // A class-file string constant can hold at most 65,535 modified UTF-8 bytes.
    // Each UTF-16 code unit uses at most three bytes.
    private static final int SCHEMA_LITERAL_CHARS = 16_000;

    private final CodegenContext context;
    private final InnerClass.Builder tool;
    private final UUID toolSchemaId;
    private final Map<TypeName, String> providerFields = new HashMap<>();
    private final Map<TypeName, String> resourceSchemas = new LinkedHashMap<>();

    McpJsonSchemaCodegen(CodegenContext context, InnerClass.Builder tool, String toolClassName) {
        this.context = context;
        this.tool = tool;
        this.toolSchemaId = UUID.nameUUIDFromBytes(toolClassName.getBytes(StandardCharsets.UTF_8));
    }

    void addSchemaMethodBody(Method.Builder method, List<TypedElementInfo> fields, List<String> required) {
        addResourceSchemas(method, fields);
        method.addContentLine("var builder = new StringBuilder();");
        method.addContentLine("builder.append(\"{\");");
        method.addContentLine("builder.append(\"\\\"type\\\": \\\"object\\\", \\\"properties\\\": {\");");

        int n = fields.size();
        for (int i = 0; i < n; i++) {
            TypedElementInfo field = fields.get(i);
            addPropertySchema(method, field);
            if (i < n - 1) {
                method.addContentLine("builder.append(\", \");");
            }
        }
        method.addContentLine("builder.append(\"}\");");
        if (!required.isEmpty()) {
            method.addContentLine("builder.append(\", \\\"required\\\": [\");");
            int m = required.size();
            for (int i = 0; i < m; i++) {
                method.addContent("builder.append(\"\\\"")
                        .addContent(required.get(i))
                        .addContentLine("\\\"\");");
                if (i < m - 1) {
                    method.addContentLine("builder.append(\", \");");
                }
            }
            method.addContentLine("builder.append(\"]\");");
        }
        if (!resourceSchemas.isEmpty()) {
            method.addContentLine("var schemas = definitions.build();")
                    .addContentLine("if (schemas.size() > 0) {")
                    .addContentLine("builder.append(\", \\\"$defs\\\": \").append(schemas);")
                    .addContentLine("}");
        }
        method.addContentLine("builder.append(\"}\");");
        method.addContentLine("return builder.toString();");
    }

    private static TypeName valueType(TypeName type) {
        if (type.array()) {
            return type.componentType().orElseThrow();
        }
        if (isCollection(type)) {
            return type.typeArguments().getFirst();
        }
        return type;
    }

    private static boolean isPrimitiveJsonSchemaType(TypeName typeName) {
        return TypeNames.STRING.equals(typeName)
                || isBoolean(typeName)
                || isIntegerNumber(typeName)
                || isRealNumber(typeName);
    }

    private static String mapTypeName(TypeName typeName) {
        if (TypeNames.STRING.equals(typeName)) {
            return "string";
        }
        if (isBoolean(typeName)) {
            return "boolean";
        }
        if (isIntegerNumber(typeName)) {
            return "integer";
        }
        if (isRealNumber(typeName)) {
            return "number";
        }
        throw new IllegalArgumentException("Unsupported type: " + typeName);
    }

    private static boolean isBoolean(TypeName type) {
        return TypeNames.PRIMITIVE_BOOLEAN.equals(type) || TypeNames.BOXED_BOOLEAN.equals(type);
    }

    private static boolean isRealNumber(TypeName type) {
        return TypeNames.BOXED_FLOAT.equals(type)
                || TypeNames.BOXED_DOUBLE.equals(type)
                || TypeNames.PRIMITIVE_FLOAT.equals(type)
                || TypeNames.PRIMITIVE_DOUBLE.equals(type);
    }

    private static boolean isIntegerNumber(TypeName type) {
        return TypeNames.BOXED_INT.equals(type)
                || TypeNames.BOXED_BYTE.equals(type)
                || TypeNames.BOXED_LONG.equals(type)
                || TypeNames.BOXED_SHORT.equals(type)
                || TypeNames.PRIMITIVE_INT.equals(type)
                || TypeNames.PRIMITIVE_BYTE.equals(type)
                || TypeNames.PRIMITIVE_LONG.equals(type)
                || TypeNames.PRIMITIVE_SHORT.equals(type);
    }

    private static void appendSchemaLiteral(Method.Builder method, JsonObject schema) {
        String literal = schema.toString();
        int offset = 0;
        while (offset < literal.length()) {
            int end = Math.min(offset + SCHEMA_LITERAL_CHARS, literal.length());
            if (end < literal.length() && Character.isSurrogatePair(literal.charAt(end - 1), literal.charAt(end))) {
                end--;
            }
            method.addContent("builder.append(")
                    .addContentLiteral(literal.substring(offset, end))
                    .addContentLine(");");
            offset = end;
        }
    }

    private static void appendProviderSchema(Method.Builder method, String schema, boolean arrayItem) {
        if (arrayItem) {
            method.addContent("builder.append(").addContent(schema).addContentLine(");");
            return;
        }

        // MCP requires each inputSchema.properties entry to be an object.
        method.addContent("if (").addContent(schema).addContent(" instanceof ").addContent(JsonBoolean.class)
                .addContentLine(" booleanSchema) {")
                .addContent("builder.append(booleanSchema.value() ? ").addContentLiteral("{}")
                .addContent(" : ").addContentLiteral("{\"not\":{}}")
                .addContentLine(");")
                .addContent("}").addContentLine(" else {")
                .addContent("builder.append(").addContent(schema).addContentLine(");")
                .addContentLine("}");
    }

    private void addResourceSchemas(Method.Builder method, List<TypedElementInfo> fields) {
        Set<TypeName> seen = new HashSet<>();
        Set<TypeName> repeated = new HashSet<>();
        for (TypedElementInfo field : fields) {
            TypeName type = valueType(field.typeName());
            if (!seen.add(type)) {
                repeated.add(type);
            }
            if (isPrimitiveJsonSchemaType(type)) {
                continue;
            }
            var enumType = context.typeInfo(type).filter(info -> info.kind() == ElementKind.ENUM);
            if (enumType.isPresent()) {
                if (enumType.get().hasAnnotation(JSON_SCHEMA)) {
                    resourceSchemas.computeIfAbsent(type, _ -> "enum" + resourceSchemas.size());
                }
            } else if (field.typeName().array() || isCollection(field.typeName())) {
                resourceSchemas.computeIfAbsent(type, _ -> "item" + resourceSchemas.size());
            }
        }
        if (resourceSchemas.isEmpty()) {
            return;
        }

        // Document-local references let clients keep definitions when translating the tool schema.
        method.addContent("var definitions = ").addContent(JsonObject.class).addContentLine(".builder();");
        boolean multipleProviders = resourceSchemas.size() > 1;
        if (multipleProviders) {
            method.addContent("record Definition(String name, ").addContent(JsonObject.class)
                    .addContentLine(" schema) { }")
                    .addContent("var byId = new ").addContent(HashMap.class).addContentLine("<String, Definition>();");
        }
        resourceSchemas.forEach((type, name) -> {
            boolean shareIdentified = multipleProviders || repeated.contains(type);
            addDefinition(method, type, name, shareIdentified);
        });
    }

    private void addDefinition(Method.Builder method, TypeName type, String name, boolean shareIdentified) {
        addProviderSchema(method, type, name);
        method.addContent("if (").addContent(name).addContent(" instanceof ").addContent(JsonObject.class)
                .addContent(" object");
        if (!shareIdentified) {
            method.addContent(" && !object.containsKey(\"$id\")");
        }
        method.addContentLine(") {");
        if (shareIdentified) {
            method.addContentLine("if (!object.containsKey(\"$id\")) {");
        }
        addAnonymousResource(method, name);
        if (shareIdentified) {
            method.addContentLine("}");
        }
        if (resourceSchemas.size() > 1) {
            // Draft 2020-12 treats an empty URI fragment as equivalent to no fragment.
            method.addContent("var provided = ").addContent(name).addContentLine(".asObject();")
                    .addContentLine("var id = provided.stringValue(\"$id\").orElseThrow();")
                    .addContentLine("var schemaId = id.endsWith(\"#\") ? id.substring(0, id.length() - 1) : id;")
                    .addContent("var schema = id.equals(schemaId) ? provided : ").addContent(JsonObject.class)
                    .addContentLine(".builder().from(provided).set(\"$id\", schemaId).build();")
                    .addContent("var definition = byId.computeIfAbsent(schemaId, _ -> new Definition(")
                    .addContentLiteral(name).addContentLine(", schema));")
                    .addContentLine("if (!definition.schema().equals(schema)) {")
                    .addContent("throw new IllegalStateException(")
                    .addContentLine("\"Conflicting tool input schemas for \" + schemaId);")
                    .addContentLine("}")
                    .addContentLine("var key = definition.name();")
                    .addContentLine("definitions.set(key, definition.schema());");
        } else {
            method.addContent("var key = ").addContentLiteral(name).addContentLine(";")
                    .addContent("definitions.set(key, ").addContent(name).addContentLine(");");
        }
        method.addContent(name).addContent(" = ").addContent(JsonObject.class)
                .addContentLine(".builder().set(\"$ref\", \"#/$defs/\" + key).build();")
                .addContentLine("}");
    }

    private void addAnonymousResource(Method.Builder method, String name) {
        // Clients can load the tool schema without a retrieval URI.
        // A distinct authority also separates relative IDs below each provider schema.
        String resourceKey = toolSchemaId + "/" + name + "/";
        method.addContent("var id = ").addContentLiteral("https://").addContent(" + ").addContent(UUID.class)
                .addContent(".nameUUIDFromBytes((").addContentLiteral(resourceKey).addContent(" + object).getBytes(")
                .addContent(StandardCharsets.class).addContent(".UTF_8)) + ")
                .addContentLiteral(".mcp-schema.invalid/schema").addContentLine(";")
                .addContent("var resource = ").addContent(JsonObject.class)
                .addContentLine(".builder().from(object).set(\"$id\", id);");
        // Keep a root $ref as an applicator so validators can enter the new resource before following it.
        method.addContentLine("object.value(\"$ref\").ifPresent(ref -> {")
                .addContent("var clauses = new ").addContent(ArrayList.class)
                .addContent("<>(object.arrayValue(\"allOf\").orElseGet(").addContent(JsonArray.class)
                .addContentLine("::empty).values());")
                .addContent("clauses.add(").addContent(JsonObject.class).addContentLine(".builder().set(\"$ref\", ref).build());")
                .addContent("resource.unset(\"$ref\").set(\"allOf\", ").addContent(JsonArray.class)
                .addContentLine(".create(clauses));")
                .addContent("}").addContentLine(");")
                .addContent(name).addContentLine(" = resource.build();");
    }

    private void addPropertySchema(Method.Builder method, TypedElementInfo element) {
        TypeName typeName = element.typeName();
        method.addContent("builder.append(")
                .addContentLiteral("\"" + element.elementName() + "\": ")
                .addContentLine(");");
        if (typeName.array() || isCollection(typeName)) {
            String description = getDescription(element)
                    .map(text -> "\"description\": " + JsonString.create(text) + ", ")
                    .orElse("");
            method.addContent("builder.append(")
                    .addContentLiteral("{" + description + "\"type\": \"array\", \"items\": ")
                    .addContentLine(");");
            addValueSchema(method, valueType(typeName), JsonObject.builder(), true);
            method.addContentLine("builder.append(\"}\");");
        } else {
            JsonObject.Builder property = JsonObject.builder();
            getDescription(element).ifPresent(description -> property.set("description", description));
            addValueSchema(method, typeName, property, false);
        }
    }

    private void addValueSchema(Method.Builder method, TypeName typeName, JsonObject.Builder property, boolean arrayItem) {
        String resourceSchema = resourceSchemas.get(typeName);
        if (resourceSchema != null) {
            appendProviderSchema(method, resourceSchema, arrayItem);
            return;
        }
        if (isPrimitiveJsonSchemaType(typeName)) {
            method.addContent("builder.append(")
                    .addContentLiteral(property.set("type", mapTypeName(typeName)).build().toString())
                    .addContentLine(");");
            return;
        }
        var enumType = context.typeInfo(typeName).filter(type -> type.kind() == ElementKind.ENUM);
        if (enumType.isEmpty()) {
            method.addContentLine("{");
            addProviderSchema(method, typeName, "schema");
            appendProviderSchema(method, "schema", arrayItem);
            method.addContentLine("}");
        } else {
            List<String> constants = enumType.get().elementInfo().stream()
                    .filter(item -> item.kind() == ElementKind.ENUM_CONSTANT)
                    .map(TypedElementInfo::elementName)
                    .toList();
            property.set("type", "string");
            if (constants.isEmpty()) {
                property.set("not", JsonObject.empty());
            } else {
                property.setStrings("enum", constants);
            }
            appendSchemaLiteral(method, property.build());
        }
    }

    private void addProviderSchema(Method.Builder method, TypeName typeName, String variable) {
        String provider = providerFields.computeIfAbsent(typeName.genericTypeName(), this::addProviderField);
        method.addContent("var ").addContent(variable).addContent(" = ").addContent(JsonParser.class).addContent(".create(")
                .addContent(provider).addContentLine(".jsonSchema()).readJsonValue();")
                .addContent("if (!(").addContent(variable).addContent(" instanceof ").addContent(JsonObject.class)
                .addContent(") && !(").addContent(variable).addContent(" instanceof ")
                .addContent(JsonBoolean.class).addContentLine(")) {")
                .addContent("throw new IllegalStateException(")
                .addContentLiteral("Expected an object or boolean schema for " + typeName.fqName())
                .addContentLine(");")
                .addContentLine("}")
                .addContent("if (").addContent(variable).addContent(" instanceof ").addContent(JsonObject.class)
                .addContentLine(" object && !object.containsKey(\"$id\") && object.containsKey(\"$schema\")) {")
                .addContentLine("var dialect = object.stringValue(\"$schema\").orElseThrow();")
                .addContentLine("if (!dialect.equals(\"https://json-schema.org/draft/2020-12/schema\")")
                .addContentLine("        && !dialect.equals(\"https://json-schema.org/draft/2020-12/schema#\")) {")
                .addContent("throw new IllegalStateException(\"Cannot embed anonymous schema with dialect \" + dialect + ")
                .addContentLiteral(" for " + typeName.fqName()).addContentLine(");")
                .addContentLine("}")
                .addContent(variable).addContent(" = ").addContent(JsonObject.class)
                .addContentLine(".builder().from(object).unset(\"$schema\").build();")
                .addContentLine("}");
    }

    private String addProviderField(TypeName input) {
        String name = "schemaProvider" + providerFields.size();
        tool.addField(field -> field.name(name)
                .type(JSON_SCHEMA_PROVIDER)
                .accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .addContent(SERVICES).addContent(".firstNamed(")
                .addContent(JSON_SCHEMA_PROVIDER).addContent(".class, ")
                .addContent(input).addContentLine(".class.getCanonicalName())")
                .increaseContentPadding()
                .addContent(".orElseThrow(() -> new IllegalStateException(")
                .addContentLiteral("Missing tool input schema provider for " + input.fqName())
                .addContent("))"));
        return name;
    }
}
