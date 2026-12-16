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
import io.helidon.http.HeaderNames;
import io.helidon.http.HeaderValues;
import io.helidon.http.Status;
import io.helidon.webclient.http1.Http1Client;
import io.helidon.webserver.http.HttpRouting;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpRoute;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;

@ServerTest
class StreamableHttpProgressTest {
    @SetUpRoute
    static void routing(HttpRouting.Builder routing) {
        routing.addFeature(McpServerFeature.builder()
                                   .path("/streamable")
                                   .legacyHttpSseTransportEnabled(false)
                                   .stateless(true)
                                   .addTool(tool -> tool.name("progress")
                                           .description("Send a progress notification")
                                           .schema("")
                                           .tool(request -> {
                                               var progress = request.features().progress();
                                               progress.total(1);
                                               progress.send(1);
                                               return McpToolResult.create("done");
                                           })));
    }

    @Test
    void streamsProgressWithLegacyTransportDisabled(Http1Client client) {
        String request = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"progress",
                 "arguments":{},"_meta":{"progressToken":"token"}}}
                """;
        try (var response = client.post("/streamable")
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .header(HeaderNames.ACCEPT, "application/json, text/event-stream")
                .header(HeaderValues.create("Mcp-Protocol-Version", "2025-11-25"))
                .submit(request)) {
            assertThat(response.status(), is(Status.OK_200));
            assertThat(response.headers().get(HeaderNames.CONTENT_TYPE).get(), startsWith("text/event-stream"));
            String body = response.entity().as(String.class);
            var events = List.of(body.split("\\r?\\n\\r?\\n"));
            assertThat(events, hasSize(2));
            assertThat(events.getFirst(), containsString("\"notifications/progress\""));
            assertThat(events.getLast(), containsString("\"result\""));
        }
    }
}
