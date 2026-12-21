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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.CodegenException;
import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.codegen.classmodel.Method;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.Annotations;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.addIcons;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.createClassName;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getElementsWithAnnotation;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isBoolean;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isCollection;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isList;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isMcpType;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isNumber;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.userVariableName;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_NAME;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL_INTERFACE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL_REQUEST;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL_RESULT;
import static io.helidon.extensions.mcp.codegen.McpTypes.OPTIONAL_TOOL_ANNOTATIONS;

class McpToolCodegen {
    private final McpRecorder recorder;
    private final CodegenContext context;

    McpToolCodegen(McpRecorder recorder, CodegenContext context) {
        this.recorder = recorder;
        this.context = context;
    }

    void generate(ClassModel.Builder classModel, TypeInfo type) {
        var schemas = new McpJsonSchemaCodegen(context, type.typeName());
        getElementsWithAnnotation(type, MCP_TOOL).forEach(element -> {
            TypeName innerToolName = createClassName(element, "__Tool");
            Annotation toolAnnotation = element.annotation(MCP_TOOL);
            String description = toolAnnotation.value().orElse("No description available.");

            recorder.tool(innerToolName);
            classModel.addInnerClass(clazz -> clazz
                    .name(innerToolName.className())
                    .addInterface(MCP_TOOL_INTERFACE)
                    .accessModifier(AccessModifier.PRIVATE)
                    .addMethod(method -> addToolNameMethod(method, element))
                    .addMethod(method -> addToolDescriptionMethod(method, description))
                    .update(tool -> schemas.addInputSchema(tool, element, innerToolName))
                    .addMethod(method -> addToolMethod(method, element, schemas))
                    .update(component -> addIcons(component, element))
                    .addMethod(method -> addToolAnnotationsMethod(method, toolAnnotation))
                    .addMethod(method -> schemas.addOutputSchema(clazz, method, element)));
        });
        schemas.addResolver(classModel);
    }

    private static void addEnumArgument(Method.Builder builder,
                                        TypedElementInfo param,
                                        String argumentName,
                                        TypeInfo enumType) {
        TypeName type = param.typeName();
        if (type.vararg()) {
            type = TypeName.builder(type).vararg(false).array(true).build();
        }
        boolean collection = isCollection(type);
        boolean sequence = type.array() || collection;
        boolean declared = McpJsonSchemaCodegen.hasDeclaredSchema(enumType);
        if (declared && sequence) {
            addDeclaredEnumItems(builder, type, param.elementName(), argumentName, enumType.typeName());
        } else {
            builder.addContent(type).addContent(" ").addContent(argumentName).addContent(" = request.arguments().get(")
                    .addContentLiteral(param.elementName()).addContent(")");
            if (sequence) {
                builder.addContent(".asEnumList(");
            } else if (declared) {
                builder.addContent(".as(");
            } else {
                builder.addContent(".asEnum(");
            }
            builder.addContent(enumType.typeName()).addContent(".class)");
        }
        if (type.array()) {
            builder.addContent(".map(items -> items.toArray(").addContent(type).addContent("::new))");
        }
        if (collection) {
            builder.addContent(".orElseGet(").addContent(List.class).addContentLine("::of);");
        } else {
            builder.addContentLine(".orElse(null);");
        }
    }

    private static void addDeclaredEnumItems(Method.Builder builder,
                                             TypeName type,
                                             String key,
                                             String argumentName,
                                             TypeName enumType) {
        String inputName = "enumInput_" + key;
        builder.addContent("var ").addContent(inputName).addContent(" = request.arguments().get(")
                .addContentLiteral(key).addContentLine(");")
                .addContent("if (").addContent(inputName).addContentLine(".isExplicitNull()) {")
                .addContent("throw new IllegalArgumentException(")
                .addContentLiteral("Expected an array of " + enumType.className() + " values")
                .addContentLine(");")
                .addContentLine("}")
                .addContent(type).addContent(" ").addContent(argumentName).addContent(" = ").addContent(inputName)
                .addContent(".asList().asOptional().map(items -> items.stream().map(item -> item.as(")
                .addContent(enumType).addContent(".class).orElse(null)).toList())");
    }

    private static String numberAccessor(TypeName typeName) {
        if (TypeNames.PRIMITIVE_INT.equals(typeName)) {
            return TypeNames.BOXED_INT.className();
        }
        if (TypeNames.PRIMITIVE_BYTE.equals(typeName)) {
            return TypeNames.BOXED_BYTE.className();
        }
        if (TypeNames.PRIMITIVE_SHORT.equals(typeName)) {
            return TypeNames.BOXED_SHORT.className();
        }
        if (TypeNames.PRIMITIVE_LONG.equals(typeName)) {
            return TypeNames.BOXED_LONG.className();
        }
        if (TypeNames.PRIMITIVE_FLOAT.equals(typeName)) {
            return TypeNames.BOXED_FLOAT.className();
        }
        if (TypeNames.PRIMITIVE_DOUBLE.equals(typeName)) {
            return TypeNames.BOXED_DOUBLE.className();
        }
        return typeName.className();
    }

