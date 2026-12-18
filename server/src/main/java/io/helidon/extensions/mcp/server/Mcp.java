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

import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.CLASS;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * This interface contains a set of annotations to define an MCP server.
 */
public final class Mcp {

    /**
     * Annotation to define an MCP server. An MCP Server aggregates several MCP
     * components like tools, prompts, resources and completions.
     * <p>
     * The primary components include:
     * <ul>
     *   <li>
     *       {@link io.helidon.extensions.mcp.server.Mcp.Tool} -
     *       Tool is a function that computes a set of inputs and return a result. MCP server uses tools to
     *       interact with the outside world to reach real time data through API calls, access to databases
     *       or performing any kind of computation.
     *   </li>
     *   <li>
     *       {@link io.helidon.extensions.mcp.server.Mcp.Prompt} -
     *       Prompt is a set of instruction using parameters. An MCP Prompt is often referred as a template.
     *       Associated with a {@link io.helidon.extensions.mcp.server.McpRole}, it is usually used by the
     *       client application to exercise the MCP server.
     *   </li>
     *   <li>
     *       {@link io.helidon.extensions.mcp.server.Mcp.Resource} -
     *       Resource shares data that provides context to LLM. Identified by a URI, a resource can be, as an example,
     *       a file or a web page. To create a {@code Resource Template}, the same annotation can be used.
     *       A {@code Resource Template} has a URI that contains parameters like {@code {parameter}}.
     *   </li>
     *   <li>
     *      {@link io.helidon.extensions.mcp.server.Mcp.Completion} -
     *      Completion helps client application to fulfilled {@code Prompt} arguments or {@code Resource Template} parameters.
     *      This way, the server can suggest where are resources located and which arguments can be used.
     *   </li>
     * </ul>
     * <p>
     * The MCP server can be configured using the following annotations:
     * <ul>
     *     <li>
     *         {@link io.helidon.extensions.mcp.server.Mcp.Description} -
     *         Set the optional human-readable MCP server description.
     *     </li>
     *     <li>
     *         {@link io.helidon.extensions.mcp.server.Mcp.Version} -
     *         Set the MCP server version. It will be communicated to MCP client when connecting to this server.
     *     </li>
     *     <li>
     *         {@link io.helidon.extensions.mcp.server.Mcp.WebsiteUrl} -
     *         Set the optional MCP server website URL.
     *     </li>
     *     <li>
     *         {@link io.helidon.extensions.mcp.server.Mcp.Icon} -
     *         Add icon metadata to the MCP server.
     *     </li>
     *     <li>
     *         {@link io.helidon.extensions.mcp.server.Mcp.Path} -
     *         Set the path that an MCP server will server request for. Paths are relative, the base URI is served
     *         by Helidon Webserver and can be configured accordingly.
     *     </li>
     *     <li>
     *         {@link io.helidon.extensions.mcp.server.Mcp.LegacyHttpSseTransportEnabled} -
     *         Configure support for the legacy HTTP+SSE transport.
     *     </li>
     * </ul>
     */
    @Target(TYPE)
    @Retention(CLASS)
    public @interface Server {
        /**
         * Name of the server.
         *
         * @return server name
         */
        String value() default "mcp-server";
    }

    /**
     * Associates a class that declares tools, resources, prompts, or completions with an MCP server.
     * On a {@link Server} class, the value identifies a handler class. On a handler class,
     * the value identifies the server that exposes its methods. Both classes must be compiled in the
     * same annotation processing round, and the handler must declare at least one supported component.
     * Without an explicit service scope, a server defaults to per-lookup and a self-registering handler to singleton.
     */
    @Target(TYPE)
    @Retention(CLASS)
    @Repeatable(Registrations.class)
    public @interface Register {
        /**
         * The handler or server class, depending on where this annotation is placed.
         *
         * @return the referenced class
         */
        Class<?> value();
    }

    /**
     * Container for repeated {@link Register} annotations.
     */
    @Target(TYPE)
    @Retention(CLASS)
    public @interface Registrations {
        /**
         * Registrations declared on this class.
         *
         * @return the registrations
         */
        Register[] value();
    }

