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
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import javax.annotation.processing.Processor;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.provider.Arguments;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

abstract class McpCompilationSupport {
    static final String CLASS_PATH = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));

    @TempDir
    Path temp;

    static void assertCompilationError(Compilation compilation, String message) {
        assertFalse(compilation.success(), "Expected compilation to fail");
        assertTrue(compilation.diagnostics().stream()
                           .anyMatch(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR
                                   && diagnostic.getMessage(Locale.ROOT).contains(message)),
                   () -> compilation.diagnostics().toString());
    }

    static Compilation compile(Path output, String classPath, String processing, String name, String source)
            throws IOException {
        return compile(output, classPath, processing, List.of(), sourceFile(name, source));
    }

    static JavaFileObject sourceFile(String name, String source) {
        return new SimpleJavaFileObject(URI.create("string:///" + name.replace('.', '/') + ".java"),
                                        JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
    }

    static Compilation compile(Path output,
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

    record Compilation(boolean success, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
    }

    enum Placement {
        SERVER("@Mcp.Register(Handler.class)", ""),
        HANDLER("", "@Mcp.Register(Server.class)"),
        SERVER_REPEATED("@Mcp.Register(Handler.class) @Mcp.Register(Handler.class)", ""),
        HANDLER_REPEATED("", "@Mcp.Register(Server.class) @Mcp.Register(Server.class)"),
        BOTH("@Mcp.Register(Handler.class)", "@Mcp.Register(Server.class)");

        final String onServer;
        final String onHandler;

        Placement(String onServer, String onHandler) {
            this.onServer = onServer;
            this.onHandler = onHandler;
        }
    }

    enum Component {
        TOOL("@Mcp.Tool(\"Lookup\") @Mcp.Name(\"lookup\")", "String", "addTool", "tool name: lookup"),
        RESOURCE("@Mcp.Resource(uri = \"file://lookup\", description = \"Lookup\", mediaType = \"text/plain\")",
                 "String", "addResource", "resource URI: file://lookup"),
        PROMPT("@Mcp.Prompt(\"Lookup\") @Mcp.Name(\"lookup\")", "String", "addPrompt", "prompt name: lookup"),
        PROMPT_COMPLETION("@Mcp.Completion(\"lookup\")", "java.util.List<String>", "addCompletion",
                          "completion reference: PROMPT:lookup"),
        RESOURCE_COMPLETION("@Mcp.Completion(value = \"lookup\", type = "
                                    + "io.helidon.extensions.mcp.server.McpCompletionType.RESOURCE)",
                            "java.util.List<String>", "addCompletion", "completion reference: RESOURCE:lookup");

        final String annotation;
        final String returnType;
        final String registration;
        final String identity;

        Component(String annotation, String returnType, String registration, String identity) {
            this.annotation = annotation;
            this.returnType = returnType;
            this.registration = registration;
            this.identity = identity;
        }
    }
}
