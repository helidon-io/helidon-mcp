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

import java.util.concurrent.atomic.AtomicInteger;

import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpRequest;
import io.helidon.extensions.mcp.server.McpToolRequest;
import io.helidon.service.registry.Service;

@Mcp.Server("handler-scope")
@Mcp.Path("/handler-scope")
@Service.PerLookup
class McpHandlerScopeServer {
    private final AtomicInteger count = new AtomicInteger();

    @Mcp.Tool("Increment the server counter")
    String increment() {
        return Integer.toString(count.incrementAndGet());
    }

    @Mcp.Resource(uri = "file://counter", description = "Server counter", mediaType = "text/plain")
    String counter() {
        return Integer.toString(count.get());
    }

    @Mcp.Server("standalone-scope")
    @Mcp.Path("/standalone-scope")
    static class Standalone {
        private final AtomicInteger count = new AtomicInteger();

        @Mcp.Tool("General request")
        @Mcp.Name("general")
        String identify(McpRequest request) {
            return "general";
        }

        @Mcp.Tool("Tool request")
        @Mcp.Name("specific")
        String identify(McpToolRequest request) {
            return "specific";
        }

        @Mcp.Tool("Increment the server counter")
        String increment() {
            return Integer.toString(count.incrementAndGet());
        }

        @Mcp.Resource(uri = "file://counter", description = "Server counter", mediaType = "text/plain")
        String counter() {
            return Integer.toString(count.get());
        }
    }

    @Service.Singleton
    static class Consumer {
        @Service.Inject
        Standalone server;
    }

    @Mcp.Server("shared-handler")
    @Mcp.Path("/shared-handler")
    static class Second {
    }

    @Mcp.Register(McpHandlerScopeServer.class)
    @Mcp.Register(Second.class)
    static class SharedCounter {
        private final AtomicInteger count = new AtomicInteger();

        int count() {
            return count.get();
        }

        @Mcp.Tool("Increment the shared counter")
        @Mcp.Name("shared-increment")
        String increment() {
            return Integer.toString(count.incrementAndGet());
        }
    }

    @Mcp.Register(McpHandlerScopeServer.class)
    @Service.PerRequest
    static class RequestCounter {
        private int count;

        @Mcp.Tool("Increment the request counter")
        @Mcp.Name("request-increment")
        String increment() {
            return Integer.toString(++count);
        }
    }
}
