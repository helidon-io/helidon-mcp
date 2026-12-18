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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.helidon.codegen.CodegenException;
import io.helidon.codegen.RoundContext;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.generatedTypeName;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getDescription;
import static io.helidon.service.codegen.ServiceCodegenTypes.SERVICE_ANNOTATION_NAMED;
import static io.helidon.service.codegen.ServiceCodegenTypes.SERVICE_ANNOTATION_NAMED_BY_TYPE;
import static io.helidon.service.codegen.ServiceCodegenTypes.SERVICE_DESCRIPTOR;

/**
 * For each class annotated with {@code io.helidon.extensions.mcp.server.Mcp.JsonSchema},
 * generate a class with single public static method that returns a JSON
 * schema representation of that class as a string.
 */
class McpJsonSchemaCodegen {
    private static final TypeName GENERATOR = TypeName.create(McpCodegen.class);
    private static final TypeName COLLECTION = TypeName.create(Collection.class);
    private static final TypeName JSON_SCHEMA_PROVIDER = TypeName.create("io.helidon.json.schema.spi.JsonSchemaProvider");

    private final Map<TypeName, TypedElementInfo> requiredSchemas = new LinkedHashMap<>();

    void addSchemaMethodBody(Method.Builder method,
                             List<TypedElementInfo> fields,
                             List<String> required,
                             TypedElementInfo tool) {
        method.addContentLine("var builder = new StringBuilder();");
        method.addContentLine("builder.append(\"{\");");
        method.addContentLine("builder.append(\"\\\"type\\\": \\\"object\\\", \\\"properties\\\": {\");");

        int n = fields.size();
        for (int i = 0; i < n; i++) {
            TypedElementInfo field = fields.get(i);
            addPropertySchema(method, field, tool);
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

    private void addPropertySchema(Method.Builder method, TypedElementInfo element, TypedElementInfo tool) {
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
        if (isCollection(typeName)) {
            TypeName argument = typeName.boxed().typeArguments().getFirst();
            method.addContent("builder.append(\"\\\"")
                    .addContent(element.elementName())
                    .addContentLine("\\\": {\");");

            description.ifPresent(desc -> addDescription(method, desc));

            method.addContentLine("builder.append(\"\\\"type\\\": \\\"array\\\",\");")
                    .addContent("builder.append(\"\\\"items\\\": {\\\"type\\\": \\\"")
                    .addContent(mapTypeName(argument))
                    .addContentLine("\\\" }\");")
                    .addContentLine("builder.append(\"}\");");
            return;
        }

        method.addContent("builder.append(\"\\\"")
                .addContent(element.elementName())
                .addContent("\\\": \" + ");
        addSchemaLookup(method, typeName, tool);
        method.addContentLine(");");
    }

    void addSchemaLookup(Method.Builder method, TypeName typeName, TypedElementInfo tool) {
        requiredSchemas.putIfAbsent(typeName, tool);
        method.addContent("registry.getNamed(")
                .addContent(JSON_SCHEMA_PROVIDER)
                .addContent(".class, ")
                .addContentLiteral(typeName.fqName())
                .addContent(").jsonSchema()");
    }

    void validateSchemas(RoundContext context) {
        // JSON Schema codegen may have generated the provider in a later round.
        requiredSchemas.forEach((type, tool) -> {
            TypeName provider = TypeName.builder()
                    .packageName(type.packageName())
                    .className(type.className() + "__JsonSchema")
                    .build();
            boolean matches = context.typeInfo(provider)
                    .filter(info -> info.findInHierarchy(JSON_SCHEMA_PROVIDER).isPresent())
                    .flatMap(McpJsonSchemaCodegen::providerName)
                    .filter(type.fqName()::equals)
                    .isPresent();
            if (!matches) {
                throw new CodegenException("No generated JSON schema provider for " + type.fqName()
                                                   + ". Add @JsonSchema.Schema and enable Helidon JSON Schema codegen.",
                                           tool.originatingElementValue());
            }
            TypeName descriptor = generatedTypeName(provider, "ServiceDescriptor");
            if (context.typeHierarchyResolver().resolveSupertype(descriptor, SERVICE_DESCRIPTOR).isEmpty()) {
                throw new CodegenException("No service descriptor for the generated JSON schema provider for " + type.fqName()
                                                   + ". Enable Helidon service registry codegen when compiling the schema type.",
                                           tool.originatingElementValue());
            }
        });
    }

    private static Optional<String> providerName(TypeInfo provider) {
        // Service codegen may already have mapped @NamedByType to @Named.
        return provider.findAnnotation(SERVICE_ANNOTATION_NAMED)
                .flatMap(Annotation::stringValue)
                .or(() -> provider.findAnnotation(SERVICE_ANNOTATION_NAMED_BY_TYPE)
                        .flatMap(Annotation::typeValue)
                        .map(TypeName::fqName));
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
