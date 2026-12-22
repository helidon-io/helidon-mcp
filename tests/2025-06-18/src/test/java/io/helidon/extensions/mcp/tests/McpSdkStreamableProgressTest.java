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

package io.helidon.extensions.mcp.tests;

import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.helidon.extensions.mcp.tests.common.ProgressNotifications;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.http.HttpRouting;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpRoute;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertAll;

@ServerTest
class McpSdkStreamableProgressTest extends AbstractMcpSdkTest {
    private final McpSyncClient client;
    private final Queue<McpSchema.ProgressNotification> messages = new ConcurrentLinkedQueue<>();
    private final CountDownLatch progressReceived = new CountDownLatch(10);

    McpSdkStreamableProgressTest(WebServer server) {
        client = McpClient.sync(streamable(server.port()))
                .capabilities(McpSchema.ClientCapabilities.builder().build())
                .progressConsumer(notification -> {
                    messages.add(notification);
                    progressReceived.countDown();
                })
                .build();
    }

    @SetUpRoute
    static void routing(HttpRouting.Builder builder) {
        ProgressNotifications.setUpRoute(builder);
    }

    @Override
    McpSyncClient client() {
        return client;
    }

    @Test
    void testMcpSdkProgress() throws InterruptedException {
        McpSchema.CallToolRequest request = McpSchema.CallToolRequest.builder()
                .name("progress")
                .arguments(Map.of())
                .progressToken("atoken")
                .build();
        try (client) {
            client.initialize();

            client.callTool(request);

            // The SDK dispatches progress callbacks independently of the tool response.
            boolean complete = progressReceived.await(20, TimeUnit.SECONDS);
            var received = List.copyOf(messages);
            assertThat("Timed out waiting for progress notifications, received " + received, complete, is(true));
            assertAll(
                    () -> assertThat(received.stream().map(McpSchema.ProgressNotification::progress).toList(),
                                     containsInAnyOrder(10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0, 100.0)),
                    () -> assertThat(received.stream().map(McpSchema.ProgressNotification::progressToken).toList(),
                                     everyItem(is("atoken"))),
                    () -> assertThat(received.stream().map(McpSchema.ProgressNotification::message).toList(),
                                     everyItem(startsWith("Elapsed time is")))
            );
        }
    }
}
