/*
 * Copyright (c) 2026 Oracle and/or its affiliates.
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

package io.helidon.extensions.mcp.tests;

import java.util.Collections;
import java.util.Map;
import java.util.stream.Stream;

import io.helidon.extensions.mcp.tests.common.RequiredParamServer;
import io.helidon.http.HeaderName;
import io.helidon.http.HeaderNames;
import io.helidon.http.Status;
import io.helidon.json.JsonArray;
import io.helidon.json.JsonBoolean;
import io.helidon.json.JsonNull;
import io.helidon.json.JsonNumber;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonString;
import io.helidon.json.JsonValue;
import io.helidon.jsonrpc.core.JsonRpcError;
import io.helidon.webclient.jsonrpc.JsonRpcClient;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.http.HttpRouting;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpRoute;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;

@ServerTest
class McpSdkStreamableRequiredParamTest extends AbstractMcpSdkTest {
    private static final HeaderName SESSION_ID_HEADER = HeaderNames.create("Mcp-Session-Id");

    private final McpSyncClient client;
    private final JsonRpcClient jsonRpcClient;

    McpSdkStreamableRequiredParamTest(WebServer server, JsonRpcClient jsonRpcClient) {
        client = McpClient.sync(streamable(server.port())).build();
        client.initialize();
        this.jsonRpcClient = jsonRpcClient;
    }

    @Override
    McpSyncClient client() {
        return client;
    }

    @SetUpRoute
    static void routing(HttpRouting.Builder builder) {
        RequiredParamServer.setUpRoute(builder);
    }

    @Test
    void testMissingSingleRequiredParam() {
        var result = client().callTool(McpSchema.CallToolRequest.builder()
                                               .name("single-required-param-tool")
                                               .build());
        assertThat(result.isError(), is(true));

        var content = result.content().getFirst();
        assertThat(content, instanceOf(McpSchema.TextContent.class));

        McpSchema.TextContent text = (McpSchema.TextContent) content;
        assertThat(text.text(), is("Missing required parameter: mandatory"));
    }

    @Test
    void testMissingMultipleRequiredParams() {
        var result = client().callTool(McpSchema.CallToolRequest.builder()
                                               .name("multiple-required-params-tool")
                                               .build());
        assertThat(result.isError(), is(true));

        var content = result.content().getFirst();
        assertThat(content, instanceOf(McpSchema.TextContent.class));

        McpSchema.TextContent text = (McpSchema.TextContent) content;
        assertThat(text.text(), is("Missing required parameters: a, b"));
    }

    @Test
    void testPartiallyMissingRequiredParams() {
        var request = new McpSchema.CallToolRequest("multiple-required-params-tool", Map.of("a", "x"));
        var result = client().callTool(request);
        assertThat(result.isError(), is(true));

        McpSchema.TextContent text = (McpSchema.TextContent) result.content().getFirst();
        assertThat(text.text(), is("Missing required parameter: b"));
    }

    @Test
    void testRequiredNullableParamProvided() {
        var request = new McpSchema.CallToolRequest("single-required-param-tool", Collections.singletonMap("mandatory", null));
        var result = client().callTool(request);
        assertThat(result.isError(), is(false));

        McpSchema.TextContent text = (McpSchema.TextContent) result.content().getFirst();
        assertThat(text.text(), is("mandatory="));
    }

    @Test
    void testRequiredParamsProvided() {
        var result = client().callTool(McpSchema.CallToolRequest.builder()
                                               .name("multiple-required-params-tool")
                                               .arguments(Map.<String, Object>of("a", "x", "b", 42))
                                               .build());
        assertThat(result.isError(), is(false));

        var content = result.content().getFirst();
        assertThat(content, instanceOf(McpSchema.TextContent.class));

        McpSchema.TextContent text = (McpSchema.TextContent) content;
        assertThat(text.text(), is("a=x|b=42"));
    }

    @Test
    void testRawOmittedArgumentsMissingRequiredParam() {
        String sessionId = initializeRawSession();
        try (var response = jsonRpcClient.rpcMethod("tools/call")
                .rpcId(2)
                .header(SESSION_ID_HEADER, sessionId)
                .param("name", "single-required-param-tool")
                .submit()) {
            assertThat(response.status(), is(Status.OK_200));
            assertThat(response.error().isEmpty(), is(true));

            JsonObject result = response.result()
                    .map(value -> value.asJsonObject())
                    .orElseThrow();
            assertThat(result.booleanValue("isError").orElseThrow(), is(true));
            String text = result.arrayValue("content")
                    .flatMap(content -> content.get(0))
                    .map(JsonValue::asObject)
                    .flatMap(content -> content.stringValue("text"))
                    .orElseThrow();
            assertThat(text, is("Missing required parameter: mandatory"));
        }
    }

    @Test
    void testRawOmittedArgumentsOptionalParamTool() {
        String sessionId = initializeRawSession();
        try (var response = jsonRpcClient.rpcMethod("tools/call")
                .rpcId(3)
                .header(SESSION_ID_HEADER, sessionId)
                .param("name", "optional-param-tool")
                .submit()) {
            assertThat(response.status(), is(Status.OK_200));
            assertThat(response.error().isEmpty(), is(true));

            JsonObject result = response.result()
                    .map(value -> value.asJsonObject())
                    .orElseThrow();
            assertThat(result.booleanValue("isError").orElseThrow(), is(false));
            String text = result.arrayValue("content")
                    .flatMap(content -> content.get(0))
                    .map(JsonValue::asObject)
                    .flatMap(content -> content.stringValue("text"))
                    .orElseThrow();
            assertThat(text, is("optional="));
        }
    }

    @ParameterizedTest
    @MethodSource("malformedArguments")
    void testRawMalformedArgumentsReturnsProtocolError(JsonValue malformedArguments) {
        String sessionId = initializeRawSession();
        try (var response = jsonRpcClient.rpcMethod("tools/call")
                .rpcId(4)
                .header(SESSION_ID_HEADER, sessionId)
                .param("name", "single-required-param-tool")
                .param("arguments", malformedArguments)
                .submit()) {
            assertThat(response.status(), is(Status.OK_200));
            assertThat(response.result().isEmpty(), is(true));

            JsonRpcError error = response.error().orElseThrow();
            assertThat(error.code(), is(JsonRpcError.INVALID_PARAMS));
            assertThat(error.message(), is("Tool arguments must be a JSON object"));
        }
    }

    @Test
    void testRawMalformedArgumentsOptionalToolReturnsProtocolError() {
        String sessionId = initializeRawSession();
        try (var response = jsonRpcClient.rpcMethod("tools/call")
                .rpcId(5)
                .header(SESSION_ID_HEADER, sessionId)
                .param("name", "optional-param-tool")
                .param("arguments", JsonArray.empty())
                .submit()) {
            assertThat(response.status(), is(Status.OK_200));
            assertThat(response.result().isEmpty(), is(true));

            JsonRpcError error = response.error().orElseThrow();
            assertThat(error.code(), is(JsonRpcError.INVALID_PARAMS));
            assertThat(error.message(), is("Tool arguments must be a JSON object"));
        }
    }

    private static Stream<JsonValue> malformedArguments() {
        return Stream.of(
                JsonArray.empty(),
                JsonString.create("invalid"),
                JsonNumber.create(42),
                JsonBoolean.TRUE,
                JsonNull.instance());
    }

    private String initializeRawSession() {
        JsonObject clientInfo = JsonObject.builder()
                .set("name", "raw-test-client")
                .set("version", "1.0.0")
                .build();
        try (var response = jsonRpcClient.rpcMethod("initialize")
                .rpcId(1)
                .param("protocolVersion", "2025-06-18")
                .param("capabilities", JsonObject.empty())
                .param("clientInfo", clientInfo)
                .submit()) {
            assertThat(response.status(), is(Status.OK_200));
            assertThat(response.error().isEmpty(), is(true));
            return response.headers().get(SESSION_ID_HEADER).values();
        }
    }
}
