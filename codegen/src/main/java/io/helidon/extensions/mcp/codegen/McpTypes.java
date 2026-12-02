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

import java.util.function.Consumer;
import java.util.function.Function;

import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;

import static io.helidon.common.types.TypeNames.LIST;
import static io.helidon.common.types.TypeNames.OPTIONAL;

final class McpTypes {
    //Annotations
    static final TypeName JSON_SCHEMA = TypeName.create("io.helidon.json.schema.JsonSchema.Schema");
    static final TypeName MCP_NAME = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Name");
    static final TypeName MCP_PATH = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Path");
    static final TypeName MCP_ROLE = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Role");
    static final TypeName MCP_TOOL = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Tool");
    static final TypeName MCP_SERVER = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Server");
    static final TypeName MCP_ICON_ANNOTATION = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Icon");
    static final TypeName MCP_ICONS = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Icons");
    static final TypeName MCP_PROMPT = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Prompt");
    static final TypeName MCP_VERSION = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Version");
    static final TypeName MCP_RESOURCE = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Resource");
    static final TypeName MCP_TEMPLATE_PARAM = TypeName.create("io.helidon.extensions.mcp.server.Mcp.TemplateParam");
    static final TypeName MCP_STATELESS = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Stateless");
    static final TypeName MCP_LEGACY_HTTP_SSE_TRANSPORT_ENABLED =
            TypeName.create("io.helidon.extensions.mcp.server.Mcp.LegacyHttpSseTransportEnabled");
    static final TypeName MCP_WEBSITE_URL = TypeName.create("io.helidon.extensions.mcp.server.Mcp.WebsiteUrl");
    static final TypeName MCP_COMPLETION = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Completion");
    static final TypeName MCP_DESCRIPTION = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Description");
    static final TypeName MCP_REQUIRED = TypeName.create("io.helidon.extensions.mcp.server.Mcp.Required");
    static final TypeName MCP_TOOLS_PAGE_SIZE = TypeName.create("io.helidon.extensions.mcp.server.Mcp.ToolsPageSize");
    static final TypeName MCP_PROMPTS_PAGE_SIZE = TypeName.create("io.helidon.extensions.mcp.server.Mcp.PromptsPageSize");
    static final TypeName MCP_TOOL_OUTPUT_SCHEMA = TypeName.create("io.helidon.extensions.mcp.server.Mcp.ToolOutputSchema");
    static final TypeName MCP_RESOURCES_PAGE_SIZE = TypeName.create("io.helidon.extensions.mcp.server.Mcp.ResourcesPageSize");
    static final TypeName MCP_RESOURCE_SUBSCRIBER = TypeName.create("io.helidon.extensions.mcp.server.Mcp.ResourceSubscriber");
    static final TypeName MCP_TOOL_OUTPUT_SCHEMA_TEXT =
            TypeName.create("io.helidon.extensions.mcp.server.Mcp.ToolOutputSchemaText");
    static final TypeName MCP_RESOURCE_UNSUBSCRIBER =
            TypeName.create("io.helidon.extensions.mcp.server.Mcp.ResourceUnsubscriber");
    static final TypeName MCP_RESOURCE_TEMPLATES_PAGE_SIZE =
            TypeName.create("io.helidon.extensions.mcp.server.Mcp.ResourceTemplatesPageSize");
    //Implementations
    static final TypeName MCP_ROOTS = TypeName.create("io.helidon.extensions.mcp.server.McpRoots");
    static final TypeName MCP_LOGGER = TypeName.create("io.helidon.extensions.mcp.server.McpLogger");
    static final TypeName MCP_ROLE_ENUM = TypeName.create("io.helidon.extensions.mcp.server.McpRole");
    static final TypeName MCP_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpRequest");
    static final TypeName MCP_FEATURES = TypeName.create("io.helidon.extensions.mcp.server.McpFeatures");
    static final TypeName MCP_PROGRESS = TypeName.create("io.helidon.extensions.mcp.server.McpProgress");
    static final TypeName MCP_SAMPLING = TypeName.create("io.helidon.extensions.mcp.server.McpSampling");
    static final TypeName MCP_ICON = TypeName.create("io.helidon.extensions.mcp.server.McpIcon");
    static final TypeName MCP_ICON_THEME = TypeName.create("io.helidon.extensions.mcp.server.McpIconTheme");
    static final TypeName MCP_TOOL_INTERFACE = TypeName.create("io.helidon.extensions.mcp.server.McpTool");
    static final TypeName MCP_TOOL_INPUT_SCHEMA = TypeName.create("io.helidon.extensions.mcp.server.McpToolInputSchema");
    static final TypeName MCP_PARAMETERS = TypeName.create("io.helidon.extensions.mcp.server.McpParameters");
    static final TypeName MCP_TOOL_RESULT = TypeName.create("io.helidon.extensions.mcp.server.McpToolResult");
    static final TypeName MCP_ELICITATION = TypeName.create("io.helidon.extensions.mcp.server.McpElicitation");
    static final TypeName MCP_PROMPT_INTERFACE = TypeName.create("io.helidon.extensions.mcp.server.McpPrompt");
    static final TypeName MCP_TOOL_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpToolRequest");
    static final TypeName MCP_CANCELLATION = TypeName.create("io.helidon.extensions.mcp.server.McpCancellation");
    static final TypeName MCP_SERVER_CONFIG = TypeName.create("io.helidon.extensions.mcp.server.McpServerConfig");
    static final TypeName MCP_PROMPT_RESULT = TypeName.create("io.helidon.extensions.mcp.server.McpPromptResult");
    static final TypeName MCP_RESOURCE_INTERFACE = TypeName.create("io.helidon.extensions.mcp.server.McpResource");
    static final TypeName MCP_PROMPT_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpPromptRequest");
    static final TypeName MCP_PROMPT_ARGUMENT = TypeName.create("io.helidon.extensions.mcp.server.McpPromptArgument");
    static final TypeName MCP_COMPLETION_TYPE = TypeName.create("io.helidon.extensions.mcp.server.McpCompletionType");
    static final TypeName MCP_RESOURCE_RESULT = TypeName.create("io.helidon.extensions.mcp.server.McpResourceResult");
    static final TypeName MCP_COMPLETION_INTERFACE = TypeName.create("io.helidon.extensions.mcp.server.McpCompletion");
    static final TypeName MCP_TOOL_ANNOTATIONS = TypeName.create("io.helidon.extensions.mcp.server.McpToolAnnotations");
    static final TypeName MCP_RESOURCE_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpResourceRequest");
    static final TypeName MCP_COMPLETION_RESULT = TypeName.create("io.helidon.extensions.mcp.server.McpCompletionResult");
    static final TypeName MCP_SUBSCRIBE_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpSubscribeRequest");
    static final TypeName MCP_COMPLETION_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpCompletionRequest");
    static final TypeName MCP_UNSUBSCRIBE_REQUEST = TypeName.create("io.helidon.extensions.mcp.server.McpUnsubscribeRequest");
    static final TypeName MCP_RESOURCE_SUBSCRIBER_INTERFACE =
            TypeName.create("io.helidon.extensions.mcp.server.McpResourceSubscriber");
    static final TypeName MCP_RESOURCE_UNSUBSCRIBER_INTERFACE =
            TypeName.create("io.helidon.extensions.mcp.server.McpResourceUnsubscriber");
    //others
    static final TypeName CONSUMER = TypeName.create(Consumer.class);
    static final TypeName FUNCTION = TypeName.create(Function.class);
    static final TypeName URI_PATH = TypeName.create("io.helidon.common.uri.UriPath");
    static final TypeName JSON_SCHEMA_PROVIDER = TypeName.create("io.helidon.json.schema.spi.JsonSchemaProvider");
    static final TypeName SERVICES = TypeName.create("io.helidon.service.registry.Services");
    static final TypeName SCOPE_ANNOTATION = TypeName.create("io.helidon.service.registry.Service.Scope");
    static final TypeName HTTP_FEATURE = TypeName.create("io.helidon.webserver.http.HttpFeature");
    static final TypeName HELIDON_MEDIA_TYPE = TypeName.create("io.helidon.common.media.type.MediaType");
    static final TypeName HELIDON_MEDIA_TYPES = TypeName.create("io.helidon.common.media.type.MediaTypes");
    static final TypeName SERVICE_SINGLETON = TypeName.create("io.helidon.service.registry.Service.Singleton");
    static final TypeName HTTP_ROUTING_BUILDER = TypeName.create("io.helidon.webserver.http.HttpRouting.Builder");
    static final TypeName LIST_STRING = TypeName.builder(LIST).addTypeArgument(TypeNames.STRING).build();
    static final TypeName LIST_MCP_ICON = TypeName.builder(LIST).addTypeArgument(MCP_ICON).build();
    static final TypeName CONSUMER_REQUEST = TypeName.builder(CONSUMER).addTypeArgument(MCP_REQUEST).build();
    static final TypeName OPTIONAL_STRING = TypeName.builder(OPTIONAL).addTypeArgument(TypeNames.STRING).build();
    static final TypeName LIST_MCP_PROMPT_ARGUMENT = TypeName.builder(LIST).addTypeArgument(MCP_PROMPT_ARGUMENT).build();
    static final TypeName OPTIONAL_TOOL_ANNOTATIONS = TypeName.builder(OPTIONAL).addTypeArgument(MCP_TOOL_ANNOTATIONS).build();

    private McpTypes() {
    }
}
