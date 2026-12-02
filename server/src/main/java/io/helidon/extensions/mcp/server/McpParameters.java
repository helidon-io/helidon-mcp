/*
 * Copyright (c) 2025, 2026 Oracle and/or its affiliates.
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import io.helidon.common.GenericType;
import io.helidon.common.mapper.MapperException;
import io.helidon.common.mapper.Mappers;
import io.helidon.common.mapper.OptionalValue;
import io.helidon.json.JsonArray;
import io.helidon.json.JsonBoolean;
import io.helidon.json.JsonNull;
import io.helidon.json.JsonNumber;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonString;
import io.helidon.json.JsonValue;
import io.helidon.json.binding.Json;
import io.helidon.jsonrpc.core.JsonRpcParams;

/**
 * JSON object wrapper used for MCP client parameters, protocol metadata, sampling tool input, and accepted form
 * elicitation content.
 */
public final class McpParameters {
    private static final Mappers MAPPERS = Mappers.create();
    private static final EmptyValue EMPTY_VALUE = new EmptyValue();
    private static final McpParameters EMPTY = new McpParameters(JsonNull.instance(), "null");

    private final String key;
    private final JsonValue value;

    McpParameters(JsonRpcParams params) {
        this(params.asJsonValue(), "key");
    }

    McpParameters(JsonObject value) {
        this(Objects.requireNonNull(value, "value is null"), "key");
    }

    private McpParameters(JsonValue root, String key) {
        this.value = root;
        this.key = key;
    }

    /**
     * Create parameters by serializing a value with Helidon JSON binding. The value must serialize to a JSON object. Custom
     * types must have a Helidon JSON converter, for example by annotating the type with {@link Json.Entity} and enabling
     * Helidon JSON code generation. JSON-B annotations and unregistered POJOs are not supported.
     *
     * @param value value to serialize
     * @return MCP parameters
     * @throws NullPointerException if {@code value} is {@code null}
     * @throws IllegalArgumentException if the value cannot be serialized to a JSON object
     */
    public static McpParameters create(Object value) {
        Objects.requireNonNull(value, "value is null");
        try {
            return new McpParameters(McpJsonBinding.serializeObject(value));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("value must serialize to a JSON object using Helidon JSON binding", e);
        }
    }

    /**
     * Get MCP parameter node.
     *
     * @param key node key
     * @return parameter
     */
    public McpParameters get(String key) {
        if (value instanceof JsonObject jsonObject) {
            return jsonObject.value(key)
                    .map(it -> new McpParameters(it, key))
                    .orElse(EMPTY);
        }
        if (value instanceof JsonNull) {
            return EMPTY;
        }
        throw new IllegalStateException("Cannot get " + value.type() + " as an object");
    }

    /**
     * Get a required property, including an explicitly supplied JSON null.
     *
     * @param key property name
     * @return the supplied parameter
     * @throws IllegalArgumentException if the property is missing
     */
    public McpParameters getRequired(String key) {
        McpParameters parameter = get(Objects.requireNonNull(key, "key"));
        if (parameter == EMPTY) {
            throw new IllegalArgumentException("Value is required");
        }
        return parameter;
    }

    /**
     * Get Optional value of the parameter as a string.
     *
     * @return optional string value
     */
    public OptionalValue<String> asString() {
        if (value instanceof JsonString jsonString) {
            return OptionalValue.create(MAPPERS, key, jsonString.value());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + " as a string");
    }

    /**
     * If a value is not present, returns {@code true}, otherwise {@code false}.
     *
     * @return {@code true} if a value is not present, otherwise {@code false}
     */
    public boolean isEmpty() {
        return value instanceof JsonNull;
    }

    /**
     * If a value is present, returns {@code true}, otherwise {@code false}.
     *
     * @return {@code true} if a value is present, otherwise {@code false}
     */
    public boolean isPresent() {
        return !(value instanceof JsonNull);
    }

    /**
     * If a value is present, performs the given action with the value,
     * otherwise does nothing.
     *
     * @param action the action to be performed, if a value is present
     * @throws java.lang.NullPointerException if the action is {@code null}
     */
    public void ifPresent(Consumer<McpParameters> action) {
        Objects.requireNonNull(action, "action is null");
        if (isPresent()) {
            action.accept(this);
        }
    }

    /**
     * If the value is a JSON number, returns {@code true}, otherwise {code false}.
     *
     * @return {@code true} if value is a JSON number, otherwise {@code false}
     */
    public boolean isNumber() {
        return value instanceof JsonNumber;
    }

    /**
     * If the value is a JSON string, returns {@code true}, otherwise {code false}.
     *
     * @return {@code true} if value is a JSON string, otherwise {@code false}
     */
    public boolean isString() {
        return value instanceof JsonString;
    }

