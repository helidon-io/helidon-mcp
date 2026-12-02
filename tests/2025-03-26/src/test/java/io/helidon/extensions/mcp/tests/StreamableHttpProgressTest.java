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
import static org.hamcrest.Matchers.is;

@ServerTest
class StreamableHttpProgressTest {
    private final Http1Client client;

    StreamableHttpProgressTest(Http1Client client) {
        this.client = client;
    }

    @SetUpRoute
    static void routing(HttpRouting.Builder routing) {
        routing.addFeature(McpServerFeature.builder()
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
                                           })));
    }

    @Test
    void statelessStreamWithoutVersionHeaderStartsWithProgress() {
        String request = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"progress",
                 "arguments":{},"_meta":{"progressToken":"token"}}}
                """;

        try (var response = client.post()
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .header(HeaderNames.ACCEPT, "application/json, text/event-stream")
                .submit(request)) {
            assertThat(response.status(), is(Status.OK_200));
            String firstEvent = response.entity().as(String.class).split("\\r?\\n\\r?\\n", 2)[0];
            assertThat(firstEvent, containsString("\"notifications/progress\""));
        }
    }
}
