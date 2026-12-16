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
package io.helidon.extensions.mcp.codegen;

import java.io.IOException;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpDuplicateIdentityTest extends McpCompilationSupport {
    @Test
    void rejectsOverloadedToolsWithTheSameDefaultName() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server { }
                @Mcp.Register(Server.class) class Books {
                    @Mcp.Tool("Find by title") String find(String title) { return title; }
                    @Mcp.Tool("Find by ID") String find(int id) { return Integer.toString(id); }
                }
                """);
        assertCompilationError(result, "Duplicate MCP tool name: find in app.Books");
    }

    @ParameterizedTest
    @EnumSource(Component.class)
    void rejectsDuplicateIdentitiesInOneHandler(Component component) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.service.registry.Service;
                @Mcp.Server @Mcp.Register(Handler.class) class Server { }
                @Service.Singleton class Handler {
                    %1$s %2$s first() { return null; }
                    %1$s %2$s second() { return null; }
                }
                """.formatted(component.annotation, component.returnType));
        assertCompilationError(result, "Duplicate MCP " + component.identity + " in app.Handler");
    }

    @ParameterizedTest
    @EnumSource(Component.class)
    void rejectsDuplicateIdentitiesOnStandaloneServer(Component component) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server {
                    %1$s %2$s first() { return null; }
                    %1$s %2$s second() { return null; }
                }
                """.formatted(component.annotation, component.returnType));
        assertCompilationError(result, "Duplicate MCP " + component.identity + " in app.Server");
    }

    @ParameterizedTest
    @MethodSource("registrations")
    void rejectsConflictingHandlers(Component component, Placement placement) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server %s class Server { }
                @Mcp.Register(Server.class) class First {
                    %s %s first() { return null; }
                }
                %s class Handler {
                    %s %s second() { return null; }
                }
                """.formatted(placement.onServer, component.annotation, component.returnType,
                              placement.onHandler, component.annotation, component.returnType));
        assertCompilationError(result, "Duplicate MCP " + component.identity);
    }

    @ParameterizedTest
    @EnumSource(Component.class)
    void rejectsConflictWithServerMethod(Component component) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server { %1$s %2$s first() { return null; } }
                @Mcp.Register(Server.class) class Handler { %1$s %2$s second() { return null; } }
                """.formatted(component.annotation, component.returnType));
        assertCompilationError(result, "Duplicate MCP " + component.identity);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ResourceSubscriber", "ResourceUnsubscriber"})
    void rejectsDuplicateCallbacksInOneHandler(String annotation) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server { }
                @Mcp.Register(Server.class) class Handler {
                    @Mcp.Resource(uri = "file://note", description = "Note", mediaType = "text/plain")
                    String read() { return "note"; }
                    @Mcp.%1$s("file://note") void first() { }
                    @Mcp.%1$s("file://note") void second() { }
                }
                """.formatted(annotation));
        assertCompilationError(result, "Duplicate @Mcp." + annotation + " for URI: file://note");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ResourceSubscriber", "ResourceUnsubscriber"})
    void rejectsCallbackConflictBetweenServerAndHandler(String annotation) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server @Mcp.Register(Handler.class) class Server {
                    @Mcp.%1$s("file://note") void local() { }
                }
                @io.helidon.service.registry.Service.Singleton class Handler {
                    @Mcp.Resource(uri = "file://note", description = "Note", mediaType = "text/plain")
                    String read() { return "note"; }
                    @Mcp.%1$s("file://note") void external() { }
                }
                """.formatted(annotation));
        assertCompilationError(result, "Duplicate @Mcp." + annotation + " for URI: file://note");
    }

    @Test
    void allowsSameCompletionReferenceForDifferentTypes() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server {
                    %s java.util.List<String> complete() { return null; }
                }
                @Mcp.Register(Server.class) class Handler {
                    %s java.util.List<String> complete() { return null; }
                }
                """.formatted(Component.PROMPT_COMPLETION.annotation, Component.RESOURCE_COMPLETION.annotation));
        assertTrue(result.success(), () -> result.diagnostics().toString());
        var generated = Files.readAllLines(temp.resolve("app/Server__McpServer.java"));
        assertEquals(2, generated.stream().filter(line -> line.contains("builder.addCompletion(")).count());
    }
}