    /**
     * Get optional value of the parameter as a Byte.
     *
     * @return optional byte value
     */
    public OptionalValue<Byte> asByte() {
        if (value instanceof JsonNumber number) {
            return OptionalValue.create(MAPPERS, key, number.byteValue());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a byte");
    }

    /**
     * Get optional value of the parameter as a Short.
     *
     * @return optional short value
     */
    public OptionalValue<Short> asShort() {
        if (value instanceof JsonNumber number) {
            return OptionalValue.create(MAPPERS, key, number.shortValue());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a short");
    }

    /**
     * Get optional value of the parameter as an Integer.
     *
     * @return optional integer value
     */
    public OptionalValue<Integer> asInteger() {
        if (value instanceof JsonNumber number) {
            return OptionalValue.create(MAPPERS, key, number.intValue());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as an integer");
    }

    /**
     * Get optional value of the parameter as a Long.
     *
     * @return optional long value
     */
    public OptionalValue<Long> asLong() {
        if (value instanceof JsonNumber number) {
            return OptionalValue.create(MAPPERS, key, number.longValue());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a long");
    }

    /**
     * Get optional value of the parameter as a Double.
     *
     * @return optional double value
     */
    public OptionalValue<Double> asDouble() {
        if (value instanceof JsonNumber number) {
            return OptionalValue.create(MAPPERS, key, number.doubleValue());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a double");
    }

    /**
     * Get optional value of the parameter as a Float.
     *
     * @return optional float value
     */
    public OptionalValue<Float> asFloat() {
        if (value instanceof JsonNumber number) {
            return OptionalValue.create(MAPPERS, key, number.floatValue());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a float");
    }

    /**
     * Get optional value of the parameter as a boolean.
     *
     * @return optional boolean value
     */
    public OptionalValue<Boolean> asBoolean() {
        if (value instanceof JsonBoolean jsonBoolean) {
            return OptionalValue.create(MAPPERS, key, jsonBoolean.value());
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a boolean");
    }

    /**
     * Get optional value of the parameter as a list.
     *
     * @return optional list value
     */
    public OptionalValue<List<McpParameters>> asList() {
        if (value instanceof JsonNull) {
            return empty();
        }
        if (value instanceof JsonArray array) {
            List<McpParameters> list = new ArrayList<>();
            int i = 0;
            for (JsonValue value : array.values()) {
                list.add(new McpParameters(value, key + "-" + i++));
            }
            return OptionalValue.create(MAPPERS, key, list);
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a list");
    }

    /**
     * Get optional value of the parameter as a list of provided type.
     *
     * @param clazz the type class
     * @param <T>   type
     * @return List of provided type
     */
    public <T> OptionalValue<List<T>> asList(Class<T> clazz) {
        List<T> result = asList()
                .map(list -> list.stream()
                        .map(p -> p.as(clazz)
                                .orElseThrow(() -> new McpException("Cannot convert element to " + clazz.getSimpleName())))
                        .toList())
                .orElseGet(List::of);
        return OptionalValue.create(MAPPERS, key, result);
    }

    /**
     * Read a Java enum constant by its exact name.
     *
     * @param type enum type
     * @param <E> enum type
     * @return the constant, or empty if the property was omitted
     * @throws IllegalArgumentException if the supplied value is not a string naming a constant
     */
    public <E extends Enum<E>> Optional<E> asEnum(Class<E> type) {
        Objects.requireNonNull(type);
        if (this == EMPTY) {
            return Optional.empty();
        }
        return Optional.of(enumConstant(value, type));
    }

    /**
     * Read an array of Java enum constant names in input order.
     *
     * @param type enum type
     * @param <E> enum type
     * @return the constants, or empty if the property was omitted
     * @throws IllegalArgumentException if the supplied value is not an array of valid constant names
     */
    public <E extends Enum<E>> Optional<List<E>> asEnumList(Class<E> type) {
        return readEnumList(type, item -> enumConstant(item, type));
    }

    /**
     * Read Java enum constants by name and check each against the values allowed by the tool schema.
     *
     * @param type enum type
     * @param allowed constants allowed by the advertised item schema
     * @param <E> enum type
     * @return the constants in input order, or empty if the property was omitted
     * @throws IllegalArgumentException if the value is invalid or a constant is excluded by the schema
     */
    public <E extends Enum<E>> Optional<List<E>> asEnumList(Class<E> type, Set<E> allowed) {
        Objects.requireNonNull(allowed, "allowed");
        return readEnumList(type, item -> {
            E constant = enumConstant(item, type);
            if (!allowed.contains(constant)) {
                throw new IllegalArgumentException("Value excluded by the item schema: " + constant.name());
            }
            return constant;
        });
    }

    /**
     * Get optional value of the parameter as a map.
     *
     * @return optional map value
     */
    public OptionalValue<Map<String, McpParameters>> asMap() {
        if (value instanceof JsonObject object) {
            int i = 0;
            Map<String, McpParameters> map = new HashMap<>();
            for (String name : object.keysAsStrings()) {
                JsonValue child = object.value(name).orElseThrow();
                map.put(name, new McpParameters(child, name + "-" + i++));
            }
            return OptionalValue.create(MAPPERS, key, map);
        }
        if (value instanceof JsonNull) {
            return empty();
        }
        throw new IllegalStateException("Cannot get " + value.type() + "as a map");
    }

    /**
     * Get optional value of the parameter as the mapping function.
     *
     * @param function mapping function
     * @param <T>      optional value type
     * @return optional value
     */
    public <T> OptionalValue<T> as(Function<McpParameters, T> function) {
        if (value instanceof JsonNull) {
            return empty();
        }
        return OptionalValue.create(MAPPERS, key, function.apply(this));
    }

    /**
     * Get optional value of the parameter as the mapping class using Helidon JSON binding.
     * Custom types must have a Helidon JSON converter, for example by annotating
     * the type with {@link Json.Entity} and enabling Helidon JSON code generation.
     *
     * @param clazz mapping class
     * @param <T>   class type
     * @return optional value
     */
    @SuppressWarnings("unchecked")
    public <T> OptionalValue<T> as(Class<T> clazz) {
        if (value instanceof JsonNull) {
            return empty();
        }
        return switch (clazz.getName()) {
            case "java.lang.Byte" -> (OptionalValue<T>) asByte();
            case "java.lang.Long" -> (OptionalValue<T>) asLong();
            case "java.lang.Float" -> (OptionalValue<T>) asFloat();
            case "java.lang.Short" -> (OptionalValue<T>) asShort();
            case "java.lang.Double" -> (OptionalValue<T>) asDouble();
            case "java.lang.String" -> (OptionalValue<T>) asString();
            case "java.lang.Boolean" -> (OptionalValue<T>) asBoolean();
            case "java.lang.Integer" -> (OptionalValue<T>) asInteger();
            default -> OptionalValue.create(MAPPERS, key, McpJsonBinding.deserialize(value, clazz));
        };
    }

    /**
     * Get optional value of the parameter as the mapping type using Helidon JSON binding.
     * Custom types referenced by the generic type must have a Helidon JSON converter,
     * for example by annotating them with {@link Json.Entity} and enabling Helidon JSON
     * code generation.
     *
     * @param type mapping type
     * @param <T>  type
     * @return optional value
     */
    public <T> OptionalValue<T> as(GenericType<T> type) {
        if (value instanceof JsonNull) {
            return empty();
        }
        return OptionalValue.create(MAPPERS, key, McpJsonBinding.deserialize(value, type), type);
    }

    Optional<JsonObject> asJsonObject() {
        return value instanceof JsonObject object
                ? Optional.of(object)
                : Optional.empty();
    }

    private static <E extends Enum<E>> E enumConstant(JsonValue value, Class<E> type) {
        if (value instanceof JsonString string) {
            try {
                return Enum.valueOf(type, string.value());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Unknown " + type.getSimpleName() + " constant: " + string.value(), e);
            }
        }
        throw new IllegalArgumentException("Expected a string naming a " + type.getSimpleName() + " constant");
    }

    @SuppressWarnings("unchecked")
    private static <T> OptionalValue<T> empty() {
        return (OptionalValue<T>) EMPTY_VALUE;
    }

    private <E extends Enum<E>> Optional<List<E>> readEnumList(Class<E> type, Function<JsonValue, E> convert) {
        Objects.requireNonNull(type);
        if (this == EMPTY) {
            return Optional.empty();
        }
        if (!(value instanceof JsonArray array)) {
            throw new IllegalArgumentException("Expected an array of " + type.getSimpleName() + " constant names");
        }
        return Optional.of(array.values().stream().map(convert).toList());
    }

    private static final class EmptyValue implements OptionalValue<Object> {

        @SuppressWarnings("unchecked")
        @Override
        public <N> OptionalValue<N> as(Class<N> type) {
            return (OptionalValue<N>) this;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <N> OptionalValue<N> as(GenericType<N> type) {
            return (OptionalValue<N>) this;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <N> OptionalValue<N> as(Function<? super Object, ? extends N> mapper) {
            return (OptionalValue<N>) this;
        }

        @Override
        public Optional<Object> asOptional() throws MapperException {
            return Optional.empty();
        }

        @Override
        public String name() {
            return "empty";
        }

        @Override
        public Object get() {
            throw new NoSuchElementException();
        }
    }

}
