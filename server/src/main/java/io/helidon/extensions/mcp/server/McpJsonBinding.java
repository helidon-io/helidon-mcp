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

import io.helidon.common.GenericType;
import io.helidon.common.LazyValue;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonParser;
import io.helidon.json.JsonValue;
import io.helidon.json.binding.JsonBinding;

final class McpJsonBinding {
    private static final LazyValue<JsonBinding> JSON_BINDING = LazyValue.create(JsonBinding::create);
    // Only the built-in converter is known to read the entire tree directly. If it changes, keep streaming semantics.
    private static final LazyValue<Boolean> DEFAULT_OBJECT_CONVERTER = LazyValue.create(() -> JSON_BINDING.get()
            .prototype().deserializers().stream()
            .filter(deserializer -> deserializer.type().type() == JsonObject.class)
            .findFirst()
            .map(deserializer -> deserializer.getClass().getName()
                    .equals("io.helidon.json.binding.converters.JsonObjectConverter"))
            .orElse(false));

    private McpJsonBinding() {
    }

    static JsonValue serialize(Object value) {
        byte[] json = JSON_BINDING.get().serializeToBytes(value);
        return JsonParser.create(json).readJsonValue();
    }

    static JsonObject serializeObject(Object value) {
        if (value instanceof JsonObject object) {
            return object;
        }
        byte[] json = JSON_BINDING.get().serializeToBytes(value);
        return JsonParser.create(json).readJsonObject();
    }

    static <T> T deserialize(JsonValue value, Class<T> type) {
        if (type == JsonObject.class && value instanceof JsonObject && DEFAULT_OBJECT_CONVERTER.get()) {
            return JSON_BINDING.get().deserialize(value, type);
        }
        return JSON_BINDING.get().deserialize(value.toString(), type);
    }

    static <T> T deserialize(JsonValue value, GenericType<T> type) {
        // Collection binding requires a streaming parser in Helidon 4.5.0.
        return JSON_BINDING.get().deserialize(value.toString(), type);
    }
}
