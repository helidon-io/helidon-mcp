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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.CodegenException;
import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.codegen.classmodel.InnerClass;
import io.helidon.codegen.classmodel.Method;
import io.helidon.codegen.classmodel.TypeArgument;
import io.helidon.common.types.AccessModifier;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.json.JsonException;
import io.helidon.json.JsonNull;
import io.helidon.json.JsonObject;
import io.helidon.json.JsonValue;

import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_PARAMETERS;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REQUIRED;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TOOL_RESULT;

/**
 * Generates the private conversions used to bind optional tool arguments.
 */
final class McpOptionalInputCodegen {
    private McpOptionalInputCodegen() {
    }

    static void registerPackageTypes(CodegenContext context, ClassModel.Builder serverClass, String packageName) {
        // The class model needs to know when an application type shadows an implicitly imported java.lang type.
        for (Class<?> used : List.of(String.class, Boolean.class, Byte.class, Short.class, Integer.class, Long.class,
                                     Float.class, Double.class, IllegalArgumentException.class, ArithmeticException.class,
                                     IllegalStateException.class)) {
            TypeName local = TypeName.builder().packageName(packageName).className(used.getSimpleName()).build();
            if (context.typeInfo(local, _ -> false).isPresent()) {
                serverClass.addImport(local);
            }
        }
    }

    static void addArguments(Method.Builder method, List<TypedElementInfo> parameters) {
        method.addContentLine("var arguments = request.arguments();");
        if (parameters.stream().filter(param -> TypeNames.OPTIONAL.equals(param.typeName()))
                .map(McpOptionalInputCodegen::optionalValueType)
                .anyMatch(type -> McpJsonSchemaCodegen.entityType(type).isEmpty())) {
            method.addContent(JsonObject.class).addContentLine(" jsonArguments = null;");
        }
    }

    static TypeName optionalValueType(TypedElementInfo parameter) {
        List<TypeName> typeArguments = parameter.typeName().typeArguments();
        if (typeArguments.size() != 1) {
            throw new CodegenException("Optional tool parameter '" + parameter.elementName() + "' must declare a value type",
                                       parameter.originatingElementValue());
        }
        TypeName valueType = typeArguments.getFirst();
        TypeName itemType = valueType;
        while (McpJsonSchemaCodegen.isCollection(itemType)) {
            if (itemType.typeArguments().isEmpty()) {
                throw new CodegenException("Collection in optional tool parameter '" + parameter.elementName()
                                                   + "' must declare an item type",
                                           parameter.originatingElementValue());
            }
            itemType = itemType.typeArguments().getFirst();
        }
        return valueType;
    }

    static void addParameter(Method.Builder builder,
                             ClassModel.Builder serverClass,
                             InnerClass.Builder toolClass,
                             TypedElementInfo parameter,
                             String argumentName,
                             int index) {
        if (parameter.hasAnnotation(MCP_REQUIRED)) {
            builder.addContent("if (!arguments.contains(")
                    .addContentLiteral(parameter.elementName())
                    .addContentLine(")) {");
            addArgumentError(builder, "Missing required argument: " + parameter.elementName());
        }
        TypeName valueType = optionalValueType(parameter);
        String valueName = "value_" + parameter.elementName();
        boolean entity = McpJsonSchemaCodegen.entityType(valueType).isPresent();
        String parameterName = "param_" + parameter.elementName();
        builder.addContent("var " + parameterName + " = arguments.get(")
                .addContentLiteral(parameter.elementName())
                .addContentLine(");")
                .addContent(parameter.typeName())
                .addContentLine(" " + argumentName + ";")
                .addContentLine("if (" + parameterName + ".isEmpty()) {")
                .addContent(argumentName + " = ").addContent(Optional.class).addContentLine(".empty();")
                .addContent("}").addContentLine(" else {")
                .addContentLine("try {");
        if (!entity) {
            builder.addContentLine("if (jsonArguments == null) {")
                    .addContent("jsonArguments = arguments.as(").addContent(JsonObject.class).addContentLine(".class).get();")
                    .addContentLine("}")
                    .addContent("var " + valueName + " = jsonArguments.value(")
                    .addContentLiteral(parameter.elementName())
                    .addContent(", ").addContent(JsonNull.class).addContentLine(".instance());");
        }
        builder.addContent(argumentName + " = ").addContent(Optional.class).addContent(".of(");
        addValue(builder, serverClass, toolClass, entity ? parameterName : valueName, valueType, index, 0);
        builder.addContentLine(");")
                .addContent("}")
                .addContent(" catch (").addContent(IllegalArgumentException.class)
                .addContent(" | ").addContent(ArithmeticException.class)
                .addContent(" | ").addContent(JsonException.class).addContentLine(" _) {");
        String message = "Invalid argument '" + parameter.elementName() + "': expected " + valueType.classNameWithTypes();
        addArgumentError(builder, message);
        builder.addContentLine("}");
    }

