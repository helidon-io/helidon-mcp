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

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.codegen.classmodel.InnerClass;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.LruCache;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.JsonBoolean;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonString;
import io.helidon.json.JsonValue;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getDescription;
import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA_PROVIDER;
import static io.helidon.extensions.mcp.codegen.McpTypes.SERVICES;

/**
 * Generates MCP tool schemas and resolves model schemas during tool registration.
 */
class McpJsonSchemaCodegen {
    private static final Map<TypeName, String> NUMBER_BOUNDS = Map.of(
            TypeNames.BOXED_BYTE, integerBounds(Byte.MIN_VALUE, Byte.MAX_VALUE),
            TypeNames.BOXED_SHORT, integerBounds(Short.MIN_VALUE, Short.MAX_VALUE),
            TypeNames.BOXED_INT, integerBounds(Integer.MIN_VALUE, Integer.MAX_VALUE),
            TypeNames.BOXED_LONG, integerBounds(Long.MIN_VALUE, Long.MAX_VALUE),
            TypeNames.BOXED_FLOAT, floatBounds(),
            TypeNames.BOXED_DOUBLE, doubleBounds());
    private static final TypeName COLLECTION = TypeName.create(Collection.class);

    private McpJsonSchemaCodegen() {
    }

    static void addSchemaMethodBody(InnerClass.Builder tool,
                                    Method.Builder method,
                                    ClassModel.Builder classModel,
                                    List<TypedElementInfo> fields,
                                    List<String> required,
                                    Set<String> nullable) {
        method.addContent("var builder = new ").addContent(StringBuilder.class).addContentLine("();");
        if (fields.stream().map(TypedElementInfo::typeName).anyMatch(type -> entityType(type).isPresent())) {
            classModel.addField(field -> field.name("ENTITY_SCHEMAS")
                    .accessModifier(AccessModifier.PRIVATE)
                    .isStatic(true)
                    .isFinal(true)
                    .type(TypeName.builder(TypeName.create(LruCache.class))
                                  .addTypeArgument(TypeNames.STRING)
                                  .addTypeArgument(TypeName.create(JsonValue.class))
                                  .build())
                    .addContent(LruCache.class).addContent(".create(64)"));
            classModel.addMethod(McpJsonSchemaCodegen::inputSchemaProviderMethod);
            classModel.addMethod(McpJsonSchemaCodegen::entitySchemaMethod);
            classModel.addMethod(McpJsonSchemaCodegen::parseEntitySchemaMethod);
            classModel.addMethod(McpJsonSchemaCodegen::embeddedSchemaMethod);
            method.addContent("var entitiesById = new ").addContent(HashMap.class)
                    .addContent("<").addContent(TypeNames.STRING).addContent(", ").addContent(JsonObject.class)
                    .addContentLine(">();");
        }
        method.addContentLine("builder.append(\"{\");");
        method.addContentLine("builder.append(\"\\\"type\\\": \\\"object\\\", \\\"properties\\\": {\");");

        int n = fields.size();
        for (int i = 0; i < n; i++) {
            TypedElementInfo field = fields.get(i);
            addPropertySchema(tool, method, field, nullable.contains(field.elementName()));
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

    static boolean isCollection(TypeName typeName) {
        return TypeNames.LIST.equals(typeName)
                || COLLECTION.equals(typeName);
    }

    static Optional<TypeName> entityType(TypeName type) {
        while (isCollection(type)) {
            type = type.typeArguments().getFirst();
        }
        return isPrimitiveJsonSchemaType(type) ? Optional.empty() : Optional.of(type.genericTypeName());
    }

    static void addSchemaField(InnerClass.Builder tool, String name, TypeName modelType, boolean input) {
        // Resolve providers at registration, but read input schema text on each listing so provider updates are visible.
        tool.addField(field -> field.name(name)
                .accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .type(input ? JSON_SCHEMA_PROVIDER : TypeNames.STRING)
                .addContent(input ? "inputSchemaProvider(" : "")
                .addContent(SERVICES)
                .addContent(".getNamed(")
                .addContent(JSON_SCHEMA_PROVIDER)
                .addContent(".class, ")
                .addContentLiteral(modelType.fqName())
                .addContent(input ? "))" : ").jsonSchema()"));
    }

    private static void addPropertySchema(InnerClass.Builder tool,
                                          Method.Builder method,
                                          TypedElementInfo element,
                                          boolean nullable) {
        TypeName typeName = element.typeName();
        String provider = "inputSchema_" + element.elementName();
        entityType(typeName).ifPresent(entity -> addSchemaField(tool, provider, entity, true));
        Optional<String> description = getDescription(element);
        method.addContent("builder.append(")
                .addContentLiteral("\"" + element.elementName() + "\": ")
                .addContentLine(");");
        if (nullable) {
            method.addContentLine("builder.append(\"{\");");
            description.ifPresent(desc -> addDescription(method, desc));
            method.addContentLine("builder.append(\"\\\"anyOf\\\": [\");");
            addTypeSchema(method, typeName, true, provider);
            method.addContentLine("builder.append(\", {\\\"type\\\": \\\"null\\\"}]}\");");
            return;
        }
        if (isPrimitiveJsonSchemaType(typeName) || isCollection(typeName)) {
            method.addContentLine("builder.append(\"{\");");
            description.ifPresent(desc -> addDescription(method, desc));
            addTypeSchemaBody(method, typeName, false, provider);
            method.addContentLine("builder.append(\"}\");");
            return;
        }
        addTypeSchema(method, typeName, false, provider);
    }

    private static void addTypeSchema(Method.Builder method, TypeName typeName, boolean optionalInput, String provider) {
        if (isPrimitiveJsonSchemaType(typeName) || isCollection(typeName)) {
            method.addContentLine("builder.append(\"{\");");
            addTypeSchemaBody(method, typeName, optionalInput, provider);
            method.addContentLine("builder.append(\"}\");");
            return;
        }
        method.addContent("builder.append(embeddedSchema(").addContent(provider)
                .addContentLine(".jsonSchema(), entitiesById));");
    }

    private static void inputSchemaProviderMethod(Method.Builder method) {
        method.name("inputSchemaProvider")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(JSON_SCHEMA_PROVIDER)
                .addParameter(param -> param.name("provider").type(JSON_SCHEMA_PROVIDER))
                .addContentLine("entitySchema(provider.jsonSchema());")
                .addContentLine("return provider;");
    }

    private static void entitySchemaMethod(Method.Builder method) {
        method.name("entitySchema")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(TypeName.create(JsonValue.class))
                .addParameter(param -> param.name("schema").type(TypeNames.STRING))
                .addContent("return ENTITY_SCHEMAS.computeValue(schema, () -> ").addContent(Optional.class)
                .addContentLine(".of(parseEntitySchema(schema))).orElseThrow();");
    }

    private static void parseEntitySchemaMethod(Method.Builder method) {
        method.name("parseEntitySchema")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(TypeName.create(JsonValue.class))
                .addParameter(param -> param.name("schema").type(TypeNames.STRING))
                .addContent("var value = ").addContent(JsonParser.class).addContentLine(".create(schema).readJsonValue();")
                .addContent("if (value instanceof ").addContent(JsonBoolean.class).addContentLine(") {")
                .addContentLine("return value;")
                .addContentLine("}")
                .addContentLine("var entity = value.asObject();")
                .addContentLine("var id = entity.stringValue(\"$id\");")
                .addContentLine("if (id.isEmpty()) {")
                .addContentLine("var dialect = entity.stringValue(\"$schema\");")
                .addContentLine("if (dialect.isPresent() && !dialect.get().equals(\"https://json-schema.org/draft/2020-12/schema\")")
                .addContentLine("        && !dialect.get().equals(\"https://json-schema.org/draft/2020-12/schema#\")) {")
                .addContent("throw new ").addContent(IllegalStateException.class)
                .addContentLine("(\"An embedded schema with another dialect requires an $id\");")
                .addContentLine("}")
                .addContent("return ").addContent(JsonObject.class)
                .addContentLine(".builder().from(entity).unset(\"$schema\").build();")
                .addContentLine("}")
                .addContentLine("var schemaId = id.get();")
                .addContentLine("if (schemaId.endsWith(\"#\")) {")
                .addContentLine("schemaId = schemaId.substring(0, schemaId.length() - 1);")
                .addContent("return ").addContent(JsonObject.class)
                .addContentLine(".builder().from(entity).set(\"$id\", schemaId).build();")
                .addContentLine("}")
                .addContentLine("return entity;");
    }

    private static void embeddedSchemaMethod(Method.Builder method) {
        method.name("embeddedSchema")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(TypeName.create(JsonValue.class))
                .addParameter(param -> param.name("schema").type(TypeNames.STRING))
                .addParameter(param -> param.name("entitiesById").type(TypeName.builder(TypeNames.MAP)
                        .addTypeArgument(TypeNames.STRING)
                        .addTypeArgument(TypeName.create(JsonObject.class))
                        .build()))
                .addContentLine("var value = entitySchema(schema);")
                .addContent("if (!(value instanceof ").addContent(JsonObject.class).addContentLine(" entity)) {")
                .addContentLine("return value;")
                .addContentLine("}")
                .addContentLine("var id = entity.stringValue(\"$id\");")
                .addContentLine("if (id.isEmpty()) {")
                .addContentLine("return entity;")
                .addContentLine("}")
                .addContentLine("var schemaId = id.get();")
                .addContentLine("var previous = entitiesById.putIfAbsent(schemaId, entity);")
                .addContentLine("if (previous == null) {")
                .addContentLine("return entity;")
                .addContentLine("}")
                .addContentLine("if (!previous.equals(entity)) {")
                .addContent("throw new ").addContent(IllegalStateException.class)
                .addContentLine("(\"Conflicting tool input schemas for \" + schemaId);")
                .addContentLine("}")
                .addContent("return ").addContent(JsonObject.class)
                .addContentLine(".builder().set(\"$ref\", schemaId).build();");
    }

    private static void addTypeSchemaBody(Method.Builder method, TypeName typeName, boolean optionalInput, String provider) {
        if (isCollection(typeName)) {
            TypeName argument = typeName.boxed().typeArguments().getFirst();
            method.addContentLine("builder.append(\"\\\"type\\\": \\\"array\\\", \\\"items\\\": \");");
            if (optionalInput && !isCollection(argument) && !isPrimitiveJsonSchemaType(argument)) {
                // Exclude null at the item boundary without changing the provider's schema resource.
                method.addContentLine("builder.append(\"{\\\"allOf\\\":[\");");
                addTypeSchema(method, argument, true, provider);
                method.addContentLine("builder.append(\",{\\\"not\\\":{\\\"type\\\":\\\"null\\\"}}]}\");");
            } else {
                addTypeSchema(method, argument, optionalInput, provider);
            }
            return;
        }
        String bounds = optionalInput ? NUMBER_BOUNDS.getOrDefault(typeName, "") : "";
        method.addContent("builder.append(")
                .addContentLiteral("\"type\": \"" + mapTypeName(typeName) + "\"" + bounds)
                .addContentLine(");");
    }

    private static String integerBounds(long minimum, long maximum) {
        return ", \"minimum\": " + minimum + ", \"maximum\": " + maximum;
    }

    private static String floatBounds() {
        // This midpoint is exact in binary64. At the midpoint, rounding to binary32 produces infinity.
        BigDecimal overflow = new BigDecimal((double) Float.MAX_VALUE + 0.5d * Math.ulp(Float.MAX_VALUE));
        return ", \"exclusiveMinimum\": -" + overflow + ", \"exclusiveMaximum\": " + overflow;
    }

    private static String doubleBounds() {
        // The limit itself must be finite in clients that parse JSON numbers as binary64.
        BigDecimal maximum = new BigDecimal(Double.MAX_VALUE);
        return ", \"minimum\": -" + maximum + ", \"maximum\": " + maximum;
    }

    private static void addDescription(Method.Builder method, String description) {
        method.addContent("builder.append(")
                .addContentLiteral("\"description\": " + JsonString.create(description) + ",")
                .addContentLine(");");
    }

    private static boolean isPrimitiveJsonSchemaType(TypeName typeName) {
        return TypeNames.STRING.equals(typeName)
                || isBoolean(typeName)
                || isIntegerNumber(typeName)
                || isRealNumber(typeName);
    }

    static String mapTypeName(TypeName typeName) {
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

    static boolean isBoolean(TypeName type) {
        return TypeNames.PRIMITIVE_BOOLEAN.equals(type) || TypeNames.BOXED_BOOLEAN.equals(type);
    }

    static boolean isRealNumber(TypeName type) {
        return TypeNames.BOXED_FLOAT.equals(type)
                || TypeNames.BOXED_DOUBLE.equals(type)
                || TypeNames.PRIMITIVE_FLOAT.equals(type)
                || TypeNames.PRIMITIVE_DOUBLE.equals(type);
    }

    static boolean isIntegerNumber(TypeName type) {
        return TypeNames.BOXED_INT.equals(type)
                || TypeNames.BOXED_BYTE.equals(type)
                || TypeNames.BOXED_LONG.equals(type)
                || TypeNames.BOXED_SHORT.equals(type)
                || TypeNames.PRIMITIVE_INT.equals(type)
                || TypeNames.PRIMITIVE_BYTE.equals(type)
                || TypeNames.PRIMITIVE_LONG.equals(type)
                || TypeNames.PRIMITIVE_SHORT.equals(type);
    }
}
