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
package io.helidon.extensions.mcp.tests.declarative.handlers;

import java.util.List;

import io.helidon.common.media.type.MediaTypes;
import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpCompletionType;
import io.helidon.extensions.mcp.tests.declarative.McpSplitServer;
import io.helidon.json.binding.Json;
import io.helidon.json.schema.JsonSchema;
import io.helidon.service.registry.Service;

/**
 * Handler classes published through a single MCP server.
 */
public final class SplitHandlers {
    private SplitHandlers() {
    }

    /**
     * Tool holder with injected state.
     */
    @Service.Singleton
    @Mcp.Register(McpSplitServer.ReverseServer.class)
    public static class Tools {
        @Service.Inject
        State state;

        /**
         * Update the shared state.
         *
         * @param entry new value
         * @return updated value
         */
        @Mcp.Tool("Update the shared state")
        public String update(Entry entry) {
            state.value = entry.value();
            return state.value;
        }
    }

    /**
     * Resource holder with the same injected state.
     */
    @Mcp.Register(McpSplitServer.class)
    @Mcp.Register(McpSplitServer.ReverseServer.class)
    public static class Resources {
        @Service.Inject
        State state;

        /**
         * Read the shared state.
         *
         * @return current value
         */
        @Mcp.Resource(uri = "file://split-state",
                      description = "Shared state",
                      mediaType = MediaTypes.TEXT_PLAIN_VALUE)
        public String value() {
            return state.value;
        }
    }

    /**
     * Prompt and resource-template completion backed by the same state as the tool.
     */
    @Mcp.Register(McpSplitServer.ReverseServer.class)
    public static class Suggestions {
        @Service.Inject
        State state;

        /**
         * Render text with the current state.
         *
         * @param text prompt argument
         * @return prompt text
         */
        @Mcp.Prompt("Render the shared state")
        @Mcp.Name("state-prompt")
        public String render(String text) {
            return state.value + ": " + text;
        }

        /**
         * Complete note text using the current state.
         *
         * @param text partial note text
         * @return suggested values
         */
        @Mcp.Completion(value = "file://note/{text}", type = McpCompletionType.RESOURCE)
        public List<String> complete(String text) {
            return List.of(state.value + ": " + text);
        }
    }

    /**
     * Value sent to the tool.
     *
     * @param value new value
     */
    @Json.Entity
    @JsonSchema.Schema
    public record Entry(String value) {
    }

    @Service.Singleton
    static class State {
        volatile String value;
    }
}