    private static void addValue(Method.Builder builder,
                                 ClassModel.Builder serverClass,
                                 InnerClass.Builder toolClass,
                                 String value,
                                 TypeName type,
                                 int index,
                                 int depth) {
        if (McpJsonSchemaCodegen.isCollection(type)) {
            boolean entity = McpJsonSchemaCodegen.entityType(type).isPresent();
            serverClass.addMethod(method -> readList(method, entity));
            String item = "item" + depth;
            builder.addContent((entity ? "readEntityList(" : "readList(") + value + ", " + item + " -> ");
            addValue(builder, serverClass, toolClass, item, type.typeArguments().getFirst(), index, depth + 1);
            builder.addContent(")");
        } else if (McpJsonSchemaCodegen.isIntegerNumber(type)) {
            builder.addContent(value + ".asNumber().bigDecimalValue()." + type.unboxed().className() + "ValueExact()");
        } else if (type.equals(TypeNames.STRING)) {
            builder.addContent(value + ".asString().value()");
        } else if (type.equals(TypeNames.BOXED_BOOLEAN)) {
            builder.addContent(value + ".asBoolean().value()");
        } else if (type.equals(TypeNames.BOXED_FLOAT)) {
            serverClass.addMethod(McpOptionalInputCodegen::readFloat);
            builder.addContent("readFloat(" + value + ")");
        } else if (type.equals(TypeNames.BOXED_DOUBLE)) {
            serverClass.addMethod(McpOptionalInputCodegen::readDouble);
            serverClass.addField(field -> field.name("MAX_TOOL_DOUBLE")
                    .accessModifier(AccessModifier.PRIVATE)
                    .isStatic(true)
                    .isFinal(true)
                    .type(TypeName.create(BigDecimal.class))
                    .addContent("new ").addContent(BigDecimal.class).addContent("(").addContent(Double.class)
                    .addContent(".MAX_VALUE)"));
            builder.addContent("readDouble(" + value + ")");
        } else if (type.typeArguments().isEmpty()) {
            builder.addContent(value + ".as(").addContent(type).addContent(".class).get()");
        } else {
            String fieldName = "ENTITY_TYPE_" + index;
            toolClass.addField(field -> field.name(fieldName)
                    .accessModifier(AccessModifier.PRIVATE)
                    .isStatic(true)
                    .isFinal(true)
                    .type(TypeName.builder(TypeNames.GENERIC_TYPE).addTypeArgument(type).build())
                    .addContent("new ").addContent(TypeNames.GENERIC_TYPE).addContent("<>() { }"));
            builder.addContent(value + ".as(" + fieldName + ").get()");
        }
    }

    private static void addArgumentError(Method.Builder builder, String message) {
        builder.addContent("return ")
                .addContent(MCP_TOOL_RESULT)
                .addContent(".builder().error(true).addTextContent(")
                .addContentLiteral(message)
                .addContentLine(").build();")
                .addContentLine("}");
    }

    private static void readList(Method.Builder method, boolean entity) {
        TypeName item = TypeName.createFromGenericDeclaration("T");
        TypeName node = entity ? MCP_PARAMETERS : TypeName.create(JsonValue.class);
        method.name(entity ? "readEntityList" : "readList")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .addGenericArgument(TypeArgument.create("T"))
                .returnType(TypeName.builder(TypeNames.LIST).addTypeArgument(item).build())
                .addParameter(param -> param.name("value").type(node))
                .addParameter(param -> param.name("readItem").type(TypeName.builder(TypeName.create(Function.class))
                        .addTypeArgument(node).addTypeArgument(item).build()));
        if (entity) {
            method.addContent(TypeNames.LIST).addContent("<").addContent(node).addContentLine("> values;")
                    .addContentLine("try {")
                    .addContentLine("values = value.asList().get();")
                    .addContent("}").addContent(" catch (").addContent(IllegalStateException.class).addContentLine(" e) {")
                    .addContent("throw new ").addContent(IllegalArgumentException.class)
                    .addContentLine("(\"Expected an array\", e);")
                    .addContentLine("}");
        } else {
            method.addContentLine("var values = value.asArray().values();");
        }
        method.addContent("var items = new ").addContent(ArrayList.class).addContentLine("<T>(values.size());")
                .addContentLine("for (var item : values) {");
        if (entity) {
            method.addContentLine("if (item.isEmpty()) {");
        } else {
            method.addContent("if (item instanceof ").addContent(JsonNull.class).addContentLine(") {");
        }
        method.addContent("throw new ").addContent(IllegalArgumentException.class)
                .addContentLine("(\"Null tool argument list item\");")
                .addContentLine("}")
                .addContentLine("items.add(readItem.apply(item));")
                .addContentLine("}")
                .addContentLine("return items;");
    }

    private static void readFloat(Method.Builder method) {
        method.name("readFloat")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(TypeNames.PRIMITIVE_FLOAT)
                .addParameter(param -> param.name("value").type(TypeName.create(JsonValue.class)))
                .addContentLine("float number = value.asNumber().floatValue();")
                .addContent("if (!").addContent(Float.class).addContentLine(".isFinite(number)) {")
                .addContent("throw new ").addContent(IllegalArgumentException.class)
                .addContentLine("(\"Tool argument exceeds the finite float range\");")
                .addContentLine("}")
                .addContentLine("return number;");
    }

    private static void readDouble(Method.Builder method) {
        method.name("readDouble")
                .isStatic(true)
                .accessModifier(AccessModifier.PRIVATE)
                .returnType(TypeNames.PRIMITIVE_DOUBLE)
                .addParameter(param -> param.name("value").type(TypeName.create(JsonValue.class)))
                .addContentLine("var decimal = value.asNumber().bigDecimalValue();")
                .addContentLine("if (decimal.abs().compareTo(MAX_TOOL_DOUBLE) > 0) {")
                .addContent("throw new ").addContent(IllegalArgumentException.class)
                .addContentLine("(\"Tool argument exceeds the finite double range\");")
                .addContentLine("}")
                .addContentLine("return decimal.doubleValue();");
    }
}
