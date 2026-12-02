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

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

import io.helidon.common.Api;
import io.helidon.common.GenericType;
import io.helidon.common.mapper.MapperException;
import io.helidon.common.mapper.Mappers;
import io.helidon.common.mapper.OptionalValue;
import io.helidon.json.JsonArray;
import io.helidon.json.JsonBoolean;
import io.helidon.json.JsonException;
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
    private static final BigDecimal MAX_DOUBLE = new BigDecimal(Double.MAX_VALUE);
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
     * Check whether this JSON object contains the given property, including properties with a JSON null value.
     *
     * @param key property name
     * @return whether this node is an object containing the property
     */
    public boolean containsKey(String key) {
        Objects.requireNonNull(key, "key is null");
        return value instanceof JsonObject object && object.containsKey(key);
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
     * Bind an optional declarative tool argument using its JSON value type.
     *
     * @param type declared value type
     * @param <T> value type
     * @return the bound value, or empty for a missing or null argument
     * @throws IllegalArgumentException if the value cannot be bound to the declared type
     */
    @Api.Internal
    public <T> Optional<T> asToolArgument(Class<T> type) {
        Objects.requireNonNull(type, "type is null");
        return isEmpty() ? Optional.empty() : Optional.of(type.cast(bindToolValue(type)));
    }

    /**
     * Bind an optional declarative tool argument with a parameterized value type.
     *
     * @param type declared value type
     * @param <T> value type
     * @return the bound value, or empty for a missing or null argument
     * @throws IllegalArgumentException if the value cannot be bound to the declared type
     */
    @Api.Internal
    public <T> Optional<T> asToolArgument(GenericType<T> type) {
        Objects.requireNonNull(type, "type is null");
        return isEmpty() ? Optional.empty() : Optional.of(type.cast(bindToolValue(type.type())));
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

    private static Object toolValue(JsonValue value, Type type) {
        if (type instanceof Class<?> valueClass) {
            return toolValue(value, valueClass);
        }
        if (type instanceof ParameterizedType listType
                && (listType.getRawType() == List.class || listType.getRawType() == Collection.class)) {
            JsonArray array = value.asArray();
            Type itemType = listType.getActualTypeArguments()[0];
            List<Object> items = new ArrayList<>(array.size());
            for (JsonValue item : array.values()) {
                if (item instanceof JsonNull) {
                    throw new JsonException("Tool argument list items must have a value");
                }
                items.add(toolValue(item, itemType));
            }
            return items;
        }
        return McpJsonBinding.deserialize(value, GenericType.create(type));
    }

    private static Object toolValue(JsonValue value, Class<?> type) {
        return switch (type.getName()) {
            case "java.lang.String" -> value.asString().value();
            case "java.lang.Boolean" -> value.asBoolean().value();
            case "java.lang.Byte" -> value.asNumber().bigDecimalValue().byteValueExact();
            case "java.lang.Short" -> value.asNumber().bigDecimalValue().shortValueExact();
            case "java.lang.Integer" -> value.asNumber().bigDecimalValue().intValueExact();
            case "java.lang.Long" -> value.asNumber().bigDecimalValue().longValueExact();
            case "java.lang.Float" -> {
                float result = value.asNumber().floatValue();
                if (!Float.isFinite(result)) {
                    throw new JsonException("Tool argument exceeds the finite float range");
                }
                yield result;
            }
            case "java.lang.Double" -> {
                BigDecimal decimal = value.asNumber().bigDecimalValue();
                if (decimal.abs().compareTo(MAX_DOUBLE) > 0) {
                    throw new JsonException("Tool argument exceeds the finite double range");
                }
                yield decimal.doubleValue();
            }
            default -> McpJsonBinding.deserialize(value, type);
        };
    }

    @SuppressWarnings("unchecked")
    private static <T> OptionalValue<T> empty() {
        return (OptionalValue<T>) EMPTY_VALUE;
    }

    private Object bindToolValue(Type type) {
        try {
            return toolValue(value, type);
        } catch (JsonException | ArithmeticException e) {
            throw new IllegalArgumentException("Invalid argument '" + key + "' for " + type.getTypeName(), e);
        }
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
