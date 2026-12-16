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

import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpCompletionResult;

@Mcp.Server("handler-registration")
@Mcp.Path("/handler-registration")
class McpHandlerRegistrationServer {
    @Mcp.Register(McpHandlerRegistrationServer.class)
    static class Greetings {
        @Mcp.Tool("Greet a user")
        String greet(String name) {
            return "hello " + name;
        }

        @Mcp.Resource(uri = "file://greeting", description = "Greeting", mediaType = "text/plain")
        String greeting() {
            return "hello";
        }
    }

    @Mcp.Register(McpHandlerRegistrationServer.class)
    static class Prompts {
        @Mcp.Prompt("Introduce a user")
        String introduce(String name) {
            return "meet " + name;
        }

        @Mcp.Completion("introduce")
        McpCompletionResult completeName(String name) {
            return McpCompletionResult.create(name + " Smith");
        }
    }
}