    /**
     * Annotation to describe an MCP server, prompt argument, or generated JSON schema element.
     */
    @Target({TYPE, METHOD, FIELD, PARAMETER})
    @Retention(RUNTIME)
    public @interface Description {
        /**
         * Description of the annotated server or element.
         *
         * @return description
         */
        String value();
    }

    /**
     * Annotation to mark a tool method parameter as required.
     * <p>
     * The parameter name is emitted in the tool's {@code inputSchema.required} array,
     * advertising to clients that the argument must be supplied in {@code tools/call} requests.
     */
    @Target(PARAMETER)
    @Retention(RUNTIME)
    public @interface Required {
    }

    /**
     * Annotation to define the {@link io.helidon.extensions.mcp.server.Mcp.Server} version.
     */
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface Version {
        /**
         * Version of the server.
         *
         * @return server version
         */
        String value();
    }

    /**
     * Annotation to define the {@link io.helidon.extensions.mcp.server.Mcp.Server} website URL.
     */
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface WebsiteUrl {
        /**
         * Website URL of the server.
         *
         * @return server website URL
         */
        String value();
    }

    /**
     * Configure the legacy HTTP+SSE transport, enabled by default.
     * Streamable HTTP can still use server-sent events when this transport is disabled.
     */
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface LegacyHttpSseTransportEnabled {
        /**
         * Whether to accept clients using the 2024-11-05 HTTP+SSE transport.
         *
         * @return whether the legacy transport is enabled
         */
        boolean value() default true;
    }

    /**
     * Annotation to set the {@link io.helidon.extensions.mcp.server.Mcp.Server} stateless mode.
     */
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface Stateless {
        /**
         * Activate the stateless mode.
         *
         * @return whether the server is stateless
         */
        boolean value() default true;
    }

    /**
     * Annotation to define the {@link io.helidon.extensions.mcp.server.Mcp.Server} path.
     */
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface Path {
        /**
         * Path of the server.
         *
         * @return server path
         */
        String value();
    }

    /**
     * Icon metadata for a server, tool, prompt, resource, or resource template.
     */
    @Target({TYPE, METHOD})
    @Retention(RUNTIME)
    @Repeatable(Icons.class)
    public @interface Icon {
        /**
         * Icon source. This must be an {@code http} or {@code https} URL, or a
         * {@code data} URI with a Base64-encoded payload.
         *
         * @return icon source
         */
        String value();

        /**
         * Icon MIME type.
         *
         * @return MIME type
         */
        String mimeType() default "";

        /**
         * Icon sizes, each formatted as {@code WxH} or {@code any}.
         *
         * @return icon sizes
         */
        String[] sizes() default {};

        /**
         * Optional icon theme.
         *
         * @return icon theme
         */
        McpIconTheme theme() default McpIconTheme.UNSPECIFIED;
    }

    /**
     * Container for repeating {@link io.helidon.extensions.mcp.server.Mcp.Icon} annotations.
     */
    @Target({TYPE, METHOD})
    @Retention(RUNTIME)
    public @interface Icons {
        /**
         * Icons for the annotated MCP component.
         *
         * @return icons
         */
        Icon[] value();
    }

    /**
     * Annotation to define an MCP Tool.
     * Declare the instance method on a {@link Server} or on a handler associated with it using {@link Register}.
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface Tool {
        /**
         * Description of the tool.
         *
         * @return tool name
         */
        String value();

        /**
         * Annotation title for the tool.
         *
         * @return the title
         */
        String title() default "";

        /**
         * If true, the tool does not modify its environment.
         *
         * @return the hint
         */
        boolean readOnlyHint() default false;

        /**
         * If true, the tool may perform destructive updates to its environment.
         * If false, the tool performs only additive updates. This property is
         * meaningful only when {@link #readOnlyHint()} is false.
         *
         * @return the hint
         */
        boolean destructiveHint() default true;

        /**
         * If true, calling the tool repeatedly with the same arguments
         * will have no additional effect on its environment. This property
         * is meaningful only when {@link #readOnlyHint()} is false.
         *
         * @return the hint
         */
        boolean idempotentHint() default false;

