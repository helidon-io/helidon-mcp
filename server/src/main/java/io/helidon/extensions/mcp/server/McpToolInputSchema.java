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
package io.helidon.extensions.mcp.server;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import io.helidon.json.JsonString;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaException;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import com.networknt.schema.path.PathType;

/**
 * Computes enum binding constraints from a tool's advertised input schema at registration.
 * References are resolved within the supplied schema document.
 */
public final class McpToolInputSchema {
    private static final NodePath PROPERTIES = new NodePath(PathType.JSON_POINTER).append("properties");

    private final Schema schema;

    private McpToolInputSchema(Schema schema) {
        this.schema = schema;
    }

    /**
     * Compile a tool input schema.
     *
     * @param inputSchema complete JSON schema for the tool
     * @return the compiled schema
     */
    public static McpToolInputSchema create(String inputSchema) {
        Objects.requireNonNull(inputSchema, "inputSchema");
        var config = SchemaRegistryConfig.builder()
                .regularExpressionFactory(new McpSchemaPatterns())
                .build();
        var registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12, builder -> builder
                .schemaLoader(loader -> loader.allow(_ -> false))
                .schemaRegistryConfig(config));
        return new McpToolInputSchema(registry.getSchema(inputSchema, InputFormat.JSON));
    }

    /**
     * Find the Java constants whose names satisfy the collection's item schema.
     *
     * @param property collection property name
     * @param type enum type
     * @param <E> enum type
     * @return an immutable set of accepted constants
     * @throws IllegalArgumentException if the item schema cannot be evaluated
     */
    public <E extends Enum<E>> Set<E> allowedEnumItems(String property, Class<E> type) {
        Objects.requireNonNull(property, "property");
        Objects.requireNonNull(type, "type");
        try {
            Schema items = schema.getSubSchema(PROPERTIES.append(property).append("items"));
            Set<E> allowed = EnumSet.noneOf(type);
            for (E value : type.getEnumConstants()) {
                if (items.validate(JsonString.create(value.name()).toString(), InputFormat.JSON).isEmpty()) {
                    allowed.add(value);
                }
            }
            return Set.copyOf(allowed);
        } catch (SchemaException e) {
            throw new IllegalArgumentException("Cannot validate the item schema for '" + property + "'", e);
        }
    }

    /**
     * Determine whether a supplied JSON null satisfies a scalar property schema.
     *
     * @param property scalar property name
     * @return whether the schema permits null
     * @throws IllegalArgumentException if the property schema cannot be evaluated
     */
    public boolean allowsNull(String property) {
        Objects.requireNonNull(property, "property");
        try {
            return schema.getSubSchema(PROPERTIES.append(property)).validate("null", InputFormat.JSON).isEmpty();
        } catch (SchemaException e) {
            throw new IllegalArgumentException("Cannot validate the schema for '" + property + "'", e);
        }
    }
}
