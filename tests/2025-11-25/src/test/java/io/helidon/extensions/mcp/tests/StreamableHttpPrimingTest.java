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

import java.util.List;

import io.helidon.extensions.mcp.server.McpServerFeature;
import io.helidon.extensions.mcp.server.McpToolResult;
import io.helidon.http.Header;
import io.helidon.http.HeaderName;
import io.helidon.http.HeaderNames;
import io.helidon.http.HeaderValues;
import io.helidon.http.Status;
import io.helidon.webclient.http1.Http1Client;
import io.helidon.webserver.http.HttpRouting;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpRoute;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.isEmptyOrNullString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertAll;

@ServerTest
class StreamableHttpPrimingTest {
    private static final HeaderName SESSION_ID = HeaderNames.create("Mcp-Session-Id");
    private static final String ACCEPT = "application/json, text/event-stream";
    private static final Header VERSION = HeaderValues.create("Mcp-Protocol-Version", "2025-11-25");

    private final Http1Client client;

    StreamableHttpPrimingTest(Http1Client client) {
        this.client = client;
    }

    @SetUpRoute
    static void routing(HttpRouting.Builder routing) {
        var server = McpServerFeature.builder()
                .path("/")
                .stateless(true)
                .addTool(tool -> tool.name("progress")
                        .description("Send a progress notification")
                        .schema("")
                        .tool(request -> {
                            var progress = request.features().progress();
                            progress.total(1);
                            progress.send(1);
                            return McpToolResult.create("done");
                        }))
                .buildPrototype();
        routing.addFeature(McpServerFeature.create(server))
                .addFeature(McpServerFeature.builder()
                                    .from(server)
                                    .path("/streamable")
                                    .legacyHttpSseTransportEnabled(false));
    }

    @Test
    void primesEachStreamBeforeProgress() {
        Header sessionId = initialize();

        var first = progressEvents("/", 2, sessionId, VERSION);
        var second = progressEvents("/", 3, sessionId);

        String firstId = primingId(first);
        String secondId = primingId(second);
        assertThat(secondId, not(is(firstId)));
    }

    @Test
    void primesStatelessStreamWithVersionHeader() {
        var events = progressEvents("/", 1, VERSION);

        primingId(events);
    }

    @Test
    void primesStreamWithLegacyTransportDisabled() {
        primingId(progressEvents("/streamable", 1, VERSION));
    }

    @Test
    void rejectsStatelessStreamResumption() {
        String eventId = primingId(progressEvents("/", 1, VERSION));

        try (var response = client.get()
                .header(HeaderNames.ACCEPT, "text/event-stream")
                .header(VERSION)
                .header(HeaderValues.create("Last-Event-ID", eventId))
                .keepAlive(false)
                .request()) {
            assertAll(
                    () -> assertThat(response.status(), is(Status.METHOD_NOT_ALLOWED_405)),
                    () -> assertThat(response.headers().first(HeaderNames.CACHE_CONTROL).orElse(""), is("no-store"))
            );
        }
    }

    private static String primingId(List<String> events) {
        assertThat(events, hasSize(3));
        var fields = events.getFirst().lines().toList();
        String id = fields.stream()
                .filter(field -> field.startsWith("id:"))
                .map(field -> field.substring(3).strip())
                .findFirst()
                .orElse("");
        assertAll(
                () -> assertThat(id, not(isEmptyOrNullString())),
                () -> assertThat(fields.stream().filter(field -> field.startsWith("data:")).toList(),
                                 contains(anyOf(is("data:"), is("data: ")))),
                () -> assertThat(events.get(1), containsString("\"notifications/progress\"")),
                () -> assertThat(events.getLast(), containsString("\"result\""))
        );
        return id;
    }

    private Header initialize() {
        String request = """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"%s",
                 "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}
                """.formatted(VERSION.get());
        Header sessionId;
        try (var response = client.post()
                .header(HeaderNames.ACCEPT, ACCEPT)
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .submit(request)) {
            assertThat(response.status(), is(Status.OK_200));
            sessionId = response.headers().get(SESSION_ID);
        }
        try (var response = client.post()
                .header(HeaderNames.ACCEPT, ACCEPT)
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .header(sessionId)
                .header(VERSION)
                .submit("""
                        {"jsonrpc":"2.0","method":"notifications/initialized"}
                        """)) {
            assertThat(response.status(), is(Status.ACCEPTED_202));
        }
        return sessionId;
    }

    private List<String> progressEvents(String path, int id, Header... headers) {
        String request = """
                {"jsonrpc":"2.0","id":%d,"method":"tools/call","params":{"name":"progress",
                 "arguments":{},"_meta":{"progressToken":"token"}}}
                """.formatted(id);
        var post = client.post(path)
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .header(HeaderNames.ACCEPT, ACCEPT);
        for (Header header : headers) {
            post.header(header);
        }
        try (var response = post.submit(request)) {
            assertThat(response.status(), is(Status.OK_200));
            String body = response.entity().as(String.class);
            return List.of(body.split("\\r?\\n\\r?\\n"));
        }
    }
}
