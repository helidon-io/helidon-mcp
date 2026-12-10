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
import io.helidon.extensions.mcp.tests.declarative.handlers.SplitHandlers;

@Mcp.Server(value = "split-server", handlers = {SplitHandlers.Tools.class, SplitHandlers.Resources.class})
@Mcp.Path("/split-server")
class McpSplitServer {
    @Mcp.Tool("Tool declared on the server")
    @Mcp.Name("local-update")
    String update() {
        return "local";
    }
}
