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
package io.helidon.extensions.mcp.tests.declarative;

import io.helidon.http.HeaderNames;
import io.helidon.http.HeaderValues;
import io.helidon.http.Status;
import io.helidon.json.JsonObject;
import io.helidon.jsonrpc.core.JsonRpcError;
import io.helidon.webclient.http1.Http1Client;
import io.helidon.webclient.jsonrpc.JsonRpcClient;
import io.helidon.webclient.jsonrpc.JsonRpcClientResponse;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;

@ServerTest
class McpStatelessAnnotationTest {
    private final JsonRpcClient statelessClient;
    private final JsonRpcClient statefulClient;

    McpStatelessAnnotationTest(WebServer server) {
        this.statelessClient = JsonRpcClient.create(client -> client.baseUri("http://localhost:"
                                                                                     + server.port()
                                                                                     + "/mcp-stateless-enabled"));
        this.statefulClient = JsonRpcClient.create(client -> client.baseUri("http://localhost:"
                                                                                    + server.port()
                                                                                    + "/mcp-stateless-disabled"));
    }

    @Test
    void legacyMessageRouteIsDisabled(Http1Client client) {
        try (var response = client.post("/mcp-stateless-enabled/message")
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .submit("{}")) {
            assertThat(response.status(), is(Status.NOT_FOUND_404));
        }
    }

    @Test
    void testStateless() {
        try (var response = statelessClient.rpcMethod("tools/list")
                .rpcId(1)
                .submit()) {
            assertThat(response.error().isEmpty(), is(true));
            assertThat(response.result().isEmpty(), is(false));
            int toolCount = response.result()
                    .map(result -> result.asJsonObject())
                    .flatMap(result -> result.arrayValue("tools"))
                    .map(tools -> tools.size())
                    .orElseThrow();
            assertThat(toolCount, is(1));
        }
    }

    @Test
    void testStateful() {
        try (var response = statefulClient.rpcMethod("tools/list")
                .rpcId(2)
                .submit()) {
            assertThat(response.error().isEmpty(), is(false));
            assertThat(response.error().map(error -> error.message()).orElseThrow(), is("Session not found"));
        }
    }

    @Test
    void setLogLevelWithoutSession() {
        var request = statefulClient.rpcMethod("logging/setLevel")
                .rpcId(3)
                .param("level", "info");

        try (var response = request.submit()) {
            assertSessionNotFound(response, 3);
        }
    }

    @Test
    void completeWithUnknownSession() {
        var request = statefulClient.rpcMethod("completion/complete")
                .rpcId(4)
                .header(HeaderNames.create("Mcp-Session-Id"), "unknown-session")
                .param("ref", JsonObject.builder().set("type", "ref/prompt").set("name", "prompt").build())
                .param("argument", JsonObject.builder().set("name", "argument").set("value", "a").build());

        try (var response = request.submit()) {
            assertSessionNotFound(response, 4);
        }
    }

    private static void assertSessionNotFound(JsonRpcClientResponse response, long requestId) {
        assertThat(response.status(), is(Status.NOT_FOUND_404));
        var error = response.error().orElseThrow(() -> new AssertionError("Missing JSON-RPC session error"));
        assertAll(
                () -> assertThat(response.asJsonObject().longValue("id").orElseThrow(), is(requestId)),
                () -> assertThat(error.code(), is(JsonRpcError.INVALID_REQUEST)),
                () -> assertThat(error.message(), is("Session not found")));
    }
}
