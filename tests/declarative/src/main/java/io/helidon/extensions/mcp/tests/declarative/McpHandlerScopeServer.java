/*
 * Copyright (c) 2026 Oracle and/or its affiliates.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 *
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
import io.helidon.service.registry.Service;

@Mcp.Server("handler-scope")
@Mcp.Path("/handler-scope")
class McpHandlerScopeServer {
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
