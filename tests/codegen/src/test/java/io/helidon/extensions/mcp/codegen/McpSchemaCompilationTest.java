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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

class McpSchemaCompilationTest extends McpCompilationSupport {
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

    private enum SchemaUse {
        INPUT("@Mcp.Tool(\"Read\") String read(Entry entry) { return \"ok\"; }"),
        OUTPUT("@Mcp.Tool(\"Read\") @Mcp.ToolOutputSchema(Entry.class) String read() { return \"ok\"; }");

        private final String method;

        SchemaUse(String method) {
            this.method = method;
        }
    }
}
