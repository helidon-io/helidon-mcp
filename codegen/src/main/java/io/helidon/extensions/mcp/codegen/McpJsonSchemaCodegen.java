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

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.classmodel.InnerClass;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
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
    private final Map<TypeName, String> providerFields = new HashMap<>();
    private final Set<TypeName> scalarInputs = new HashSet<>();
    private final Set<TypeName> embeddedEnumTypes = new HashSet<>();

    McpJsonSchemaCodegen(CodegenContext context, InnerClass.Builder tool) {
        this.context = context;
        this.tool = tool;
    }

    void addSchemaMethodBody(Method.Builder method, List<TypedElementInfo> fields, List<String> required) {
        fields.stream()
                .map(TypedElementInfo::typeName)
                .filter(type -> !type.array() && !isCollection(type))
                .forEach(scalarInputs::add);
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
        if (required.isEmpty()) {
            method.addContentLine("builder.append(\"}}\");");
        } else {
            method.addContentLine("builder.append(\"}, \\\"required\\\": [\");");
            int m = required.size();
            for (int i = 0; i < m; i++) {
                method.addContent("builder.append(\"\\\"")
                        .addContent(required.get(i))
                        .addContentLine("\\\"\");");
                if (i < m - 1) {
                    method.addContentLine("builder.append(\", \");");
                }
            }
            method.addContentLine("builder.append(\"]}\");");
        }
        method.addContentLine("return builder.toString();");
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

    private static void addStringItemKeywords(Method.Builder method) {
        method.addContent("for (var key : ").addContent(List.class)
                .addContentLine(".of(\"title\", \"description\", \"deprecated\", \"readOnly\", \"writeOnly\",")
                .addContentLine("        \"minLength\", \"maxLength\", \"pattern\", \"format\")) {")
                .addContentLine("declared.value(key).ifPresent(value -> item.set(key, value));")
                .addContentLine("}");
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

    private void addPropertySchema(Method.Builder method, TypedElementInfo element) {
        TypeName typeName = element.typeName();
        method.addContent("builder.append(")
                .addContentLiteral("\"" + element.elementName() + "\": ")
                .addContentLine(");");
        if (typeName.array() || isCollection(typeName)) {
            String description = getDescription(element)
                    .map(text -> "\"description\": " + JsonString.create(text) + ", ")
                    .orElse("");
            TypeName itemType = typeName.array()
                    ? typeName.componentType().orElseThrow()
                    : typeName.typeArguments().getFirst();
            method.addContent("builder.append(")
                    .addContentLiteral("{" + description + "\"type\": \"array\", \"items\": ")
                    .addContentLine(");");
            addValueSchema(method, itemType, JsonObject.builder(), true);
            method.addContentLine("builder.append(\"}\");");
        } else {
            JsonObject.Builder property = JsonObject.builder();
            getDescription(element).ifPresent(description -> property.set("description", description));
            addValueSchema(method, typeName, property, false);
        }
    }

    private void addValueSchema(Method.Builder method, TypeName typeName, JsonObject.Builder property, boolean arrayItem) {
        if (isPrimitiveJsonSchemaType(typeName)) {
            method.addContent("builder.append(")
                    .addContentLiteral(property.set("type", mapTypeName(typeName)).build().toString())
                    .addContentLine(");");
            return;
        }
        var enumType = context.typeInfo(typeName).filter(type -> type.kind() == ElementKind.ENUM);
        if (enumType.isEmpty() || (!arrayItem && enumType.get().hasAnnotation(JSON_SCHEMA))) {
            addNestedSchema(method, typeName);
            if (enumType.isPresent() && !embeddedEnumTypes.add(typeName)) {
                method.addContent("if (schema instanceof ").addContent(JsonObject.class)
                        .addContentLine(" object && object.containsKey(\"$id\")) {")
                        .addContent("schema = ").addContent(JsonObject.class)
                        .addContentLine(".builder().set(\"$ref\", object.stringValue(\"$id\").orElseThrow()).build();")
                        .addContentLine("}");
            }
            method.addContentLine("builder.append(schema);")
                    .addContentLine("}");
        } else {
            List<String> constants = enumType.get().elementInfo().stream()
                    .filter(item -> item.kind() == ElementKind.ENUM_CONSTANT)
                    .map(TypedElementInfo::elementName)
                    .toList();
            if (enumType.get().hasAnnotation(JSON_SCHEMA)) {
                addNestedSchema(method, typeName);
                addEnumItemBuilder(method, typeName);
                method.addContent("item.set(\"type\", \"string\")");
                if (!constants.isEmpty()) {
                    method.addContent(".setStrings(\"enum\", ").addContent(List.class).addContent(".of(");
                    method.addContentLiteral(constants.getFirst());
                    for (int i = 1; i < constants.size(); i++) {
                        method.addContent(", ").addContentLiteral(constants.get(i));
                    }
                    method.addContent("))");
                } else {
                    method.addContent(".unset(\"enum\").set(\"not\", ").addContent(JsonObject.class).addContent(".empty())");
                }
                method.addContentLine(";")
                        .addContentLine("builder.append(item.build());")
                        .addContentLine("}");
            } else {
                property.set("type", "string");
                if (constants.isEmpty()) {
                    property.set("not", JsonObject.empty());
                } else {
                    property.setStrings("enum", constants);
                }
                appendSchemaLiteral(method, property.build());
            }
        }
    }

    private void addEnumItemBuilder(Method.Builder method, TypeName typeName) {
        method.addContent("var item = ").addContent(JsonObject.class)
                .addContentLine(".builder();");
        method.addContent("if (schema instanceof ").addContent(JsonObject.class).addContentLine(" declared) {");
        boolean mixed = scalarInputs.contains(typeName);
        if (mixed) {
            // Mixed tools bind scalar values through the provider and collection items by Java constant name.
            addStringItemKeywords(method);
        } else if (embeddedEnumTypes.add(typeName)) {
            method.addContentLine("item.from(declared);");
        } else {
            // The first collection item owns the provider's resource ID.
            method.addContentLine("if (declared.containsKey(\"$id\")) {")
                    .addContentLine("item.set(\"$ref\", declared.stringValue(\"$id\").orElseThrow());");
            addStringItemKeywords(method);
            method.addContent("}").addContentLine(" else {")
                    .addContentLine("item.from(declared);")
                    .addContentLine("}");
        }
        if (!mixed) {
            method.addContent("}").addContent(" else if (").addContent(JsonBoolean.class)
                    .addContentLine(".FALSE.equals(schema)) {")
                    .addContent("item.set(\"not\", ").addContent(JsonObject.class).addContentLine(".empty());");
        }
        method.addContentLine("}");
    }

    private void addNestedSchema(Method.Builder method, TypeName typeName) {
        String provider = providerFields.computeIfAbsent(typeName.genericTypeName(), this::addProviderField);
        method.addContentLine("{")
                .addContent("var schema = ").addContent(JsonParser.class).addContent(".create(")
                .addContent(provider).addContentLine(".jsonSchema()).readJsonValue();")
                .addContent("if (!(schema instanceof ").addContent(JsonObject.class)
                .addContent(") && !(schema instanceof ").addContent(JsonBoolean.class).addContentLine(")) {")
                .addContent("throw new IllegalStateException(")
                .addContentLiteral("Expected an object or boolean schema for " + typeName.fqName())
                .addContentLine(");")
                .addContentLine("}")
                .addContent("if (schema instanceof ").addContent(JsonObject.class)
                .addContentLine(" object && !object.containsKey(\"$id\") && object.containsKey(\"$schema\")) {")
                .addContentLine("var dialect = object.stringValue(\"$schema\").orElseThrow();")
                .addContentLine("if (!dialect.equals(\"https://json-schema.org/draft/2020-12/schema\")")
                .addContentLine("        && !dialect.equals(\"https://json-schema.org/draft/2020-12/schema#\")) {")
                .addContent("throw new IllegalStateException(\"Cannot embed anonymous schema with dialect \" + dialect + ")
                .addContentLiteral(" for " + typeName.fqName()).addContentLine(");")
                .addContentLine("}")
                .addContent("schema = ").addContent(JsonObject.class)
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
