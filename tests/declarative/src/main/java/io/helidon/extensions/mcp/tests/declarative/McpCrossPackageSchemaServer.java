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
import io.helidon.extensions.mcp.server.McpToolResult;
import io.helidon.extensions.mcp.tests.declarative.models.Event;

@Mcp.Server
@Mcp.Path("/crossPackageSchema")
class McpCrossPackageSchemaServer {
    @Mcp.Tool("Returns the event name")
    String eventName(Event event) {
        return event.name();
    }

    @Mcp.Tool("Returns the invoice for a billing event")
    String invoice(io.helidon.extensions.mcp.tests.declarative.billing.Event event) {
        return event.invoice();
    }

    @Mcp.Tool("Returns a sample event")
    @Mcp.ToolOutputSchema(Event.class)
    McpToolResult sampleEvent() {
        return McpToolResult.builder().structuredContent(new Event("Meeting")).build();
    }

    @Mcp.Tool("Returns the supplied event")
    @Mcp.ToolOutputSchema(Event.class)
    McpToolResult echoEvent(Event event) {
        return McpToolResult.builder().structuredContent(event).build();
    }
}