    private void addToolMethod(Method.Builder builder, TypedElementInfo element, McpJsonSchemaCodegen schemas) {
        List<String> parameters = new ArrayList<>();
        TypeName returnType = element.signature().type();

        builder.name("tool")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(returned -> returned.type(MCP_TOOL_RESULT))
                .addParameter(parameter -> parameter.type(MCP_TOOL_REQUEST).name("request"));

        for (TypedElementInfo param : element.parameterArguments()) {
            if (isMcpType(parameters, param)) {
                continue;
            }
            if (param.typeName().equals(MCP_TOOL_REQUEST)) {
                parameters.add("request");
                continue;
            }
            String argumentName = userVariableName(param);
            parameters.add(argumentName);
            TypeName type = param.typeName();
            var enumType = schemas.enumType(type);
            if (enumType.isPresent()) {
                addEnumArgument(builder, param, argumentName, enumType.get());
                continue;
            }
            if (TypeNames.STRING.equals(param.typeName())) {
                builder.addContent("var ")
                        .addContent(argumentName)
                        .addContent(" = request.arguments().get(")
                        .addContentLiteral(param.elementName())
                        .addContentLine(").asString().orElse(\"\");");
                continue;
            }
            if (isBoolean(param.typeName())) {
                builder.addContent("boolean ")
                        .addContent(argumentName)
                        .addContent(" = request.arguments().get(")
                        .addContentLiteral(param.elementName())
                        .addContentLine(").asBoolean().orElse(false);");
                continue;
            }
            if (isNumber(param.typeName())) {
                builder.addContent("var ")
                        .addContent(argumentName)
                        .addContent(" = request.arguments().get(")
                        .addContentLiteral(param.elementName())
                        .addContent(").as")
                        .addContent(numberAccessor(param.typeName()))
                        .addContentLine("().orElse(null);");
                continue;
            }
            if (isList(param.typeName())) {
                TypeName typeArg = param.typeName().typeArguments().getFirst();
                builder.addContent("var ")
                        .addContent(argumentName)
                        .addContent(" = request.arguments().get(")
                        .addContentLiteral(param.elementName())
                        .addContent(").asList(")
                        .addContent(typeArg)
                        .addContentLine(".class).get();");
                continue;
            }
            builder.addContent(param.typeName())
                    .addContent(" ")
                    .addContent(argumentName)
                    .addContent(" = request.arguments().get(")
                    .addContentLiteral(param.elementName())
                    .addContent(").as(")
                    .addContent(param.typeName())
                    .addContentLine(".class).orElse(null);");
        }

        String params = String.join(", ", parameters);
        if (returnType.equals(TypeNames.STRING)) {
            builder.addContent("return ")
                    .addContent(MCP_TOOL_RESULT)
                    .addContentLine(".builder()")
                    .increaseContentPadding()
                    .addContent(".addTextContent(delegate.")
                    .addContent(element.elementName())
                    .addContent("(")
                    .addContent(params)
                    .addContentLine("))")
                    .addContentLine(".build();");
            return;
        }
        if (returnType.equals(MCP_TOOL_RESULT)) {
            builder.addContent("return delegate.")
                    .addContent(element.elementName())
                    .addContent("(")
                    .addContent(params)
                    .addContentLine(");");
            return;
        }
        throw new CodegenException(String.format("Method %s must return one the following return type: %s",
                                                 element.elementName(), MCP_TOOL_RESULT));
    }

    private void addToolNameMethod(Method.Builder builder, TypedElementInfo element) {
        String name = element.findAnnotation(MCP_NAME)
                .flatMap(Annotation::value)
                .orElse(element.elementName());
        builder.name("name")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(TypeNames.STRING)
                .addContent("return ")
                .addContentLiteral(name)
                .addContentLine(";");
    }

    private void addToolDescriptionMethod(Method.Builder builder, String description) {
        builder.name("description")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(TypeNames.STRING)
                .addContent("return ")
                .addContentLiteral(description)
                .addContentLine(";");
    }

    private void addToolAnnotationsMethod(Method.Builder builder, Annotation toolAnnotation) {
        builder.name("annotations")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(OPTIONAL_TOOL_ANNOTATIONS)
                .addContentLine("var builder = McpToolAnnotations.builder();")
                .addContent("builder.title(")
                .addContentLiteral(toolAnnotation.stringValue("title").orElse(""))
                .addContentLine(")")
                .increaseContentPadding()
                .addContent(".readOnlyHint(")
                .addContent(toolAnnotation.booleanValue("readOnlyHint").orElse(false).toString())
                .addContentLine(")")
                .addContent(".destructiveHint(")
                .addContent(toolAnnotation.booleanValue("destructiveHint").orElse(true).toString())
                .addContentLine(")")
                .addContent(".idempotentHint(")
                .addContent(toolAnnotation.booleanValue("idempotentHint").orElse(false).toString())
                .addContentLine(")")
                .addContent(".openWorldHint(")
                .addContent(toolAnnotation.booleanValue("openWorldHint").orElse(true).toString())
                .addContentLine(");")
                .decreaseContentPadding()
                .addContent("return ")
                .addContent(Optional.class)
                .addContentLine(".of(builder.build());");
    }
}
