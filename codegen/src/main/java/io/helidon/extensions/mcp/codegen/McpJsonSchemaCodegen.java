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

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.classmodel.InnerClass;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.schema.JsonSchema;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getDescription;
import static io.helidon.extensions.mcp.codegen.McpTypes.SERVICES;

/**
 * Generates MCP tool schemas and resolves model schemas during tool registration.
 */
class McpJsonSchemaCodegen {
    private static final TypeName GENERATOR = TypeName.create(McpCodegen.class);
    private static final TypeName COLLECTION = TypeName.create(Collection.class);
    private static final TypeName JSON_OBJECT = TypeName.create("io.helidon.json.JsonObject");
    private static final TypeName JSON_PARSER = TypeName.create("io.helidon.json.JsonParser");
    private static final TypeName JSON_SCHEMA_PROVIDER = TypeName.create("io.helidon.json.schema.spi.JsonSchemaProvider");
    private static final TypeName JSON_SCHEMA = TypeName.create(JsonSchema.Schema.class);

    private McpJsonSchemaCodegen() {
    }

    static void addSchemaMethodBody(InnerClass.Builder tool,
                                    Method.Builder method,
                                    List<TypedElementInfo> fields,
                                    List<String> required,
                                    CodegenContext context) {
        if (fields.stream()
                .map(TypedElementInfo::typeName)
                .anyMatch(type -> !isPrimitiveJsonSchemaType(type) && !isCollection(type))) {
            tool.addMethod(McpJsonSchemaCodegen::addEmbeddedSchemaMethod);
        }
        method.addContentLine("var builder = new StringBuilder();");
        method.addContentLine("builder.append(\"{\");");
        method.addContentLine("builder.append(\"\\\"type\\\": \\\"object\\\", \\\"properties\\\": {\");");

        int n = fields.size();
        for (int i = 0; i < n; i++) {
            TypedElementInfo field = fields.get(i);
            addPropertySchema(tool, method, field, context);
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

    static void addSchemaField(InnerClass.Builder tool, String name, TypeName modelType, boolean embedded) {
        // Generated service descriptors use dots for nested types, while Class.getName() uses '$'.
        tool.addField(field -> field.name(name)
                .accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .type(TypeNames.STRING)
                .addContent(embedded ? "embeddedSchema(" : "")
                .addContent(SERVICES)
                .addContent(".getNamed(")
                .addContent(JSON_SCHEMA_PROVIDER)
                .addContent(".class, ")
                .addContentLiteral(modelType.fqName())
                .addContent(").jsonSchema()")
                .addContent(embedded ? ")" : ""));
    }

    private static void addEmbeddedSchemaMethod(Method.Builder method) {
        // Only a schema resource root can declare its own dialect.
        method.name("embeddedSchema")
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

    private static void addPropertySchema(InnerClass.Builder tool,
                                          Method.Builder method,
                                          TypedElementInfo element,
                                          CodegenContext context) {
        TypeName typeName = element.typeName();
        Optional<String> description = getDescription(element);
        if (isPrimitiveJsonSchemaType(typeName)) {
            method.addContent("builder.append(\"\\\"")
                    .addContent(element.elementName())
                    .addContentLine("\\\": {\");");

            description.ifPresent(desc -> addDescription(method, desc));

            method.addContent("builder.append(\"\\\"type\\\": \\\"")
                    .addContent(mapTypeName(typeName))
                    .addContentLine("\\\"\");")
                    .addContentLine("builder.append(\"}\");");
            return;
        }
        if (typeName.array() || isCollection(typeName)) {
            TypeName argument = typeName.array()
                    ? typeName.componentType().orElseThrow()
                    : typeName.boxed().typeArguments().getFirst();
            method.addContent("builder.append(\"\\\"")
                    .addContent(element.elementName())
                    .addContentLine("\\\": {\");");

            description.ifPresent(desc -> addDescription(method, desc));

            method.addContentLine("builder.append(\"\\\"type\\\": \\\"array\\\",\");")
                    .addContentLine("builder.append(\"\\\"items\\\": {\");");
            Optional<TypeInfo> enumType = context.typeInfo(argument)
                    .filter(type -> type.kind() == ElementKind.ENUM);
            if (enumType.isPresent()) {
                addEnumSchema(method, enumType.get());
            } else {
                method.addContent("builder.append(\"\\\"type\\\": \\\"")
                        .addContent(mapTypeName(argument))
                        .addContentLine("\\\"\");");
            }
            method.addContentLine("builder.append(\" }\");")
                    .addContentLine("builder.append(\"}\");");
            return;
        }

        Optional<TypeInfo> enumType = context.typeInfo(typeName)
                .filter(type -> type.kind() == ElementKind.ENUM && !type.hasAnnotation(JSON_SCHEMA));
        if (enumType.isPresent()) {
            method.addContent("builder.append(\"\\\"")
                    .addContent(element.elementName())
                    .addContentLine("\\\": {\");");
            description.ifPresent(desc -> addDescription(method, desc));
            addEnumSchema(method, enumType.get());
            method.addContentLine("builder.append(\"}\");");
            return;
        }

        String schemaField = "inputSchema_" + element.elementName();
        addSchemaField(tool, schemaField, typeName, true);
        method.addContent("builder.append(\"\\\"")
                .addContent(element.elementName())
                .addContent("\\\": \" + ")
                .addContent(schemaField)
                .addContentLine(");");
    }

    private static void addEnumSchema(Method.Builder method, TypeInfo enumType) {
        String values = enumType.elementInfo().stream()
                .filter(element -> element.kind() == ElementKind.ENUM_CONSTANT)
                .map(element -> "\"" + element.elementName() + "\"")
                .collect(Collectors.joining(", ", "[", "]"));
        method.addContent("builder.append(")
                .addContentLiteral("\"type\": \"string\", \"enum\": " + values)
                .addContentLine(");");
    }

    private static void addDescription(Method.Builder method, String description) {
        method.addContent("builder.append(\"\\\"description\\\": \\\"")
                .addContent(description)
                .addContentLine("\\\",\");");
    }

    private static boolean isCollection(TypeName typeName) {
        return TypeNames.LIST.equals(typeName)
                || COLLECTION.equals(typeName);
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
