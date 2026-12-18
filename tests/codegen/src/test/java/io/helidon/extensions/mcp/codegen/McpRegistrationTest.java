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
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpRegistrationTest extends McpCompilationSupport {
    @ParameterizedTest
    @MethodSource("registrations")
    void registersComponentExactlyOnce(Component component, Placement placement) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server %s class Server { }
                @io.helidon.service.registry.Service.Singleton %s class Handler {
                    %s %s lookup() { return null; }
                }
                """.formatted(placement.onServer, placement.onHandler, component.annotation, component.returnType));
        assertTrue(result.success(), () -> result.diagnostics().toString());
        // A duplicate completion is overwritten by the runtime, so a successful client call alone cannot detect it.
        var generated = Files.readAllLines(temp.resolve("app/Server__McpServer.java"));
        assertEquals(1, generated.stream().filter(line -> line.contains("builder." + component.registration + "(")).count());
    }

    @Test
    void registersCallbacksOnceForRepeatedAndReciprocalLinks() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server @Mcp.Register(Handler.class) @Mcp.Register(Handler.class)
                class Server { }
                @Mcp.Register(Server.class) class Handler {
                    @Mcp.Resource(uri = "file://note", description = "Note", mediaType = "text/plain")
                    String read() { return "note"; }
                    @Mcp.ResourceSubscriber("file://note") void subscribe() { }
                    @Mcp.ResourceUnsubscriber("file://note") void unsubscribe() { }
                }
                """);
        assertTrue(result.success(), () -> result.diagnostics().toString());
        var generated = Files.readAllLines(temp.resolve("app/Server__McpServer.java"));
        assertEquals(1, generated.stream().filter(line -> line.contains("builder.addResourceSubscriber(")).count());
        assertEquals(1, generated.stream().filter(line -> line.contains("builder.addResourceUnsubscriber(")).count());
    }

    @Test
    void serverRegistersGenericHandler() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.service.registry.Service;

                @Mcp.Server
                @Mcp.Register(Tools.class)
                class Server { }

                @Service.PerLookup
                class Tools<T> {
                    @Mcp.Tool("Search")
                    String search(String keyword) { return keyword; }
                }
                """);
        assertTrue(result.success(), () -> result.diagnostics().toString());
        assertTrue(Files.isRegularFile(temp.resolve("app/Tools__ServiceDescriptor.class")));
        assertTrue(Files.readString(temp.resolve("app/Server__McpServer.java")).contains("builder.addTool("));
    }

    @Test
    void nestedGenericHandlerRegistersItself() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;

                @Mcp.Server
                class Server {
                    @Mcp.Register(Server.class)
                    static class Tools<T> {
                        @Mcp.Tool("Search")
                        String search(String keyword) { return keyword; }
                    }
                }
                """);
        assertTrue(result.success(), () -> result.diagnostics().toString());
        assertTrue(Files.isRegularFile(temp.resolve("app/Server_Tools__ServiceDescriptor.class")));
        assertTrue(Files.readString(temp.resolve("app/Server__McpServer.java")).contains("builder.addTool("));
    }
}
