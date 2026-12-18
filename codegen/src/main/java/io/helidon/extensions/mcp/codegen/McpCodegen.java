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

import java.lang.System.Logger.Level;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.CodegenException;
import io.helidon.codegen.CodegenLogger;
import io.helidon.codegen.CodegenUtil;
import io.helidon.codegen.RoundContext;
import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.codegen.classmodel.Constructor;
import io.helidon.codegen.classmodel.Method;
import io.helidon.codegen.spi.CodegenExtension;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.Annotations;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.addIconsToBuilder;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.generatedTypeName;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.repeatableAnnotations;
import static io.helidon.extensions.mcp.codegen.McpTypes.HTTP_FEATURE;
import static io.helidon.extensions.mcp.codegen.McpTypes.HTTP_ROUTING_BUILDER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_COMPLETION;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_DESCRIPTION;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_LEGACY_HTTP_SSE_TRANSPORT_ENABLED;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_PATH;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_PROMPT;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_PROMPTS_PAGE_SIZE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REGISTER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REGISTRATIONS;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCES_PAGE_SIZE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE_TEMPLATES_PAGE_SIZE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_SERVER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_SERVER_CONFIG;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_STATELESS;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOLS_PAGE_SIZE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_VERSION;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_WEBSITE_URL;
import static io.helidon.service.codegen.ServiceCodegenTypes.SERVICE_ANNOTATION_INJECT;
import static io.helidon.service.codegen.ServiceCodegenTypes.SERVICE_ANNOTATION_SINGLETON;
import static io.helidon.service.codegen.ServiceCodegenTypes.SERVICE_REGISTRY;

final class McpCodegen implements CodegenExtension {
    private static final TypeName GENERATOR = TypeName.create(McpCodegen.class);

    private final McpRecorder recorder;
    private final CodegenLogger logger;
    private final McpToolCodegen toolCodegen;
    private final McpPromptCodegen promptCodegen;
    private final McpResourceCodegen resourceCodegen;
    private final McpCompletionCodegen completionCodegen;

    McpCodegen(CodegenContext context) {
        logger = context.logger();
        recorder = new McpRecorder();
        toolCodegen = new McpToolCodegen(recorder, context);
        promptCodegen = new McpPromptCodegen(recorder);
        resourceCodegen = new McpResourceCodegen(recorder);
        completionCodegen = new McpCompletionCodegen(recorder);
    }

    @Override
    public void process(RoundContext roundContext) {
        logger.log(Level.TRACE, "Processing MCP codegen extension with context "
                + roundContext.types().stream().map(Object::toString).collect(Collectors.joining()));
        var handlers = registeredHandlers(roundContext);
        for (TypeInfo server : roundContext.annotatedTypes(MCP_SERVER)) {
            process(roundContext, server, handlers.getOrDefault(server.typeName(), Set.of()));
        }
    }

    @Override
    public void processingOver(RoundContext roundContext) {
        toolCodegen.validateSchemas(roundContext);
    }

    private static Map<TypeName, Set<TypeInfo>> registeredHandlers(RoundContext roundContext) {
        Collection<TypeInfo> types = roundContext.types();
        var sourceTypes = types.stream().collect(Collectors.toMap(TypeInfo::typeName, Function.identity()));
        Map<TypeName, Set<TypeInfo>> handlers = new HashMap<>();
        for (TypeInfo type : types) {
            for (Annotation registration : repeatableAnnotations(type, MCP_REGISTER, MCP_REGISTRATIONS)) {
                TypeName target = registration.typeValue()
                        .orElseThrow(() -> registrationRoundError(type, "<unresolved>"));
                boolean onServer = type.hasAnnotation(MCP_SERVER);
                TypeInfo inRound = sourceTypes.get(target);
                // An empty server-named class may be visible to javac but absent from the MCP round.
                // Inspect it for diagnostics only; never register a type outside this round.
                TypeInfo referenced = inRound == null
                        ? roundContext.typeInfo(target).orElseThrow(() -> registrationRoundError(type, target.fqName()))
                        : inRound;
                TypeInfo server = onServer ? type : referenced;
                TypeInfo handler = onServer ? referenced : type;
                if (!server.hasAnnotation(MCP_SERVER)
                        || handler.hasAnnotation(MCP_SERVER)
                        || handler.kind() != ElementKind.CLASS) {
                    throw new CodegenException("@Mcp.Register must associate one @Mcp.Server with a handler class: "
                                                       + type.typeName().fqName() + " and " + target.fqName(),
                                               type.originatingElementValue());
                }
                if (!hasComponents(handler)) {
                    throw new CodegenException("MCP handler " + handler.typeName().fqName()
                                                       + " must declare at least one tool, resource, prompt, or completion.",
                                               type.originatingElementValue());
                }
                if (inRound == null) {
                    throw registrationRoundError(type, target.fqName());
                }
                handlers.computeIfAbsent(server.typeName(), it -> new LinkedHashSet<>()).add(handler);
            }
        }
        return handlers;
    }

