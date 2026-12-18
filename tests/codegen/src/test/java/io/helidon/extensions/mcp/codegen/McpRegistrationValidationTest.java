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

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;

import io.helidon.codegen.apt.AptProcessor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

class McpRegistrationValidationTest extends McpCompilationSupport {
    @ParameterizedTest
    @EnumSource(Component.class)
    void rejectsPrecompiledHandlers(Component component) throws IOException {
        Path library = Files.createDirectory(temp.resolve("library"));
        var handler = compile(library, CLASS_PATH, "-proc:none", "library.Handler", """
                package library;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.service.registry.Service;
                @Service.Singleton
                public class Handler {
                    %s public %s lookup(String keyword) { return null; }
                }
                """.formatted(component.annotation, component.returnType));
        assertTrue(handler.success(), () -> handler.diagnostics().toString());

        var server = compile(temp, CLASS_PATH + File.pathSeparator + library, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import library.Handler;
                @Mcp.Server
                @Mcp.Register(Handler.class)
                class Server { }
                """);
        assertCompilationError(server, "@Mcp.Register target library.Handler must be in the same annotation processing round");
    }

    @Test
    void rejectsRegisteringOnAPrecompiledServer() throws IOException {
        Path library = Files.createDirectory(temp.resolve("library"));
        var server = compile(library, CLASS_PATH, "-proc:none", "library.Server", """
                package library;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server public class Server { }
                """);
        assertTrue(server.success(), () -> server.diagnostics().toString());
        var handler = compile(temp, CLASS_PATH + File.pathSeparator + library, "-proc:full", "app.Handler", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Register(library.Server.class) class Handler {
                    @Mcp.Prompt("Lookup") String lookup() { return "ok"; }
                }
                """);
        assertCompilationError(handler, "@Mcp.Register target library.Server must be in the same annotation processing round");
    }

    @Test
    void rejectsHandlerGeneratedInALaterRound() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", List.of(new LaterRoundHandler(), new AptProcessor()),
                             sourceFile("app.Server", """
                                     package app;
                                     import io.helidon.extensions.mcp.server.Mcp;
                                     @Mcp.Server class Server { }
                                     """));
        assertCompilationError(result,
                               "target app.Server must be in the same annotation processing round as app.GeneratedHandler");
    }

    @Test
    void rejectsServerToServerRegistration() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server @Mcp.Register(Other.class) class Server { }
                @Mcp.Server class Other { }
                """);
        assertCompilationError(result, "@Mcp.Register must associate one @Mcp.Server with a handler class");
    }

    @Test
    void rejectsRegistrationWithoutAServer() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.First", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Register(Second.class) class First { }
                @Mcp.Register(First.class) class Second { }
                """);
        assertCompilationError(result, "@Mcp.Register must associate one @Mcp.Server with a handler class");
    }

    @Test
    void rejectsInterfaceAsHandler() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server @Mcp.Register(Handler.class) class Server { }
                interface Handler { @Mcp.Prompt("Lookup") String lookup(); }
                """);
        assertCompilationError(result, "@Mcp.Register must associate one @Mcp.Server with a handler class");
    }

    @ParameterizedTest
    @EnumSource(Placement.class)
    void rejectsHandlerWithoutComponents(Placement placement) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.service.registry.Service;
                @Mcp.Server %s class Server { }
                @Service.Singleton %s class Handler { }
                """.formatted(placement.onServer, placement.onHandler));
        assertCompilationError(result,
                               "MCP handler app.Handler must declare at least one tool, resource, prompt, or completion.");
    }

    @Test
    void rejectsHandlerWithOnlySubscriptionCallbacks() throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server {
                    @Mcp.Resource(uri = "file://note", description = "Note", mediaType = "text/plain")
                    String read() { return "note"; }
                }
                @Mcp.Register(Server.class) class Handler {
                    @Mcp.ResourceSubscriber("file://note") void subscribe() { }
                    @Mcp.ResourceUnsubscriber("file://note") void unsubscribe() { }
                }
                """);
        assertCompilationError(result, "must declare at least one tool, resource, prompt, or completion");
    }

    @ParameterizedTest
    @CsvSource({
            "ResourceSubscriber, int invalid() { return 0; }, Method invalid must return void",
            "ResourceUnsubscriber, void invalid(int value) { }, Parameter value is not supported"
    })
    void rejectsInvalidHandlerCallback(String annotation, String method, String diagnostic) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server class Server { }
                @Mcp.Register(Server.class) class Handler {
                    @Mcp.Resource(uri = "file://note", description = "Note", mediaType = "text/plain")
                    String read() { return "note"; }
                    @Mcp.%s("file://note") %s
                }
                """.formatted(annotation, method));
        assertCompilationError(result, diagnostic);
    }

    @ParameterizedTest
    @EnumSource(Component.class)
    void rejectsInvalidReturnTypeOnRegisteredHandler(Component component) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server @Mcp.Register(Handler.class) class Server { }
                class Handler { %s int invalid() { return 0; } }
                """.formatted(component.annotation));
        assertCompilationError(result, switch (component) {
            case TOOL, RESOURCE -> "Method invalid must return";
            case PROMPT, PROMPT_COMPLETION, RESOURCE_COMPLETION -> "Wrong return type for method: invalid";
        });
    }

    @ParameterizedTest
    @EnumSource(Component.class)
    void rejectsInaccessibleMethodAcrossPackages(Component component) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", List.of(),
                             sourceFile("app.Server", """
                                     package app;
                                     import io.helidon.extensions.mcp.server.Mcp;
                                     @Mcp.Server @Mcp.Register(lib.Handler.class) class Server { }
                                     """),
                             sourceFile("lib.Handler", """
                                     package lib;
                                     import io.helidon.extensions.mcp.server.Mcp;
                                     public class Handler { %s %s lookup() { return null; } }
                                     """.formatted(component.annotation, component.returnType)));
        assertCompilationError(result, "cannot be accessed from outside package");
    }

    @SupportedAnnotationTypes("*")
    private static class LaterRoundHandler extends AbstractProcessor {
        private boolean generated;

        @Override
        public SourceVersion getSupportedSourceVersion() {
            return SourceVersion.latestSupported();
        }

        @Override
        public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
            if (!generated && !round.processingOver()) {
                generated = true;
                try (var writer = processingEnv.getFiler().createSourceFile("app.GeneratedHandler").openWriter()) {
                    writer.write("""
                            package app;
                            import io.helidon.extensions.mcp.server.Mcp;
                            @Mcp.Register(Server.class) class GeneratedHandler {
                                @Mcp.Tool("Late tool") String late() { return "late"; }
                            }
                            """);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            return false;
        }
    }
}
