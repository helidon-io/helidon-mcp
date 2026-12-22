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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.helidon.codegen.classmodel.ContentBuilder;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonString;
import io.helidon.json.schema.Schema;
import io.helidon.json.schema.SchemaArray;
import io.helidon.json.schema.SchemaBoolean;
import io.helidon.json.schema.SchemaInteger;
import io.helidon.json.schema.SchemaNumber;
import io.helidon.json.schema.SchemaObject;
import io.helidon.json.schema.SchemaString;

import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.getDescription;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isBoolean;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isCollection;
import static io.helidon.extensions.mcp.codegen.McpCodegenUtil.isNumber;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REQUIRED;

/**
 * Builds a tool input schema from compiler metadata without loading application classes.
 */
final class McpToolInputSchema {
    // Each UTF-16 code unit needs at most three modified UTF-8 bytes in a class-file constant.
    private static final int LITERAL_LENGTH = 16_000;

    private final Map<String, JsonObject> properties = new LinkedHashMap<>();
    private final List<String> required = new ArrayList<>();
    private final Map<String, Provider> providers = new LinkedHashMap<>();

    static TypeName valueType(TypeName type) {
        return isCollection(type) ? type.typeArguments().getFirst() : type.componentType().orElse(type);
    }

    static void literal(ContentBuilder<?> target, String json) {
        // The class model interprets pairs of '@' characters as type references even inside literals.
        String text = json.replace("@", "\\u0040");
        if (text.length() <= LITERAL_LENGTH) {
            target.addContentLiteral(text);
            return;
        }
        // String concatenation would be folded into one oversized constant by javac.
        target.addContent(String.class).addContent(".join(\"\"");
        int offset = 0;
        while (offset < text.length()) {
            int end = Math.min(offset + LITERAL_LENGTH, text.length());
            if (end < text.length() && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end))) {
                end--;
            }
            target.addContent(", ").addContentLiteral(text.substring(offset, end));
            offset = end;
        }
        target.addContent(")");
    }

    boolean isEmpty() {
        return properties.isEmpty();
    }

    void addProvider(TypedElementInfo param, boolean enumType) {
        String type = valueType(param.typeName()).genericTypeName().fqName();
        var provider = providers.computeIfAbsent(type, _ -> new Provider(enumType));
        provider.names.add(param.elementName());
        provider.resource |= isArray(param);
        add(param, JsonObject.empty());
    }

    void write(ContentBuilder<?> target, String tool, McpSchemaResources resources) {
        if (providers.isEmpty()) {
            literal(target, generate().toString());
            return;
        }

        var bindings = JsonObject.builder();
        int index = 0;
        int references = 0;
        for (var entry : providers.entrySet()) {
            Provider provider = entry.getValue();
            var binding = JsonObject.builder().setStrings("names", provider.names);
            if (provider.resource) {
                binding.set("key", (provider.enumType ? "enum" : "item") + index++);
                references += provider.names.size();
            }
            bindings.set(entry.getKey(), binding.build());
        }
        resources.resolve(target, tool, generate(), bindings.build(), references);
    }

    boolean addPrimitive(TypedElementInfo param) {
        TypeName type = valueType(param.typeName());
        var schema = Schema.builder();
        if (type.equals(TypeNames.STRING)) {
            schema.rootString(SchemaString.create());
        } else if (isBoolean(type)) {
            schema.rootBoolean(SchemaBoolean.create());
        } else if (isNumber(type)) {
            if (type.boxed().equals(TypeNames.BOXED_FLOAT) || type.boxed().equals(TypeNames.BOXED_DOUBLE)) {
                schema.rootNumber(SchemaNumber.create());
            } else {
                schema.rootInteger(SchemaInteger.create());
            }
        } else {
            return false;
        }
        add(param, schema.build().generateObjectNoKeywords());
        return true;
    }

    void addEnum(TypedElementInfo param, TypeInfo type) {
        var constants = type.elementInfo().stream()
                .filter(element -> element.kind() == ElementKind.ENUM_CONSTANT)
                .map(TypedElementInfo::elementName)
                .map(JsonString::create)
                .toList();
        var string = SchemaString.builder();
        if (!constants.isEmpty()) {
            string.enumValues(constants);
        }
        var schema = Schema.builder().rootString(string.build()).build().generateObjectNoKeywords();
        // Clients such as LangChain4j reject an empty enum array during discovery.
        if (constants.isEmpty()) {
            schema = JsonObject.builder().from(schema).set("not", JsonObject.empty()).build();
        }
        add(param, schema);
    }

    JsonObject generate() {
        var root = Schema.builder().rootObject(SchemaObject.create()).build().generateObjectNoKeywords();
        var inputs = JsonObject.builder();
        properties.forEach(inputs::set);
        var result = JsonObject.builder().from(root).set("properties", inputs.build());
        if (!required.isEmpty()) {
            result.setStrings("required", required);
        }
        return result.build();
    }

    private static boolean isArray(TypedElementInfo param) {
        return param.typeName().array() || isCollection(param.typeName());
    }

    private void add(TypedElementInfo param, JsonObject schema) {
        var property = JsonObject.builder();
        if (isArray(param)) {
            property.from(Schema.builder().rootArray(SchemaArray.create()).build().generateObjectNoKeywords())
                    .set("items", schema);
        } else {
            property.from(schema);
        }
        getDescription(param).ifPresent(description -> property.set("description", description));
        properties.put(param.elementName(), property.build());
        if (param.hasAnnotation(MCP_REQUIRED)) {
            required.add(param.elementName());
        }
    }

    private static final class Provider {
        private final List<String> names = new ArrayList<>();
        private final boolean enumType;
        private boolean resource;

        private Provider(boolean enumType) {
            this.enumType = enumType;
            this.resource = enumType;
        }
    }
}
