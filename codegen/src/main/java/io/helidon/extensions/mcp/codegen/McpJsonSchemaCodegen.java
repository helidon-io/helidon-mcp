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
import io.helidon.common.Api;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonString;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getDescription;
import static io.helidon.extensions.mcp.codegen.McpTypes.GLOBAL_SERVICE_REGISTRY;
import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA_PROVIDER;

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
    private static final TypeName JSON_OBJECT = TypeName.create("io.helidon.json.JsonObject");
    private static final TypeName JSON_PARSER = TypeName.create("io.helidon.json.JsonParser");
    private static final TypeName JSON_SCHEMA_PROVIDER = TypeName.create("io.helidon.json.schema.spi.JsonSchemaProvider");

    private McpJsonSchemaCodegen() {
    }

    static void addSchemaMethodBody(Method.Builder method,
                                    ClassModel.Builder classModel,
                                    List<TypedElementInfo> fields,
                                    List<String> required,
                                    Set<String> nullable) {
        // Generated schemas may reference internal service descriptors produced by Helidon.
        method.addAnnotation(Annotation.create(SuppressWarnings.class, Api.SUPPRESS_INTERNAL));
        method.addContentLine("var builder = new StringBuilder();");
        if (fields.stream().map(TypedElementInfo::typeName).anyMatch(type -> entityType(type).isPresent())) {
            classModel.addMethod(McpJsonSchemaCodegen::embeddedSchemaMethod);
            method.addContent("var entitiesById = new ").addContent(HashMap.class)
                    .addContent("<String, ").addContent(JsonObject.class).addContentLine(">();");
        }
        method.addContentLine("builder.append(\"{\");");
        method.addContentLine("builder.append(\"\\\"type\\\": \\\"object\\\", \\\"properties\\\": {\");");

        int n = fields.size();
        for (int i = 0; i < n; i++) {
            TypedElementInfo field = fields.get(i);
            addPropertySchema(method, field, nullable.contains(field.elementName()));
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

    private static void addPropertySchema(Method.Builder method, TypedElementInfo element, boolean nullable) {
        TypeName typeName = element.typeName();
        Optional<String> description = getDescription(element);
        method.addContent("builder.append(")
                .addContentLiteral("\"" + element.elementName() + "\": ")
                .addContentLine(");");
        if (nullable) {
            method.addContentLine("builder.append(\"{\");");
            description.ifPresent(desc -> addDescription(method, desc));
            method.addContentLine("builder.append(\"\\\"anyOf\\\": [\");");
            addTypeSchema(method, typeName, true);
            method.addContentLine("builder.append(\", {\\\"type\\\": \\\"null\\\"}]}\");");
            return;
        }
        if (isPrimitiveJsonSchemaType(typeName) || isCollection(typeName)) {
            method.addContentLine("builder.append(\"{\");");
            description.ifPresent(desc -> addDescription(method, desc));
            addTypeSchemaBody(method, typeName, false);
            method.addContentLine("builder.append(\"}\");");
            return;
        }
        method.addContentLine("builder.append(inputSchema_" + element.elementName() + ");");
    }

    private static void addTypeSchema(Method.Builder method, TypeName typeName, boolean optionalInput) {
        if (isPrimitiveJsonSchemaType(typeName) || isCollection(typeName)) {
            method.addContentLine("builder.append(\"{\");");
            addTypeSchemaBody(method, typeName, optionalInput);
            method.addContentLine("builder.append(\"}\");");
            return;
        }
        TypeName descriptor = TypeName.builder()
                .packageName(typeName.packageName())
                .className(typeName.className() + "__JsonSchema__ServiceDescriptor")
                .build();
        method.addContent("builder.append(embeddedSchema(")
                .addContent(GLOBAL_SERVICE_REGISTRY)
                .addContent(".registry().<")
                .addContent(JSON_SCHEMA_PROVIDER)
                .addContent(">get(")
                .addContent(descriptor)
                .addContentLine(".INSTANCE).orElseThrow().jsonSchema(), entitiesById));");
    }

    private static void embeddedSchemaMethod(Method.Builder method) {
        method.name("embeddedSchema")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(TypeName.create(JsonObject.class))
                .addParameter(param -> param.name("schema").type(TypeNames.STRING))
                .addParameter(param -> param.name("entitiesById").type(TypeName.builder(TypeNames.MAP)
                        .addTypeArgument(TypeNames.STRING)
                        .addTypeArgument(TypeName.create(JsonObject.class))
                        .build()))
                .addContent("var entity = ").addContent(JsonParser.class).addContentLine(".create(schema).readJsonObject();")
                .addContentLine("var id = entity.stringValue(\"$id\");")
                .addContentLine("if (id.isEmpty()) {")
                .addContentLine("var dialect = entity.stringValue(\"$schema\");")
                .addContentLine("if (dialect.isPresent() && !dialect.get().equals(\"https://json-schema.org/draft/2020-12/schema\")")
                .addContentLine("        && !dialect.get().equals(\"https://json-schema.org/draft/2020-12/schema#\")) {")
                .addContentLine("throw new IllegalStateException(\"An embedded schema with another dialect requires an $id\");")
                .addContentLine("}")
                .addContent("return ").addContent(JsonObject.class)
                .addContentLine(".builder().from(entity).unset(\"$schema\").build();")
                .addContentLine("}")
                .addContentLine("var previous = entitiesById.putIfAbsent(id.get(), entity);")
                .addContentLine("if (previous == null) {")
                .addContentLine("return entity;")
                .addContentLine("}")
                .addContentLine("if (!previous.equals(entity)) {")
                .addContentLine("throw new IllegalStateException(\"Conflicting tool input schemas for \" + id.get());")
                .addContentLine("}")
                .addContent("return ").addContent(JsonObject.class)
                .addContentLine(".builder().set(\"$ref\", id.get()).build();");
    }

    private static void addTypeSchemaBody(Method.Builder method, TypeName typeName, boolean optionalInput) {
        if (isCollection(typeName)) {
            TypeName argument = typeName.boxed().typeArguments().getFirst();
            method.addContentLine("builder.append(\"\\\"type\\\": \\\"array\\\", \\\"items\\\": \");");
            addTypeSchema(method, argument, optionalInput);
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

    static void addInputSchema(InnerClass.Builder tool, TypedElementInfo parameter) {
        TypeName model = parameter.typeName();
        if (isPrimitiveJsonSchemaType(model) || isCollection(model)) {
            return;
        }
        tool.addMethod(McpJsonSchemaCodegen::addEmbeddedSchemaMethod);
        tool.addField(field -> field.name("inputSchema_" + parameter.elementName())
                .accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .type(TypeNames.STRING)
                .addContent("embeddedModelSchema(")
                .addContent(McpTypes.SERVICES)
                .addContent(".getNamed(")
                .addContent(JSON_SCHEMA_PROVIDER)
                .addContent(".class, ")
                .addContentLiteral(model.fqName())
                .addContent(").jsonSchema())"));
    }

    private static void addEmbeddedSchemaMethod(Method.Builder method) {
        // Only a schema resource root can declare its own dialect.
        method.name("embeddedModelSchema")
                .accessModifier(AccessModifier.PRIVATE)
                .isStatic(true)
                .returnType(TypeNames.STRING)
                .addParameter(param -> param.name("schema").type(TypeNames.STRING))
                .addContent("var value = ").addContent(JSON_PARSER).addContentLine(".create(schema).readJsonValue();")
                .addContent("if (value instanceof ").addContent(JSON_OBJECT)
                .addContentLine(" object && object.containsKey(\"$schema\") && !object.containsKey(\"$id\")) {")
                .addContent("return ").addContent(JSON_OBJECT)
                .addContentLine(".builder().from(object).unset(\"$schema\").build().toString();")
                .addContentLine("}")
                .addContentLine("return schema;");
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
