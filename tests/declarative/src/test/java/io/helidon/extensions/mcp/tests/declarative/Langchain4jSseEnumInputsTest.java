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

import java.util.concurrent.TimeUnit;

import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import dev.langchain4j.mcp.client.transport.http.HttpMcpTransport;
import dev.langchain4j.mcp.protocol.McpClientMessage;
import org.junit.jupiter.api.AfterEach;

@ServerTest
@SuppressWarnings("removal")
class Langchain4jSseEnumInputsTest extends AbstractLangchain4jEnumInputsTest {
    private final HttpMcpTransport transport;

    Langchain4jSseEnumInputsTest(WebServer server) {
        var transport = new HttpMcpTransport.Builder()
                .sseUrl("http://localhost:" + server.port() + "/enum-inputs")
                .logRequests(true)
                .logResponses(true)
                .build();
        super(transport);
        this.transport = transport;
    }

    @AfterEach
    void disconnectSession() throws Exception {
        // A notification has no SSE reply. Wait for its HTTP acknowledgement before the superclass closes the client.
        transport.executeOperationWithResponse(new DisconnectNotification()).get(10, TimeUnit.SECONDS);
    }

    private static class DisconnectNotification extends McpClientMessage {
        DisconnectNotification() {
            // Helidon's disconnect method is outside LangChain4j's enum of standard MCP methods.
            super(null, null);
        }

        public String getMethod() {
            return "session/disconnect";
        }
    }
}