        /**
         * If true, this tool may interact with an  open world of external
         * entities. If false, the tool's domain of interaction is closed.
         * For example, the world of a web search tool is open, whereas that
         * of a memory tool is not.
         *
         * @return the hint
         */
        boolean openWorldHint() default true;
    }

    /**
     * Tool output schema.
     */
    public @interface ToolOutputSchema {
        /**
         * The tool output schema is a JSON schema that defines the tool content output.
         * The string must be compliant with
         * <a href="https://json-schema.org/draft/2020-12">JSON Schema Version 2020-12</a>.
         * If the output schema is defined, the tool must set {@link McpToolResult.Builder#structuredContent(Object)}.
         * <p>
         * Structured content for tool results, including output schemas, was introduced by the
         * <a href="https://modelcontextprotocol.io/specification/2025-06-18/server/tools">MCP 2025-06-18
         * specification</a>.
         *
         * @return the tool output schema
         */
        Class<?> value();
    }

    /**
     * Tool output schema.
     */
    public @interface ToolOutputSchemaText {
        /**
         * The tool output schema is a JSON schema that defines the tool content output.
         * The string must be compliant with
         * <a href="https://json-schema.org/draft/2020-12">JSON Schema Version 2020-12</a>.
         * If the output schema is defined, the tool must set {@link McpToolResult.Builder#structuredContent(Object)}.
         * <p>
         * Structured content for tool results, including output schemas, was introduced by the
         * <a href="https://modelcontextprotocol.io/specification/2025-06-18/server/tools">MCP 2025-06-18
         * specification</a>.
         *
         * @return the tool output schema
         */
        String value();
    }

    /**
     * Annotation to define an MCP Prompt.
     * Declare the instance method on a {@link Server} or on a handler associated with it using {@link Register}.
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface Prompt {
        /**
         * Description of the Prompt.
         *
         * @return name
         */
        String value();
    }

    /**
     * Annotation to define an MCP resource.
     * Declare the instance method on a {@link Server} or on a handler associated with it using {@link Register}.
     * <p>
     * This annotation supports two kinds of Resource:
     * <ul>
     *     <li>
     *         {@code Regular Resource} where the resource {@link java.net.URI} points to an MCP resource such as
     *         files, web page or any internal or external data.
     *     </li>
     *     <li>
     *         {@code Resource Template} where the resource {@code URI} contains parameter(s). Those templates are meant to be
     *         used by client application in order to discover regular resources. A resource template can not be read and
     *         provide resource content, they are hints to find regular resources.
     *     </li>
     * </ul>
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface Resource {
        /**
         * URI of the resource. Use parameter within curly bracket, like {@code {parameter}}, to create
         * a {@code Resource Template}. Use {@link TemplateParam} when a method parameter has a different name.
         *
         * @return name
         */
        String uri();

        /**
         * Media type of the resource.
         *
         * @return media type
         */
        String mediaType();

        /**
         * Description of the resource.
         *
         * @return description
         */
        String description();
    }

    /**
     * Binds a {@link String} parameter of a {@link Resource} method to a simple placeholder in its URI template.
     * For example, {@code @Mcp.TemplateParam("name")} binds to {@code {name}}. A query expansion such as
     * {@code {?name}} does not provide a simple placeholder.
     * Annotation processing reports an error on a parameter of any other type.
     * Unannotated string parameters bind by their Java parameter names.
     */
    @Target(PARAMETER)
    @Retention(RUNTIME)
    public @interface TemplateParam {
        /**
         * Name of the simple placeholder in the resource URI template, without the surrounding braces.
         * Annotation processing reports an error if the URI template has no matching simple placeholder.
         *
         * @return template variable name
         */
        String value();
    }

    /**
     * Annotation to define a completion for {@link io.helidon.extensions.mcp.server.Mcp.Prompt}
     * argument and {@link io.helidon.extensions.mcp.server.Mcp.Resource} template uri.
     * Declare the instance method on a {@link Server} or on a handler associated with it using {@link Register}.
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface Completion {
        /**
         * Resource URI template or Prompt name.
         *
         * @return uri or prompt name
         */
        String value();

        /**
         * The type of this completion. Defaults to
         * {@link io.helidon.extensions.mcp.server.McpCompletionType#PROMPT}.
         *
         * @return completion type
         */
        McpCompletionType type() default McpCompletionType.PROMPT;
    }

    /**
     * Defines a resource subscriber on a {@link Server} or a handler associated with it using {@link Register}.
     * Each resource URI can have at most one subscriber per server.
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface ResourceSubscriber {
        /**
         * Resource URI.
         *
         * @return uri of resource
         */
        String value();
    }

    /**
     * Defines a resource unsubscriber on a {@link Server} or a handler associated with it using {@link Register}.
     * Each resource URI can have at most one unsubscriber per server.
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface ResourceUnsubscriber {
        /**
         * Resource URI.
         *
         * @return uri of resource
         */
        String value();
    }

    /**
     * Annotation to define a {@code Prompt}, {@code Resource} or {@code Tool} name.
     */
    @Target(METHOD)
    @Retention(RUNTIME)
    public @interface Name {
        /**
         * Prompt, Resource or Tool name.
         *
         * @return name
         */
        String value();
    }

    /**
     * Annotation to define prompt content {@link io.helidon.extensions.mcp.server.McpRole}
     * when used on a prompt that return a {@code String}. Otherwise, this annotation is ignored.
     */
    @Target(METHOD)
    @Retention(CLASS)
    public @interface Role {
        /**
         * Role with {@code ASSISTANT} as default value.
         *
         * @return role
         */
        McpRole value() default McpRole.ASSISTANT;
    }

    /**
     * Annotation to define {@code Tools} page size.
     * <p>
     * Pagination occurs when client uses MCP listing methods. It enables the server to return results in smaller,
     * manageable chunks rather than delivering the entire dataset at once. This class maintains a map of pages, where each key
     * represents a unique cursor associated with a specific page. Each page also contains a cursor pointing to the next page in
     * the sequence.
     */
    @Target(TYPE)
    @Retention(CLASS)
    public @interface ToolsPageSize {
        /**
         * Configure page size for {@code Tool} list.
         *
         * @return page size
         */
        int value() default McpPagination.DEFAULT_PAGE_SIZE;
    }

    /**
     * Annotation to define {@code Prompts} page size.
     * <p>
     * Pagination occurs when client uses MCP listing methods. It enables the server to return results in smaller,
     * manageable chunks rather than delivering the entire dataset at once. This class maintains a map of pages, where each key
     * represents a unique cursor associated with a specific page. Each page also contains a cursor pointing to the next page in
     * the sequence.
     */
    @Target(TYPE)
    @Retention(CLASS)
    public @interface PromptsPageSize {
        /**
         * Configure page size for {@code Prompt} list.
         *
         * @return page size
         */
        int value() default McpPagination.DEFAULT_PAGE_SIZE;
    }

    /**
     * Annotation to define {@code Resources} page size.
     * <p>
     * Pagination occurs when client uses MCP listing methods. It enables the server to return results in smaller,
     * manageable chunks rather than delivering the entire dataset at once. This class maintains a map of pages, where each key
     * represents a unique cursor associated with a specific page. Each page also contains a cursor pointing to the next page in
     * the sequence.
     */
    @Target(TYPE)
    @Retention(CLASS)
    public @interface ResourcesPageSize {
        /**
         * Configure page size for {@code Resource} list.
         *
         * @return page size
         */
        int value() default McpPagination.DEFAULT_PAGE_SIZE;
    }

    /**
     * Annotation to define {@code Resource Templates} page size.
     * <p>
     * Pagination occurs when client uses MCP listing methods. It enables the server to return results in smaller,
     * manageable chunks rather than delivering the entire dataset at once. This class maintains a map of pages, where each key
     * represents a unique cursor associated with a specific page. Each page also contains a cursor pointing to the next page in
     * the sequence.
     */
    @Target(TYPE)
    @Retention(CLASS)
    public @interface ResourceTemplatesPageSize {
        /**
         * Configure page size for {@code Resource Template} list.
         *
         * @return page size
         */
        int value() default McpPagination.DEFAULT_PAGE_SIZE;
    }
}
