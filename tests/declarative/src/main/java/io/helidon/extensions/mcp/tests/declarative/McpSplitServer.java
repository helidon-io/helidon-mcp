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
import io.helidon.extensions.mcp.server.McpCompletionRequest;
import io.helidon.extensions.mcp.server.McpCompletionResult;
import io.helidon.extensions.mcp.server.McpPromptResult;
import io.helidon.extensions.mcp.tests.declarative.handlers.SplitHandlers;

/**
 * Server declaring its handlers explicitly.
 */
@Mcp.Server("split-server")
@Mcp.Path("/split-server")
@Mcp.Register(McpSplitServer.LocalHandlers.class)
@Mcp.Register(SplitHandlers.Tools.class)
@Mcp.Register(SplitHandlers.Resources.class)
@Mcp.Register(SplitHandlers.Suggestions.class)
public class McpSplitServer {
    @Mcp.Tool("Tool declared on the server")
    @Mcp.Name("local-update")
    String update() {
        return "local";
    }

    /**
     * Server named by the handlers instead.
     */
    @Mcp.Server("reverse-server")
    @Mcp.Path("/reverse-server")
    public static class ReverseServer {
        @Mcp.Tool("Tool declared on the server")
        @Mcp.Name("local-update")
        String update() {
            return "reverse";
        }
    }

    @Mcp.Register(ReverseServer.class)
    static class LocalHandlers {
        @Mcp.Tool("Echo a note")
        @Mcp.Resource(uri = "file://note/{text}", description = "Note by text", mediaType = "text/plain")
        String note(String text) {
            return text;
        }

        @Mcp.Resource(uri = "file://note", description = "Note", mediaType = "text/plain")
        String note() {
            return "note";
        }

        @Mcp.Prompt("Render a note")
        @Mcp.Name("note-prompt")
        McpPromptResult render(String text) {
            return McpPromptResult.builder().addTextContent("note: " + text).build();
        }

        @Mcp.Completion("state-prompt")
        McpCompletionResult complete(McpCompletionRequest request) {
            return McpCompletionResult.create("prompt: " + request.value());
        }
    }
}
