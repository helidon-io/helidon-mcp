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

package io.helidon.extensions.mcp.codegen;

import java.util.Set;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.spi.CodegenExtension;
import io.helidon.codegen.spi.CodegenExtensionProvider;
import io.helidon.common.types.TypeName;

import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_COMPLETION;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_PROMPT;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REGISTER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REGISTRATIONS;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_SERVER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL;

/**
 * MCP code generator provider.
 */
public class McpCodegenProvider implements CodegenExtensionProvider {
    /**
     * Public no-arg constructor required by {@link java.util.ServiceLoader}.
     */
    public McpCodegenProvider() {
    }

    @Override
    public Set<TypeName> supportedAnnotations() {
        return Set.of(MCP_SERVER, MCP_REGISTER, MCP_REGISTRATIONS, MCP_TOOL, MCP_RESOURCE, MCP_PROMPT, MCP_COMPLETION);
    }

    @Override
    public CodegenExtension create(CodegenContext ctx, TypeName generator) {
        return new McpCodegen(ctx);
    }
}

