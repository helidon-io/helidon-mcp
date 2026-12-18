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

import io.helidon.webserver.WebServer;
import io.helidon.webserver.testing.junit5.ServerTest;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

@ServerTest
class McpSdkSubscriptionsServerTest {
    @AutoClose
    private final McpSyncClient client;

    McpSdkSubscriptionsServerTest(WebServer server) {
        client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + server.port())
                                        .endpoint("/subscribers")
                                        .build())
                .build();
        client.initialize();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://myresource", "file://server-registered", "file://self-registered", "file://split"})
    void invokesSubscriptionCallbacksOnDeclaringServices(String uri) {
        var request = new McpSchema.ReadResourceRequest(uri);
        var initial = client.readResource(request);
        assertThat(((McpSchema.TextResourceContents) initial.contents().getFirst()).text(),
                   is(McpSubscribersServer.RESOURCE_CONTENT));

        client.subscribeResource(new McpSchema.SubscribeRequest(uri));
        var subscribed = client.readResource(request);
        assertThat(subscribed.contents().size(), is(1));
        assertThat(((McpSchema.TextResourceContents) subscribed.contents().getFirst()).text(), is("subscribed"));

        client.unsubscribeResource(new McpSchema.UnsubscribeRequest(uri));
        var unsubscribed = client.readResource(request);
        assertThat(((McpSchema.TextResourceContents) unsubscribed.contents().getFirst()).text(), is("unsubscribed"));
    }
}
