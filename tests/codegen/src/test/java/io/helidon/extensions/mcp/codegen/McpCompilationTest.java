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
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

import io.helidon.codegen.apt.AptProcessor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpCompilationTest {
    private static final String CLASS_PATH = System.getProperty("surefire.test.class.path");

    @TempDir
    Path temp;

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
    @EnumSource(Component.class)
    void rejectsInaccessibleMethodAcrossPackages(Component component) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full",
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

    @Test
    void rejectsMissingInputSchemaOnSingleClassServer() throws IOException {
        var server = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server
                class Server {
                    record Entry(String value) { }

                    @Mcp.Tool("Use an entry")
                    String read(Entry entry) { return entry.value(); }
                }
                """);
        assertCompilationError(server, "No generated JSON schema provider for app.Server.Entry");
    }

    @Test
    void rejectsMissingOutputProviderEvenWithSchemaAnnotation() throws IOException {
        Path library = Files.createDirectory(temp.resolve("library"));
        var dto = compile(library, CLASS_PATH, "-proc:none", "library.Entry", """
                package library;
                import io.helidon.json.schema.JsonSchema;
                @JsonSchema.Schema public record Entry(String value) { }
                """);
        assertTrue(dto.success(), () -> dto.diagnostics().toString());
        var server = compile(temp, CLASS_PATH + File.pathSeparator + library, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import library.Entry;
                @Mcp.Server
                class Server {
                    @Mcp.Tool("Return an entry")
                    @Mcp.ToolOutputSchema(Entry.class)
                    String read() { return "value"; }
                }
                """);
        assertCompilationError(server, "No generated JSON schema provider for library.Entry");
    }

    @ParameterizedTest
    @EnumSource(SchemaUse.class)
    void rejectsProviderForDifferentNestedDto(SchemaUse schemaUse) throws IOException {
        var result = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.json.schema.JsonSchema;
                @Mcp.Server class Server {
                    record Entry(String expected) { }
                    %s
                }
                class Other {
                    @JsonSchema.Schema record Entry(String unexpected) { }
                }
                """.formatted(schemaUse.method));
        assertTrue(Files.isRegularFile(temp.resolve("app/Entry__JsonSchema__ServiceDescriptor.java")),
                   () -> result.diagnostics().toString());
        assertCompilationError(result, "No generated JSON schema provider for app.Server.Entry");
    }

    @ParameterizedTest
    @EnumSource(SchemaUse.class)
    void requiresServiceDescriptorForSchemaProviderFromDependency(SchemaUse schemaUse) throws IOException {
        Path library = Files.createDirectory(temp.resolve("library"));
        var dto = compile(library, CLASS_PATH, "-proc:full", "library.Entry", """
                package library;
                import io.helidon.json.schema.JsonSchema;
                @JsonSchema.Schema public record Entry(String value) { }
                """);
        assertTrue(dto.success(), () -> dto.diagnostics().toString());

        String app = """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import library.Entry;
                @Mcp.Server class Server { %s }
                """.formatted(schemaUse.method);
        var complete = compile(Files.createDirectory(temp.resolve("complete")), CLASS_PATH + File.pathSeparator + library,
                               "-proc:full", "app.Server", app);
        assertTrue(complete.success(), () -> complete.diagnostics().toString());

        Path partial = Files.createDirectory(temp.resolve("partial"));
        Files.createDirectory(partial.resolve("library"));
        for (String file : List.of("library/Entry.class", "library/Entry__JsonSchema.class")) {
            Files.copy(library.resolve(file), partial.resolve(file));
        }
        var missingDescriptor = compile(temp, CLASS_PATH + File.pathSeparator + partial, "-proc:full", "app.Server", app);
        assertCompilationError(missingDescriptor,
                               "No service descriptor for the generated JSON schema provider for library.Entry");
    }

    private static void assertCompilationError(Compilation compilation, String message) {
        assertFalse(compilation.success(), "Expected compilation to fail");
        assertTrue(compilation.diagnostics().stream()
                           .anyMatch(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR
                                   && diagnostic.getMessage(Locale.ROOT).contains(message)),
                   () -> compilation.diagnostics().toString());
    }

    private static Compilation compile(Path output, String classPath, String processing, String name, String source)
            throws IOException {
        return compile(output, classPath, processing, sourceFile(name, source));
    }

    private static JavaFileObject sourceFile(String name, String source) {
        return new SimpleJavaFileObject(URI.create("string:///" + name.replace('.', '/') + ".java"),
                                        JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
    }

    private static Compilation compile(Path output, String classPath, String processing, JavaFileObject... files)
            throws IOException {
        return compile(output, classPath, processing, List.of(), files);
    }

    private static Compilation compile(Path output,
                                       String classPath,
                                       String processing,
                                       List<Processor> processors,
                                       JavaFileObject... files) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var fileManager = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            var options = List.of("-classpath", classPath, processing, "-d", output.toString());
            var task = compiler.getTask(null, fileManager, diagnostics, options, null, List.of(files));
            if (!processors.isEmpty()) {
                task.setProcessors(processors);
            }
            boolean success = task.call();
            return new Compilation(success, diagnostics.getDiagnostics());
        }
    }

    static Stream<Arguments> registrations() {
        return Stream.of(Component.values())
                .flatMap(component -> Stream.of(Placement.values()).map(placement -> Arguments.of(component, placement)));
    }

    private record Compilation(boolean success, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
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

    private enum SchemaUse {
        INPUT("@Mcp.Tool(\"Read\") String read(Entry entry) { return \"ok\"; }"),
        OUTPUT("@Mcp.Tool(\"Read\") @Mcp.ToolOutputSchema(Entry.class) String read() { return \"ok\"; }");

        private final String method;

        SchemaUse(String method) {
            this.method = method;
        }
    }

    private enum Placement {
        SERVER("@Mcp.Register(Handler.class)", ""),
        HANDLER("", "@Mcp.Register(Server.class)"),
        SERVER_REPEATED("@Mcp.Register(Handler.class) @Mcp.Register(Handler.class)", ""),
        HANDLER_REPEATED("", "@Mcp.Register(Server.class) @Mcp.Register(Server.class)"),
        BOTH("@Mcp.Register(Handler.class)", "@Mcp.Register(Server.class)");

        private final String onServer;
        private final String onHandler;

        Placement(String onServer, String onHandler) {
            this.onServer = onServer;
            this.onHandler = onHandler;
        }
    }

    private enum Component {
        TOOL("@Mcp.Tool(\"Lookup\") @Mcp.Name(\"lookup\")", "String", "addTool", "tool name: lookup"),
        RESOURCE("@Mcp.Resource(uri = \"file://lookup\", description = \"Lookup\", mediaType = \"text/plain\")",
                 "String", "addResource", "resource URI: file://lookup"),
        PROMPT("@Mcp.Prompt(\"Lookup\") @Mcp.Name(\"lookup\")", "String", "addPrompt", "prompt name: lookup"),
        PROMPT_COMPLETION("@Mcp.Completion(\"lookup\")", "java.util.List<String>", "addCompletion",
                          "completion reference: PROMPT:lookup"),
        RESOURCE_COMPLETION("@Mcp.Completion(value = \"lookup\", type = "
                                    + "io.helidon.extensions.mcp.server.McpCompletionType.RESOURCE)",
                            "java.util.List<String>", "addCompletion", "completion reference: RESOURCE:lookup");

        private final String annotation;
        private final String returnType;
        private final String registration;
        private final String identity;

        Component(String annotation, String returnType, String registration, String identity) {
            this.annotation = annotation;
            this.returnType = returnType;
            this.registration = registration;
            this.identity = identity;
        }
    }
}
