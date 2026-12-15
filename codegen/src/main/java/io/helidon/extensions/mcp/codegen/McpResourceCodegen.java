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
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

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

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.MCP_TYPES;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.addIcons;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.createClassName;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getElementsWithAnnotation;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isMcpType;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isResourceTemplate;
import static io.helidon.extensions.mcp.codegen.McpTypes.HELIDON_MEDIA_TYPE;
import static io.helidon.extensions.mcp.codegen.McpTypes.HELIDON_MEDIA_TYPES;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_NAME;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_INTERFACE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_REQUEST;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_RESULT;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_SUBSCRIBER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_SUBSCRIBER_INTERFACE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_UNSUBSCRIBER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_UNSUBSCRIBER_INTERFACE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_SUBSCRIBE_REQUEST;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TEMPLATE_PARAM;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_UNSUBSCRIBE_REQUEST;
import static io.helidon.extensions.mcp.codegen.McpTypes.URI_PATH;

class McpResourceCodegen {
    // RFC 6570 section 2.3: percent-encoded octets are part of the variable name.
    private static final String VARIABLE_CHARACTER = "(?:\\w|%\\p{XDigit}\\p{XDigit})";
    private static final Pattern TEMPLATE_BRACE = Pattern.compile(
            "\\{" + VARIABLE_CHARACTER + "(?:\\.?" + VARIABLE_CHARACTER + ")*+}|[{}]");
    private static final List<String> SUPPORTED_TYPES = List.of("String", "McpResourceResult");
    private final McpRecorder recorder;

    McpResourceCodegen(McpRecorder recorder) {
        this.recorder = recorder;
    }

    void generate(ClassModel.Builder classModel, TypeInfo type) {
        generateResources(classModel, type);
        generateSubscribers(classModel, type);
        generateUnsubscribers(classModel, type);
    }

    private void generateResources(ClassModel.Builder classModel, TypeInfo type) {
        getElementsWithAnnotation(type, MCP_RESOURCE).forEach(element -> {
            TypeName innerTypeName = createClassName(element, "__Resource");
            Annotation resourceAnnotation = element.annotation(MCP_RESOURCE);
            String uri = resourceAnnotation.stringValue("uri")
                    .orElseThrow(() -> new CodegenException("Resource " + element.elementName() + " must have a URI.",
                                                            element.originatingElementValue()));
            String description = resourceAnnotation.stringValue("description")
                    .orElseThrow(() -> new CodegenException("Resource " + element.elementName() + " must have a description.",
                                                            element.originatingElementValue()));
            String mediaTypeContent = resourceAnnotation.stringValue("mediaType")
                    .orElseThrow(() -> new CodegenException("Resource " + element.elementName() + " must have a Media Type.",
                                                            element.originatingElementValue()));
            recorder.resource(innerTypeName);
            classModel.addInnerClass(clazz -> clazz
                    .name(innerTypeName.className())
                    .addInterface(MCP_RESOURCE_INTERFACE)
                    .accessModifier(AccessModifier.PRIVATE)
                    .addMethod(method -> addResourceUriMethod(method, uri))
                    .addMethod(method -> addResourceNameMethod(method, element))
                    .addMethod(method -> addResourceDescriptionMethod(method, description))
                    .update(component -> addIcons(component, element))
                    .addMethod(method -> addResourceMethod(method, uri, classModel, element))
                    .addMethod(method -> addResourceMediaTypeMethod(method, mediaTypeContent)));
        });
    }

    private void generateSubscribers(ClassModel.Builder classModel, TypeInfo type) {
        getElementsWithAnnotation(type, MCP_RESOURCE_SUBSCRIBER).forEach(element -> {
            TypeName innerTypeName = createClassName(element, "__ResourceSubscriber");
            Annotation mcpCompletion = element.annotation(MCP_RESOURCE_SUBSCRIBER);
            String uri = mcpCompletion.value().orElse("");

            recorder.subscriber(innerTypeName);
            classModel.addInnerClass(clazz -> clazz
                    .name(innerTypeName.className())
                    .addInterface(MCP_RESOURCE_SUBSCRIBER_INTERFACE)
                    .accessModifier(AccessModifier.PRIVATE)
                    .addMethod(method -> addSubscriberUriMethod(method, uri))
                    .addMethod(method -> addSubscriberMethod(method, element)));
        });
    }

    private void generateUnsubscribers(ClassModel.Builder classModel, TypeInfo type) {
        getElementsWithAnnotation(type, MCP_RESOURCE_UNSUBSCRIBER).forEach(element -> {
            TypeName innerTypeName = createClassName(element, "__ResourceUnsubscriber");
            Annotation mcpCompletion = element.annotation(MCP_RESOURCE_UNSUBSCRIBER);
            String uri = mcpCompletion.value().orElse("");

            recorder.unsubscriber(innerTypeName);
            classModel.addInnerClass(clazz -> clazz
                    .name(innerTypeName.className())
                    .addInterface(MCP_RESOURCE_UNSUBSCRIBER_INTERFACE)
                    .accessModifier(AccessModifier.PRIVATE)
                    .addMethod(method -> addSubscriberUriMethod(method, uri))
                    .addMethod(method -> addUnsubscriberMethod(method, element)));
        });
    }

