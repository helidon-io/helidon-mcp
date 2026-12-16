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

package io.helidon.extensions.mcp.server;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import io.helidon.builder.api.Option;
import io.helidon.builder.api.Prototype;

import static io.helidon.extensions.mcp.server.McpPagination.DEFAULT_PAGE_SIZE;
import static io.helidon.extensions.mcp.server.McpSampling.DEFAULT_MAX_TOOL_ITERATIONS;

/**
 * Configuration of an MCP server.
 */
@Prototype.Blueprint
@Prototype.IncludeDefaultMethods
@Prototype.CustomMethods(McpServerFeatureSupport.class)
@Prototype.Configured(McpServerConfigBlueprint.CONFIG_ROOT)
interface McpServerConfigBlueprint extends Prototype.Factory<McpServerFeature>, McpIcons {
    /**
     * Configuration root for an MCP server.
     */
    String CONFIG_ROOT = "mcp.server";

    /**
     * Server path configuration.
     *
     * @return path
     */
    @Option.Configured
    @Option.Default("/mcp")
    String path();

    /**
     * Server name configuration.
     *
     * @return name
     */
    @Option.Configured
    @Option.Default("mcp-server")
    String name();

    /**
     * Server version configuration.
     *
     * @return version
     */
    @Option.Configured
    @Option.Default("0.0.1")
    String version();

    /**
     * Human-readable description of this server.
     *
     * @return server description
     */
    @Option.Configured
    Optional<String> description();

    /**
     * Website URL for this server.
     *
     * @return website URL
     */
    @Option.Configured
    default Optional<String> websiteUrl() {
        return Optional.empty();
    }

    /**
     * Icons for this server.
     *
     * @return icons
     */
    @Override
    @Option.Singular
    @Option.Configured
    List<McpIcon> icons();

    /**
     * Enable stateless mode. MCP client are not required to go
     * through the initialization process and no sessions are created.
     *
     * @return stateless mode
     */
    @Option.Configured
    @Option.DefaultBoolean(false)
    boolean stateless();

    /**
     * Configure legacy HTTP+SSE independently of Streamable HTTP SSE responses (when enabled, apply the same
     * access rules to the server path and its {@code /message} subpath).
     * Clients that rely exclusively on the 2024-11-05 transport require this option.
     *
     * @return whether the legacy HTTP+SSE transport is enabled
     */
    @Option.Configured
    @Option.DefaultBoolean(true)
    default boolean legacyHttpSseTransportEnabled() {
        return true;
    }

    /**
     * Server tools page size configuration.
     *
     * @return page size
     */
    @Option.Configured
    @Option.DefaultInt(DEFAULT_PAGE_SIZE)
    @Option.Decorator(McpDecorators.PageSizeDecorator.class)
    int toolsPageSize();

    /**
     * Server prompts page size configuration.
     *
     * @return page size
     */
    @Option.Configured
    @Option.DefaultInt(DEFAULT_PAGE_SIZE)
    @Option.Decorator(McpDecorators.PageSizeDecorator.class)
    int promptsPageSize();

    /**
     * Server resources page size configuration.
     *
     * @return page size
     */
    @Option.Configured
    @Option.DefaultInt(DEFAULT_PAGE_SIZE)
    @Option.Decorator(McpDecorators.PageSizeDecorator.class)
    int resourcesPageSize();

    /**
     * Server resource templates page size configuration.
     *
     * @return page size
     */
    @Option.Configured
    @Option.DefaultInt(DEFAULT_PAGE_SIZE)
    @Option.Decorator(McpDecorators.PageSizeDecorator.class)
    int resourceTemplatesPageSize();

    /**
     * Timeout for resource subscriptions without a corresponding {@link McpResourceSubscriber}
     * that can control expiration.
     *
     * @return subscription timeout
     */
    @Option.Configured
    @Option.Default("PT2M")
    Duration subscriptionTimeout();

    /**
     * List of tools registered to this server.
     *
     * @return tools
     */
    @Option.Singular
    List<McpTool> tools();

    /**
     * List of prompts registered to this server.
     *
     * @return prompts
     */
    @Option.Singular
    List<McpPrompt> prompts();

    /**
     * List of resources registered to this server.
     *
     * @return resources
     */
    @Option.Singular
    List<McpResource> resources();

    /**
     * List of completions registered to this server.
     *
     * @return completions
     */
    @Option.Singular
    List<McpCompletion> completions();

    /**
     * List of resource subscribers.
     *
     * @return subscribers
     */
    @Option.Singular
    List<McpResourceSubscriber> resourceSubscribers();

    /**
     * List of resource unsubscribers.
     *
     * @return unsubscribers
     */
    @Option.Singular
    List<McpResourceUnsubscriber> resourceUnsubscribers();

    /**
     * Roots list request timeout. Default is five seconds.
     *
     * @return roots list timeout
     */
    @Option.Configured
    @Option.Default("PT5S")
    Duration rootListTimeout();

    /**
     * Instructions describing how to use the server and its features.
     *
     * @return instructions
     */
    @Option.Configured
    Optional<String> instructions();

    /**
     * Maximum number of sampling tool-execution rounds and cumulative tool executions. The value must be greater than zero.
     * Once either limit is reached, one additional request is sent with tool choice {@link McpToolChoice#NONE}. Default is
     * {@value McpSampling#DEFAULT_MAX_TOOL_ITERATIONS}.
     *
     * @return maximum sampling tool iterations
     */
    @Option.Configured
    @Option.DefaultInt(DEFAULT_MAX_TOOL_ITERATIONS)
    @Option.Decorator(McpDecorators.SamplingToolIterationsDecorator.class)
    int maxSamplingToolIterations();

    /**
     * Maximum number of concurrent request handled by sessions. Default is {@code 1000}.
     *
     * @return pool size
     */
    @Option.Configured
    @Option.DefaultInt(1000)
    @Option.Decorator(McpDecorators.PositiveValueDecorator.class)
    int maxRequestsPerSession();

    /**
     * Maximum number of concurrent session handled by the server. Default is {@code 1000}.
     *
     * @return pool size
     */
    @Option.Configured
    @Option.DefaultInt(1000)
    @Option.Decorator(McpDecorators.PositiveValueDecorator.class)
    int maxSessionCount();
}
