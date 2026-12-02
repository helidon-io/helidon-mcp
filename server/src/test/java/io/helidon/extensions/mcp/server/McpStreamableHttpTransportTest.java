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
package io.helidon.extensions.mcp.server;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import io.helidon.http.sse.SseEvent;
import io.helidon.json.JsonObject;
import io.helidon.webserver.jsonrpc.JsonRpcResponse;
import io.helidon.webserver.sse.SseSink;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class McpStreamableHttpTransportTest {
    @Test
    void concurrentSenderCannotOvertakePrimingEvent() throws Exception {
        JsonRpcResponse response = mock(JsonRpcResponse.class);
        var transport = new McpStreamableHttpTransport(response, true);
        var first = JsonObject.builder().set("jsonrpc", "2.0").set("id", 1).set("method", "ping").build();
        var second = JsonObject.builder().set("jsonrpc", "2.0").set("id", 2).set("method", "ping").build();
        var secondSend = new FutureTask<>(() -> transport.send(second), null);
        Thread sender = Thread.ofPlatform().daemon().unstarted(secondSend);
        var writes = new ConcurrentLinkedQueue<String>();
        SseSink sink = mock(SseSink.class);
        when(response.sink(SseSink.TYPE)).thenReturn(sink);
        doAnswer(invocation -> {
            SseEvent event = invocation.getArgument(0);
            if (event.id().isPresent()) {
                // Hold the primer before recording it, with the sink already visible to the other sender.
                sender.start();
                awaitContentionOrCompletion(sender);
            }
            writes.add((String) event.data());
            return sink;
        }).when(sink).emit(any(SseEvent.class));

        transport.send(first);
        secondSend.get(5, TimeUnit.SECONDS);

        List<String> events = List.copyOf(writes);
        assertAll(
                () -> assertThat(events.getFirst(), is("")),
                () -> assertThat(events.subList(1, events.size()), containsInAnyOrder(first.toString(), second.toString()))
        );
        verify(response).sink(SseSink.TYPE);
    }

    private static void awaitContentionOrCompletion(Thread sender) throws InterruptedException {
        var threads = ManagementFactory.getThreadMXBean();
        long owner = Thread.currentThread().threadId();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (sender.isAlive()) {
            var info = threads.getThreadInfo(sender.threadId());
            if (info == null || info.getLockOwnerId() == owner) {
                return;
            }
            if (System.nanoTime() - deadline >= 0) {
                throw new AssertionError("Second sender neither finished nor blocked behind the primer: " + info);
            }
            sender.join(Duration.ofMillis(1));
        }
    }
}
