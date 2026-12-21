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
package io.helidon.extensions.mcp.tests.declarative;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpToolRequest;
import io.helidon.extensions.mcp.tests.declarative.model.ExternalNote;
import io.helidon.json.binding.Json;
import io.helidon.json.schema.JsonSchema;
import io.helidon.json.schema.Schema;
import io.helidon.json.schema.spi.JsonSchemaProvider;
import io.helidon.service.registry.Service;

@Mcp.Server
@Mcp.Path("/optional-inputs")
@Mcp.Stateless
class McpOptionalInputsServer {
    @Mcp.Tool("Update a note with optional values")
    String update(@Mcp.Required String id,
                  @Mcp.Description("New title") Optional<String> title,
                  Optional<Integer> limit,
                  Optional<Boolean> enabled) {
        return id + "|" + title.map(value -> "set[" + value + "]").orElse("keep")
                + "|" + limit.orElse(20) + "|" + enabled.orElse(true);
    }

    @Mcp.Tool("Read an optional collection")
    String collection(Optional<List<String>> values) {
        return values.map(Object::toString).orElse("missing");
    }

    @Mcp.Tool("Read a tool argument declared as a collection")
    String declaredCollection(Optional<Collection<String>> values) {
        return values.map(Object::toString).orElse("missing");
    }

    @Mcp.Tool("Read rows declared as collections")
    String collectionRows(Optional<List<Collection<Integer>>> rows) {
        return rows.map(Object::toString).orElse("missing");
    }

    @Mcp.Tool("Read an optional object")
    String object(Optional<Note> note) {
        return note.map(Note::title).orElse("missing");
    }

    @Mcp.Tool("Read an optional collection of notes")
    String notes(Optional<List<Note>> notes) {
        return notes.map(values -> String.join(",", values.stream().map(Note::title).toList())).orElse("missing");
    }

    @Mcp.Tool("Preserve client argument names that match generated identifiers")
    String reservedNames(Optional<String> request,
                         Optional<String> delegate,
                         String argument0,
                         String requestValue,
                         McpToolRequest toolRequest) {
        return String.join("|", request.orElse("missing"), delegate.orElse("missing"),
                           argument0, requestValue, toolRequest.name());
    }

    @Mcp.Tool("Require a nullable title argument")
    String requiredOptional(@Mcp.Required Optional<String> title) {
        return title.orElse("missing");
    }

    @Mcp.Tool("Read optional numeric values")
    String numbers(Optional<Byte> small,
                   Optional<Short> medium,
                   Optional<Long> large,
                   Optional<Float> decimal,
                   Optional<Double> precise) {
        return String.join("|", small.map(value -> Byte.toString(value)).orElse("missing"),
                           medium.map(value -> Short.toString(value)).orElse("missing"),
                           large.map(value -> Long.toString(value)).orElse("missing"),
                           decimal.map(value -> Float.toString(value)).orElse("missing"),
                           precise.map(value -> Double.toString(value)).orElse("missing"));
    }

    @Mcp.Tool("Count enabled flags")
    String flags(Optional<List<Boolean>> values) {
        return values.map(flags -> Long.toString(flags.stream().filter(Boolean::booleanValue).count())).orElse("missing");
    }

    @Mcp.Tool("Read an optional list of integers")
    String integers(Optional<List<Integer>> values) {
        return values.map(Object::toString).orElse("missing");
    }

    @Mcp.Tool("Read rows of byte values")
    String byteRows(Optional<List<List<Byte>>> rows) {
        return rows.map(Object::toString).orElse("missing");
    }

    @Mcp.Tool("Preserve existing argument fallbacks")
    String legacy(String title, Boolean enabled, Integer limit, List<String> values, Note note) {
        return "[" + title + "]|" + enabled + "|" + limit + "|" + values + "|" + note;
    }

    @Mcp.Tool("Read notes from the external model package")
    String externalNotes(Optional<ExternalNote> note, Optional<List<ExternalNote>> notes) {
        return note.map(ExternalNote::title).orElse("") + "|"
                + String.join(",", notes.orElse(List.of()).stream().map(ExternalNote::title).toList());
    }

    @Mcp.Tool("Read equivalent note schemas with and without an empty fragment")
    String equivalentNotes(McpFragmentConflictServer.FragmentNote first, McpConflictingSchemasServer.First second) {
        return first.title() + second.title();
    }

    @Mcp.Tool("Read a title with a quoted description")
    String describedTitle(@Mcp.Description("Use \"auto\" for C:\\notes.\nOtherwise supply a title.") Optional<String> title) {
        return title.orElse("");
    }

    @Mcp.Tool("Read a note with a named schema provider")
    String namedNote(Optional<NamedNote> note) {
        return note.map(NamedNote::title).orElse("missing");
    }

    @Mcp.Tool("Read lists of notes whose provider accepts null")
    String namedNotes(Optional<List<NamedNote>> notes, Optional<List<List<NamedNote>>> rows) {
        return notes.orElse(List.of()).size() + "|" + rows.orElse(List.of()).size();
    }

    @Json.Entity
    public record NamedNote(String title) {
    }

    @Service.Singleton
    @Service.NamedByType(NamedNote.class)
    static class NoteSchemaProvider implements JsonSchemaProvider {
        static volatile String schemaText = """
                {"type":["object","null"],"properties":{"title":{"type":"string","minLength":1}}}
                """;

        @Override
        public Class<?> schemaClass() {
            return NamedNote.class;
        }

        @Override
        public String jsonSchema() {
            return schemaText;
        }

        @Override
        public Schema schema() {
            return Schema.parse(jsonSchema());
        }
    }

    @Json.Entity
    @JsonSchema.Schema
    public record Note(String title) {
    }
}
