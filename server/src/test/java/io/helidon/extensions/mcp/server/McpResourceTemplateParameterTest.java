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

package io.helidon.extensions.mcp.server;

import io.helidon.common.media.type.MediaTypes;
import io.helidon.jsonrpc.core.JsonRpcParams;

import io.helidon.json.JsonObject;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;

class McpResourceTemplateParameterTest {
    private final McpResourceConfig.Builder builder = McpResourceConfig.builder()
            .name("name")
            .description("description")
            .mediaType(MediaTypes.TEXT_PLAIN)
            .resource(request -> McpResourceResult.create());

    @Test
    void testSimpleParameter() {
        JsonRpcParams params = JsonRpcParams.create(JsonObject.empty());
        McpResourceConfig resource = builder.uri("https://{path}").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));
        McpParameters parameters = template.parameters(params, "https://foo");

        assertThat(parameters.get("path").asString().get(), is("foo"));
    }

    @Test
    void testTwoParameter() {
        JsonRpcParams params = JsonRpcParams.create(JsonObject.empty());
        var resource = builder.uri("https://{foo}/{bar}").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));
        McpParameters parameters = template.parameters(params, "https://foo/bar");

        assertThat(parameters.get("foo").asString().get(), is("foo"));
        assertThat(parameters.get("bar").asString().get(), is("bar"));
    }

    @Test
    void extractsVariablesSeparatedByALiteralDot() {
        var resource = builder.uri("manuals://documents/{document.id}.{extension}").build();
        var template = new McpResourceTemplate(new McpResourceImpl(resource));

        var params = JsonRpcParams.create(JsonObject.empty());
        McpParameters parameters = template.parameters(params, "manuals://documents/report.pdf");

        assertAll(() -> assertThat(parameters.get("document.id").asString().get(), is("report")),
                  () -> assertThat(parameters.get("extension").asString().get(), is("pdf")),
                  () -> assertThat(template.matches("manuals://documents/reportXpdf"), is(false)));
    }

    @Test
    void testSpaceParameter() {
        JsonRpcParams params = JsonRpcParams.create(JsonObject.empty());
        var resource = builder.uri("https://{foo}/{bar}").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));
        McpParameters parameters = template.parameters(params, "https://foo foo/bar bar");

        assertThat(parameters.get("foo").asString().get(), is("foo foo"));
        assertThat(parameters.get("bar").asString().get(), is("bar bar"));
    }

    @Test
    void testMiddleParameter() {
        JsonRpcParams params = JsonRpcParams.create(JsonObject.empty());
        var resource = builder.uri("https://{foo}/path").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));
        McpParameters parameters = template.parameters(params, "https://foo/path");

        assertThat(parameters.get("foo").asString().get(), is("foo"));
    }

    @Test
    void testProtocolParameter() {
        JsonRpcParams params = JsonRpcParams.create(JsonObject.empty());
        var resource = builder.uri("{protocol}://{foo}").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));
        McpParameters parameters = template.parameters(params, "https://foo");

        assertThat(parameters.get("foo").asString().get(), is("foo"));
        assertThat(parameters.get("protocol").asString().get(), is("https"));
    }
}
