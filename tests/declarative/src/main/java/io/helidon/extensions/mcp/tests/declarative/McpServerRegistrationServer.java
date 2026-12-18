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

import java.util.List;

import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpCompletionType;
import io.helidon.service.registry.Service;

@Mcp.Server("server-registration")
@Mcp.Path("/server-registration")
@Mcp.Register(McpServerRegistrationServer.Books.class)
@Mcp.Register(McpServerRegistrationServer.Suggestions.class)
class McpServerRegistrationServer {
    @Service.Singleton
    static class Books {
        @Mcp.Tool("Find a book by title")
        @Mcp.Name("find-by-title")
        String find(String title) {
            return "book: " + title;
        }

        @Mcp.Tool("Find a book by ID")
        @Mcp.Name("find-by-id")
        String find(int id) {
            return "book #" + id;
        }

        @Mcp.Tool("Find a book by optional ID")
        @Mcp.Name("boxed-id")
        String find(Integer id) {
            return "boxed #" + id;
        }

        @Mcp.Tool("Filter by availability")
        @Mcp.Name("available")
        String filter(boolean available) {
            return "boolean:" + available;
        }

        @Mcp.Tool("Filter by optional availability")
        @Mcp.Name("boxed-available")
        String filter(Boolean available) {
            return "Boolean:" + available;
        }

        @Mcp.Tool("Match titles and IDs")
        String match(List<String> titles, List<Integer> ids) {
            return titles + ":" + ids;
        }

        @Mcp.Resource(uri = "book://{title}", description = "Book by title", mediaType = "text/plain")
        String book(String title) {
            return title;
        }
    }

    @Service.Singleton
    static class Suggestions {
        @Mcp.Prompt("Recommend a book")
        String recommend(String title) {
            return "read: " + title;
        }

        @Mcp.Completion(value = "book://{title}", type = McpCompletionType.RESOURCE)
        List<String> completeTitle(String title) {
            return List.of(title + " book");
        }
    }
}
