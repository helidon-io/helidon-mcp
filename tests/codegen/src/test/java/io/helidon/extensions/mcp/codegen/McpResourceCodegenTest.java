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
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

import io.helidon.codegen.apt.AptProcessor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpResourceCodegenTest {
    @Test
    void reportsUnknownTemplateParamOnParameter(@TempDir Path directory) throws IOException {
        String source = """
                package example;
                import io.helidon.extensions.mcp.server.Mcp;
                @Mcp.Server
                class Documents {
                    @Mcp.Resource(uri = "docs://{documentId}", mediaType = "text/plain", description = "Document ID")
                    String document(
                            @Mcp.TemplateParam("documentID") String id) {
                        return id;
                    }
                }
                """;
        Path file = Files.writeString(directory.resolve("Documents.java"), source);
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            var task = compiler.getTask(null, files, diagnostics, List.of("-proc:only", "-d", directory.toString()),
                                        null, files.getJavaFileObjects(file));
            task.setProcessors(List.of(new AptProcessor()));

            assertFalse(task.call(), "Expected compilation to reject documentID");
        }
        assertTrue(diagnostics.getDiagnostics().stream()
                           .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR
                                   && d.getLineNumber() == 7
                                   && d.getMessage(Locale.ROOT).contains("Unknown template variable 'documentID'")),
                   diagnostics.getDiagnostics()::toString);
    }
}
