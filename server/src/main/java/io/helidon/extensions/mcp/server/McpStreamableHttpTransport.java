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
package io.helidon.extensions.mcp.server;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import io.helidon.http.HeaderValues;
import io.helidon.http.sse.SseEvent;
import io.helidon.json.JsonObject;
import io.helidon.webserver.jsonrpc.JsonRpcResponse;
import io.helidon.webserver.sse.SseSink;

import static io.helidon.extensions.mcp.server.McpJsonSerializer.prettyPrint;

final class McpStreamableHttpTransport implements McpTransport {
    private static final System.Logger LOGGER = System.getLogger(McpStreamableHttpTransport.class.getName());

    private final CountDownLatch latch;
    private final JsonRpcResponse response;
    private final boolean primeStream;
    private final ReentrantLock sendLock = new ReentrantLock();
    private volatile SseSink sseSink;

    McpStreamableHttpTransport(JsonRpcResponse response, boolean primeStream) {
        this.response = response;
        this.primeStream = primeStream;
        this.latch = new CountDownLatch(1);
    }

    @Override
    public void send(JsonObject object) {
        if (LOGGER.isLoggable(System.Logger.Level.DEBUG)) {
            LOGGER.log(System.Logger.Level.DEBUG, "Streamable Http:\n" + prettyPrint(object));
        }
        sendLock.lock();
        try {
            sink().emit(SseEvent.builder()
                                .name("message")
                                .data(object.toString())
                                .build());
        } finally {
            sendLock.unlock();
        }
    }

    @Override
    public void send(JsonRpcResponse response) {
        if (LOGGER.isLoggable(System.Logger.Level.DEBUG)) {
            LOGGER.log(System.Logger.Level.DEBUG, "Streamable Http:\n" + prettyPrint(response.asJsonObject()));
        }
        sendLock.lock();
        try {
            if (sseSink != null) {
                sseSink.emit(SseEvent.builder()
                                     .name("message")
                                     .data(response.asJsonObject().toString())
                                     .build());
                sseSink.close();
                return;
            }
            response.header(HeaderValues.CONTENT_TYPE_JSON);
            response.send();
        } finally {
            sendLock.unlock();
        }
    }

    @Override
    public boolean block(Duration timeout) {
        try {
            boolean completed = latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!completed) {
                if (LOGGER.isLoggable(System.Logger.Level.TRACE)) {
                    LOGGER.log(System.Logger.Level.TRACE, "Blocking timeout reached");
                }
            }
            return completed;
        } catch (InterruptedException e) {
            if (LOGGER.isLoggable(System.Logger.Level.TRACE)) {
                LOGGER.log(System.Logger.Level.TRACE, "Interrupted while blocking", e);
            }
            return false;
        }
    }

    @Override
    public void unblock() {
        latch.countDown();
    }

    boolean openedSseChannel() {
        return sseSink != null;
    }

    private SseSink sink() {
        if (sseSink == null) {
            response.header(HeaderValues.CONTENT_TYPE_EVENT_STREAM);
            sseSink = response.sink(SseSink.TYPE);
            if (primeStream) {
                sseSink.emit(SseEvent.builder().id(UUID.randomUUID().toString()).data("").build());
            }
        }
        return sseSink;
    }
}
