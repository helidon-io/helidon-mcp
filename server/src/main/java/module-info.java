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

import io.helidon.common.features.api.Features;
import io.helidon.common.features.api.HelidonFlavor;

/**
 * Helidon extension for MCP server module and API.
 */
@Features.Incubating
@Features.Name("MCP Server")
@Features.Description("Support for Model Context Protocol Server.")
@Features.Flavor({HelidonFlavor.SE, HelidonFlavor.MP})
module io.helidon.extensions.mcp.server {
    requires com.networknt.schema;
    requires org.mozilla.rhino;
    requires io.helidon.common;
    requires io.helidon.json;
    requires io.helidon.json.binding;
    requires io.helidon.webserver.sse;
    requires io.helidon.service.registry;
    requires io.helidon.jsonrpc.core;
    requires io.helidon.webserver.jsonrpc;
    requires io.helidon.webserver.cors;
    requires io.helidon.config.metadata;

    requires static io.helidon.common.features.api;

    exports io.helidon.extensions.mcp.server;
}
