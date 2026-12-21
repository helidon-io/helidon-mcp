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

import java.util.Optional;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.CodegenException;
import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.codegen.classmodel.Field;
import io.helidon.codegen.classmodel.InnerClass;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.Annotations;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isIgnoredSchemaElement;
import static io.helidon.extensions.mcp.codegen.McpToolInputSchema.valueType;
import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA;
import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA_PROVIDER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REQUIRED;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL_OUTPUT_SCHEMA;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL_OUTPUT_SCHEMA_TEXT;
import static io.helidon.extensions.mcp.codegen.McpTypes.OPTIONAL_STRING;
import static io.helidon.extensions.mcp.codegen.McpTypes.SERVICES;

/**
 * Generates input and output schemas for the tools of one MCP server.
 */
final class McpJsonSchemaCodegen {
    private final CodegenContext context;
    private final TypeName serverType;
    private final McpSchemaResources resources = new McpSchemaResources();

    McpJsonSchemaCodegen(CodegenContext context, TypeName serverType) {
        this.context = context;
        this.serverType = serverType;
    }

    static boolean hasDeclaredSchema(TypeInfo type) {
        return type.hasAnnotation(JSON_SCHEMA);
    }

    Optional<TypeInfo> enumType(TypeName type) {
        return context.typeInfo(valueType(type)).filter(info -> info.kind() == ElementKind.ENUM);
    }

    void addInputSchema(InnerClass.Builder tool, TypedElementInfo element, TypeName toolType) {
        Method.Builder method = Method.builder().name("schema")
                .returnType(TypeNames.STRING)
                .addAnnotation(Annotations.OVERRIDE);

        var schema = new McpToolInputSchema();
        for (TypedElementInfo param : element.parameterArguments()) {
            if (isIgnoredSchemaElement(param.typeName())) {
                if (param.hasAnnotation(MCP_REQUIRED)) {
                    String message = String.format("Annotation %s on parameter '%s' will be ignored.",
                                                   MCP_REQUIRED.classNameWithEnclosingNames(),
                                                   param.elementName());
                    context.logger().log(System.Logger.Level.WARNING, message);
                }
                continue;
            }
            if (!schema.addPrimitive(param)) {
                var type = enumType(param.typeName());
                if (type.isPresent() && !hasDeclaredSchema(type.get())) {
                    schema.addEnum(param, type.get());
                } else {
                    schema.addProvider(param, type.isPresent());
                }
            }
        }

        if (schema.isEmpty()) {
            method.addContentLine("return \"\";");
        } else {
            Field.Builder field = Field.builder()
                    .name("inputSchema")
                    .accessModifier(AccessModifier.PRIVATE)
                    .isFinal(true)
                    .type(TypeNames.STRING);
            schema.write(field, serverType.fqName() + "." + toolType.className(), resources);
            tool.addField(field.build());
            method.addContentLine("return inputSchema;");
        }
        tool.addMethod(method);
    }

    void addOutputSchema(InnerClass.Builder tool, Method.Builder builder, TypedElementInfo element) {
        Optional<Annotation> schema = element.findAnnotation(MCP_TOOL_OUTPUT_SCHEMA);
        Optional<Annotation> textSchema = element.findAnnotation(MCP_TOOL_OUTPUT_SCHEMA_TEXT);
        builder.name("outputSchema")
                .returnType(OPTIONAL_STRING)
                .addAnnotation(Annotations.OVERRIDE);

        if (schema.isEmpty() && textSchema.isEmpty()) {
            builder.addContent("return Optional.empty();");
            return;
        }

        if (schema.isPresent() && textSchema.isPresent()) {
            String message = String.format("Annotation %s will be ignored.",
                                           MCP_TOOL_OUTPUT_SCHEMA_TEXT.classNameWithEnclosingNames());
            context.logger().log(System.Logger.Level.WARNING, message);
        }

        if (schema.isPresent()) {
            TypeName outputSchema = schema.flatMap(Annotation::typeValue)
                    .orElseThrow(() -> new CodegenException("Cannot parse output schema"));
            tool.addField(field -> field.name("outputSchema")
                    .accessModifier(AccessModifier.PRIVATE)
                    .isFinal(true)
                    .type(TypeNames.STRING)
                    .addContent(SERVICES).addContent(".getNamed(")
                    .addContent(JSON_SCHEMA_PROVIDER).addContent(".class, ")
                    .addContentLiteral(outputSchema.fqName()).addContent(").jsonSchema()"));
            builder.addContent("return Optional.of(outputSchema);");
            return;
        }

        String outputSchema = textSchema.flatMap(t -> t.stringValue())
                .orElseThrow(() -> new CodegenException("Cannot parse output text schema"));
        builder.addContent("return Optional.of(")
                .addContentLiteral(outputSchema)
                .addContentLine(");");
    }

    void addResolver(ClassModel.Builder server) {
        resources.addResolver(server);
    }
}