    static boolean hasComponents(TypeInfo type) {
        return type.elementInfo().stream().anyMatch(method -> method.hasAnnotation(MCP_TOOL)
                || method.hasAnnotation(MCP_RESOURCE)
                || method.hasAnnotation(MCP_PROMPT)
                || method.hasAnnotation(MCP_COMPLETION));
    }

    private static CodegenException registrationRoundError(TypeInfo declaringType, String target) {
        return new CodegenException("@Mcp.Register target " + target + " must be in the same annotation processing round as "
                                           + declaringType.typeName().fqName() + ".",
                                   declaringType.originatingElementValue());
    }

    private void process(RoundContext roundCtx, TypeInfo type, Set<TypeInfo> handlers) {
        if (type.kind() != ElementKind.CLASS && type.kind() != ElementKind.INTERFACE) {
            throw new CodegenException("Type annotated with " + MCP_SERVER.fqName() + " must be a class or an interface.",
                                       type.originatingElementValue());
        }

        TypeName mcpServerType = type.typeName();
        TypeName generatedType = generatedTypeName(mcpServerType, "McpServer");

        var serverClassModel = ClassModel.builder()
                .type(generatedType)
                .addInterface(HTTP_FEATURE)
                .copyright(CodegenUtil.copyright(GENERATOR,
                                                 mcpServerType,
                                                 generatedType))
                .addAnnotation(CodegenUtil.generatedAnnotation(GENERATOR,
                                                               mcpServerType,
                                                               generatedType,
                                                               "1",
                                                               ""))
                .accessModifier(AccessModifier.PACKAGE_PRIVATE)
                .addAnnotation(Annotation.create(SERVICE_ANNOTATION_SINGLETON));

        serverClassModel.addField(field -> field.accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .type(SERVICE_REGISTRY)
                .name("registry"));
        serverClassModel.addField(field -> field.accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .type(mcpServerType)
                .name("delegate"));
        var constructor = Constructor.builder()
                .accessModifier(AccessModifier.PACKAGE_PRIVATE)
                .addAnnotation(Annotation.create(SERVICE_ANNOTATION_INJECT))
                .addParameter(parameter -> parameter.type(SERVICE_REGISTRY).name("registry"))
                .addContentLine("this.registry = registry;")
                .addContent("this.delegate = registry.get(")
                .addContent(mcpServerType)
                .addContentLine(".class);");

        generateComponents(serverClassModel, type, "delegate");

        int index = 0;
        for (TypeInfo handlerInfo : handlers) {
            String handler = "handler" + index++;
            addHandlerSupplier(serverClassModel, constructor, handlerInfo.rawType(), handler);
            generateComponents(serverClassModel, handlerInfo, handler + ".get()");
        }

        serverClassModel.addConstructor(constructor);
        serverClassModel.addMethod(method -> addRoutingMethod(method, type));
        roundCtx.addGeneratedType(generatedType, serverClassModel, mcpServerType, type.originatingElementValue());
        recorder.clear();
    }

    private void generateComponents(ClassModel.Builder model, TypeInfo type, String delegate) {
        toolCodegen.generate(model, type, delegate);
        promptCodegen.generate(model, type, delegate);
        resourceCodegen.generate(model, type, delegate);
        completionCodegen.generate(model, type, delegate);
    }

    private static void addHandlerSupplier(ClassModel.Builder model,
                                           Constructor.Builder constructor,
                                           TypeName type,
                                           String name) {
        model.addField(field -> field.accessModifier(AccessModifier.PRIVATE)
                .isFinal(true)
                .type(TypeName.builder(TypeNames.SUPPLIER).addTypeArgument(type).build())
                .name(name));
        constructor.addContent(name)
                .addContent(" = this.registry.supply(")
                .addContent(type)
                .addContentLine(".class);");
    }

