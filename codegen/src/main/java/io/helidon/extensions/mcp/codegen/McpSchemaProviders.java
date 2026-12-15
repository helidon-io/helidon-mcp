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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.lang.model.element.Element;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.CodegenException;
import io.helidon.codegen.RoundContext;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypedElementInfo;
import io.helidon.service.codegen.RegistryCodegenContext;
import io.helidon.service.registry.Service;

import static io.helidon.extensions.mcp.codegen.McpTypes.JSON_SCHEMA_PROVIDER;

/**
 * Checks the named schema providers after the schema and service processors have finished.
 */
final class McpSchemaProviders {
    private final RegistryCodegenContext context;
    private final Map<TypeName, TypedElementInfo> required = new LinkedHashMap<>();
    private final Map<String, Set<TypeName>> providers = new LinkedHashMap<>();

    McpSchemaProviders(CodegenContext context) {
        this.context = RegistryCodegenContext.create(context);
    }

    void require(TypeName entity, TypedElementInfo parameter) {
        required.putIfAbsent(entity, parameter);
    }

    void collect(RoundContext round) {
        round.annotatedTypes(Service.Named.TYPE).forEach(this::record);
    }

    void verify() {
        for (var entry : required.entrySet()) {
            TypeName entity = entry.getKey();
            if (hasRegisteredProvider(entity)) {
                continue;
            }
            context.typeInfo(entity).flatMap(TypeInfo::originatingElement)
                    .filter(TypeElement.class::isInstance)
                    .map(TypeElement.class::cast)
                    .ifPresent(this::collectFromPackage);
            if (!hasRegisteredProvider(entity)) {
                throw new CodegenException("Missing registered JSON schema provider for " + entity.fqName(),
                                           entry.getValue().originatingElementValue());
            }
        }
    }

    private boolean hasRegisteredProvider(TypeName entity) {
        return providers.getOrDefault(entity.fqName(), Set.of()).stream()
                .map(context::descriptorType)
                .anyMatch(descriptor -> context.typeInfo(descriptor, _ -> false).isPresent());
    }

    private void record(TypeInfo type) {
        Optional<String> entity = type.findAnnotation(Service.Named.TYPE).flatMap(Annotation::value);
        if (entity.isPresent() && type.findInHierarchy(JSON_SCHEMA_PROVIDER).isPresent()) {
            providers.computeIfAbsent(entity.get(), _ -> new HashSet<>()).add(type.typeName());
        }
    }

    private void collectFromPackage(TypeElement entity) {
        // Providers for models compiled in an earlier build do not occur in the current processing rounds.
        Element owner = entity.getEnclosingElement();
        while (owner instanceof TypeElement) {
            owner = owner.getEnclosingElement();
        }
        if (owner instanceof PackageElement pkg) {
            ElementFilter.typesIn(pkg.getEnclosedElements()).forEach(this::collectDeclaredProviders);
        }
    }

    private void collectDeclaredProviders(TypeElement type) {
        if (type.getAnnotationMirrors().stream()
                .map(annotation -> annotation.getAnnotationType().toString())
                .anyMatch(name -> name.equals(Service.NamedByType.TYPE.fqName()) || name.equals(Service.Named.TYPE.fqName()))) {
            TypeName name = TypeName.create(type.getQualifiedName().toString());
            context.typeInfo(name, _ -> false).ifPresent(this::record);
        }
        ElementFilter.typesIn(type.getEnclosedElements()).forEach(this::collectDeclaredProviders);
    }
}
