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
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpCompilationTest {
    private static final String CLASS_PATH = System.getProperty("surefire.test.class.path");

    @TempDir
    Path temp;

    @Test
    void rejectsPrecompiledHandlers() throws IOException {
        Path library = Files.createDirectory(temp.resolve("library"));
        var handler = compile(library, CLASS_PATH, "-proc:none", "library.Handler", """
                package library;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.service.registry.Service;
                @Service.Singleton
                public class Handler {
                    @Mcp.Tool("Find an entry")
                    public String find(String keyword) { return keyword; }

                    @Mcp.Resource(uri = "file://item/{id}", description = "Item", mediaType = "text/plain")
                    public String item(String id) { return id; }
                }
                """);
        assertTrue(handler.success(), () -> handler.diagnostics().toString());

        var server = compile(temp, CLASS_PATH + File.pathSeparator + library, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import library.Handler;
                @Mcp.Server(handlers = Handler.class)
                class Server { }
                """);
        assertCompilationError(server, "must declare tools or resources and be compiled together");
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
        // This test's processor path does not contain the JSON Schema codegen extension.
        var server = compile(temp, CLASS_PATH, "-proc:full", "app.Server", """
                package app;
                import io.helidon.extensions.mcp.server.Mcp;
                import io.helidon.json.schema.JsonSchema;
                @Mcp.Server
                class Server {
                    @JsonSchema.Schema
                    record Entry(String value) { }

                    @Mcp.Tool("Return an entry")
                    @Mcp.ToolOutputSchema(Entry.class)
                    String read() { return "value"; }
                }
                """);
        assertCompilationError(server, "No generated JSON schema provider for app.Server.Entry");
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
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        var file = new SimpleJavaFileObject(URI.create("string:///" + name.replace('.', '/') + ".java"),
                                            JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        try (var fileManager = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            var options = List.of("-classpath", classPath, processing, "-d", output.toString());
            boolean success = compiler.getTask(null, fileManager, diagnostics, options, null, List.of(file)).call();
            return new Compilation(success, diagnostics.getDiagnostics());
        }
    }

    private record Compilation(boolean success, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
    }
}
