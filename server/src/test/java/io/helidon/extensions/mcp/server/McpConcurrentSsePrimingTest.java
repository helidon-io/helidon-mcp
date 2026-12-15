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

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;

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

class McpConcurrentSsePrimingTest {
    private static final Duration STALL_TIMEOUT = Duration.ofMinutes(1);

    @Test
    void concurrentSenderCannotOvertakePrimingEvent() throws Exception {
        JsonRpcResponse response = mock(JsonRpcResponse.class);
        var transport = new McpStreamableHttpTransport(response, true);
        var first = JsonObject.builder().set("jsonrpc", "2.0").set("id", 1).set("method", "ping").build();
        var second = JsonObject.builder().set("jsonrpc", "2.0").set("id", 2).set("method", "ping").build();
        var primerEntered = new CountDownLatch(1);
        var senderReady = new CountDownLatch(1);
        var secondSend = new FutureTask<>(() -> {
            primerEntered.await();
            senderReady.countDown();
            transport.send(second);
            return null;
        });
        Thread sender = Thread.ofPlatform().name("mcp-second-sender").daemon().unstarted(secondSend);
        var writes = new ConcurrentLinkedQueue<String>();
        SseSink sink = mock(SseSink.class);
        when(response.sink(SseSink.TYPE)).thenReturn(sink);
        doAnswer(invocation -> {
            SseEvent event = invocation.getArgument(0);
            if (event.id().isPresent() && primerEntered.getCount() != 0) {
                // Hold the primer before recording it, with the sink already visible to the other sender.
                primerEntered.countDown();
                senderReady.await();
                awaitContentionOrCompletion(sender);
            }
            writes.add((String) event.data());
            return sink;
        }).when(sink).emit(any(SseEvent.class));

        var firstSend = new FutureTask<>(() -> {
            try {
                transport.send(first);
            } finally {
                primerEntered.countDown();
            }
        }, null);
        Thread firstSender = Thread.ofPlatform().name("mcp-first-sender").daemon().unstarted(firstSend);
        long deadline = System.nanoTime() + STALL_TIMEOUT.toNanos();
        try {
            sender.start();
            firstSender.start();
            firstSend.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            secondSend.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            throw new AssertionError("Timed out waiting for SSE sends: " + describe(firstSender) + "; " + describe(sender),
                                     e);
        } finally {
            primerEntered.countDown();
            senderReady.countDown();
            firstSend.cancel(true);
            secondSend.cancel(true);
        }

        List<String> events = List.copyOf(writes);
        assertAll(
                () -> assertThat(events.getFirst(), is("")),
                () -> assertThat(events.subList(1, events.size()), containsInAnyOrder(first.toString(), second.toString()))
        );
        verify(response).sink(SseSink.TYPE);
    }

    private static void awaitContentionOrCompletion(Thread sender) throws InterruptedException {
        while (sender.isAlive()) {
            // The sender has passed the test latch and can now be parked on a lock or blocked on a monitor.
            if (LockSupport.getBlocker(sender) != null || sender.getState() == Thread.State.BLOCKED) {
                return;
            }
            // Sample again while the sender is still running.
            sender.join(Duration.ofMillis(1));
        }
    }

    private static String describe(Thread sender) {
        return sender.getName() + " state=" + sender.getState() + " blocker=" + LockSupport.getBlocker(sender);
    }
}