    private void addResourceNameMethod(Method.Builder builder, TypedElementInfo element) {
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

    private void addResourceDescriptionMethod(Method.Builder builder, String description) {
        builder.name("description")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(TypeNames.STRING)
                .addContent("return ")
                .addContentLiteral(description)
                .addContentLine(";");
    }

    private void addResourceUriMethod(Method.Builder builder, String uri) {
        builder.name("uri")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(TypeNames.STRING)
                .addContent("return ")
                .addContentLiteral(uri)
                .addContentLine(";");
    }

    private void addResourceMediaTypeMethod(Method.Builder builder, String mediaTypeContent) {
        builder.name("mediaType")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(HELIDON_MEDIA_TYPE)
                .addContent("return ")
                .addContent(HELIDON_MEDIA_TYPES)
                .addContent(".create(")
                .addContentLiteral(mediaTypeContent)
                .addContentLine(");");
    }

    private void addResourceMethod(Method.Builder builder, String uri, ClassModel.Builder classModel, TypedElementInfo element) {
        List<String> parameters = new ArrayList<>();
        TypeName returnType = element.signature().type();

        builder.name("resource")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(returned -> returned.type(MCP_RESOURCE_RESULT))
                .addParameter(parameter -> parameter.type(MCP_RESOURCE_REQUEST).name("request"));

        List<String> templateTokens = TEMPLATE_BRACE.matcher(uri).results().map(MatchResult::group).toList();
        boolean hasUnmatchedBrace = templateTokens.contains("{") || templateTokens.contains("}");
        for (TypedElementInfo parameter : element.parameterArguments()) {
            var alias = parameter.findAnnotation(MCP_TEMPLATE_PARAM).flatMap(Annotation::value);
            if (alias.isPresent()) {
                if (!TypeNames.STRING.equals(parameter.typeName())) {
                    throw new CodegenException("@Mcp.TemplateParam requires a String parameter",
                                               parameter.originatingElementValue());
                }
                if (!templateTokens.contains("{" + alias.get() + "}")) {
                    throw new CodegenException("@Mcp.TemplateParam value '" + alias.get()
                                                       + "' must name a simple {name} placeholder in URI " + uri,
                                               parameter.originatingElementValue());
                }
                if (hasUnmatchedBrace) {
                    throw new CodegenException("Invalid resource URI template '" + uri
                                                       + "': every brace must belong to a simple {name} placeholder",
                                               parameter.originatingElementValue());
                }
            }
            if (isMcpType(parameters, parameter)) {
                continue;
            }
            if (parameter.typeName().equals(MCP_RESOURCE_REQUEST)) {
                parameters.add("request");
                continue;
            }
            if (isResourceTemplate(uri)) {
                if (TypeNames.STRING.equals(parameter.typeName())) {
                    parameters.add(parameter.elementName());
                    builder.addContent("String encoded_")
                            .addContent(parameter.elementName())
                            .addContent(" = request.parameters().get(")
                            .addContentLiteral(alias.orElse(parameter.elementName()))
                            .addContentLine(").asString().orElse(\"\");");
                    builder.addContent("String ")
                            .addContent(parameter.elementName())
                            .addContent(" = ")
                            .addContent(URI_PATH)
                            .addContent(".create(encoded_")
                            .addContent(parameter.elementName())
                            .addContentLine(").path();");
                    continue;
                }
            }
            throw new CodegenException(String.format("Parameter %s must be one of supported type: %s",
                                                     parameter.elementName(),
                                                     String.join(", ", MCP_TYPES)));
        }
        String params = String.join(", ", parameters);
        if (returnType.equals(MCP_RESOURCE_RESULT)) {
            builder.addContent("return delegate.")
                    .addContent(element.elementName())
                    .addContent("(")
                    .addContent(params)
                    .addContentLine(");");
            return;
        }
        if (returnType.equals(TypeNames.STRING)) {
            builder.addContent("return ")
                    .addContent(MCP_RESOURCE_RESULT)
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
        throw new CodegenException(String.format("Method %s must return one the following return type: %s",
                                                 element.elementName(),
                                                 String.join(", ", SUPPORTED_TYPES)));
    }

    private void addSubscriberUriMethod(Method.Builder builder, String uri) {
        builder.name("uri")
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(TypeNames.STRING)
                .addContent("return ")
                .addContentLiteral(uri)
                .addContentLine(";");
    }

    private void addSubscriberMethod(Method.Builder builder, TypedElementInfo element) {
        addSubscriberMethod(builder, element, "subscribe", MCP_SUBSCRIBE_REQUEST);
    }

    private void addUnsubscriberMethod(Method.Builder builder, TypedElementInfo element) {
        addSubscriberMethod(builder, element, "unsubscribe", MCP_UNSUBSCRIBE_REQUEST);
    }

    private void addSubscriberMethod(Method.Builder builder,
                                     TypedElementInfo element,
                                     String methodName,
                                     TypeName parameterType) {
        List<String> parameters = new ArrayList<>();

        builder.name(methodName)
                .addAnnotation(Annotations.OVERRIDE)
                .returnType(TypeNames.PRIMITIVE_VOID)
                .addParameter(param -> param.type(parameterType).name("request"));

        for (TypedElementInfo parameter : element.parameterArguments()) {
            if (isMcpType(parameters, parameter)) {
                continue;
            }
            throw new CodegenException("Parameter " + parameter.elementName() + " is not supported");
        }
        if (element.signature().type().equals(TypeNames.PRIMITIVE_VOID)) {
            String params = String.join(", ", parameters);
            builder.addContent("delegate.")
                    .addContent(element.elementName())
                    .addContent("(")
                    .addContent(params)
                    .addContentLine(");");
            return;
        }
        throw new CodegenException("Method " + element.elementName() + " must return void");
    }
}
