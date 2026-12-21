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

package io.helidon.extensions.mcp.tests.declarative;

import io.helidon.common.media.type.MediaTypes;
import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpFeatures;
import io.helidon.extensions.mcp.server.McpParameters;
import io.helidon.extensions.mcp.server.McpRequest;
import io.helidon.extensions.mcp.server.McpResourceResult;

@Mcp.Server
@Mcp.Path("/resource/templates")
class McpResourceTemplatesServer {
    /**
     * Content returned by the resource templates.
     */
    public static final String RESOURCE_CONTENT = "resource content";
    /**
     * Description advertised for the resource templates.
     */
    public static final String RESOURCE_DESCRIPTION = "Resource description";
    /**
     * Media type of the resource template content.
     */
    public static final String RESOURCE_MEDIA_TYPE = MediaTypes.TEXT_PLAIN_VALUE;

    @Mcp.Resource(
            uri = "resource::{path}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource() {
        return RESOURCE_CONTENT;
    }

    @Mcp.Resource(
            uri = "https://{path}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource1(McpFeatures features) {
        return RESOURCE_CONTENT;
    }

    @Mcp.Resource(
            uri = "file://{path}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    McpResourceResult resource2() {
        return McpResourceResult.builder().addTextContent(RESOURCE_CONTENT).build();
    }

    @Mcp.Resource(
            uri = "git://{path}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    McpResourceResult resource3(McpFeatures features) {
        return McpResourceResult.builder().addTextContent(RESOURCE_CONTENT).build();
    }

    @Mcp.Resource(
            uri = "https://{path}/foo",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource4(String path) {
        return path;
    }

    @Mcp.Resource(
            uri = "{protocol}://{path}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource5(String protocol, String path, McpRequest request, McpFeatures features, McpParameters parameters) {
        return protocol + path;
    }

    @Mcp.Resource(
            uri = "docs://{collection}/{documentId}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource6(@Mcp.TemplateParam("documentId") String id, String collection) {
        return collection + "/" + id;
    }

    @Mcp.Resource(
            uri = "manuals://documents/{document.id}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource7(@Mcp.TemplateParam("document.id") String id) {
        return id;
    }

    @Mcp.Resource(
            uri = "manuals://encoded/{document%2Did}/{document%2did}",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource8(@Mcp.TemplateParam("document%2did") String second, @Mcp.TemplateParam("document%2Did") String first) {
        return first + "/" + second;
    }
}