    private void addRoutingMethod(Method.Builder method, TypeInfo type) {
        String defaultServerName = type.typeName().className() + " mcp server";
        String serverName = type.annotation(MCP_SERVER)
                .value()
                .orElse(defaultServerName);

        method.name("setup")
                .accessModifier(AccessModifier.PUBLIC)
                .addAnnotation(Annotations.OVERRIDE)
                .addParameter(rules -> rules.type(HTTP_ROUTING_BUILDER).name("routing"))
                .addContent(MCP_SERVER_CONFIG)
                .addContent(".Builder builder = ")
                .addContent(MCP_SERVER_CONFIG)
                .addContentLine(".builder();")
                .addContent("builder.name(")
                .addContentLiteral(serverName)
                .addContentLine(");");

        type.findAnnotation(MCP_DESCRIPTION)
                .flatMap(Annotation::value)
                .ifPresent(description -> method.addContent("builder.description(")
                        .addContentLiteral(description)
                        .addContentLine(");"));

        addIconsToBuilder(method, type);

        type.findAnnotation(MCP_VERSION)
                .flatMap(Annotation::value)
                .ifPresent(ver -> method.addContent("builder.version(")
                        .addContentLiteral(ver)
                        .addContentLine(");"));

        type.findAnnotation(MCP_WEBSITE_URL)
                .flatMap(Annotation::value)
                .ifPresent(websiteUrl -> method.addContent("builder.websiteUrl(")
                        .addContentLiteral(websiteUrl)
                        .addContentLine(");"));

        type.findAnnotation(MCP_PATH)
                .flatMap(Annotation::value)
                .ifPresent(path -> method.addContent("builder.path(")
                        .addContentLiteral(path)
                        .addContentLine(");"));

        type.findAnnotation(MCP_LEGACY_HTTP_SSE_TRANSPORT_ENABLED)
                .flatMap(Annotation::booleanValue)
                .ifPresent(enabled -> method.addContent("builder.legacyHttpSseTransportEnabled(")
                        .addContent(Boolean.toString(enabled))
                        .addContentLine(");"));

        type.findAnnotation(MCP_STATELESS)
                .flatMap(Annotation::booleanValue)
                .ifPresent(stateless -> method.addContent("builder.stateless(")
                        .addContent(Boolean.toString(stateless))
                        .addContentLine(");"));

        addPagination(type, method, MCP_TOOLS_PAGE_SIZE, "toolsPageSize");
        addPagination(type, method, MCP_PROMPTS_PAGE_SIZE, "promptsPageSize");
        addPagination(type, method, MCP_RESOURCES_PAGE_SIZE, "resourcesPageSize");
        addPagination(type, method, MCP_RESOURCE_TEMPLATES_PAGE_SIZE, "resourceTemplatesPageSize");

        recorder.tools().forEach(name -> registerMcpComponent(method, "addTool", name));
        recorder.prompts().forEach(name -> registerMcpComponent(method, "addPrompt", name));
        recorder.resources().forEach(name -> registerMcpComponent(method, "addResource", name));
        recorder.completions().forEach(name -> registerMcpComponent(method, "addCompletion", name));
        recorder.subscribers().forEach(name -> registerMcpComponent(method, "addResourceSubscriber", name));
        recorder.unsubscribers().forEach(name -> registerMcpComponent(method, "addResourceUnsubscriber", name));

        method.addContentLine("builder.build().setup(routing);");
    }

    private void registerMcpComponent(Method.Builder builder, String method, TypeName type) {
        builder.addContent("builder.")
                .addContent(method)
                .addContent("(new ")
                .addContent(type)
                .addContentLine("());");
    }

    private void addPagination(TypeInfo type, Method.Builder method, TypeName annotation, String pageSizeSetter) {
        type.findAnnotation(annotation)
                .map(it -> it.value())
                .map(pageSizeValue -> pageSizeValue.orElse("0"))
                .map(pageSize -> method.addContent("builder.")
                        .addContent(pageSizeSetter)
                        .addContent("(")
                        .addContent(pageSize)
                        .addContentLine(");"));
    }

}
