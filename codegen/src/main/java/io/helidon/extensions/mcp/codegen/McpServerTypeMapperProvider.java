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

import java.util.Optional;
import java.util.Set;

import io.helidon.codegen.CodegenContext;
import io.helidon.codegen.CodegenOptions;
import io.helidon.codegen.spi.TypeMapper;
import io.helidon.codegen.spi.TypeMapperProvider;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;

import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REGISTER;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_REGISTRATIONS;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_SERVER;
import static io.helidon.extensions.mcp.codegen.McpTypes.SCOPE_ANNOTATION;
import static io.helidon.extensions.mcp.codegen.McpTypes.SERVICE_PER_LOOKUP;
import static io.helidon.extensions.mcp.codegen.McpTypes.SERVICE_SINGLETON;

/**
 * Type mapper provider for MCP servers and handlers.
 */
public final class McpServerTypeMapperProvider implements TypeMapperProvider {
    private static final Set<TypeName> ANNOTATIONS = Set.of(MCP_SERVER, MCP_REGISTER, MCP_REGISTRATIONS);

    @Override
    public TypeMapper create(CodegenOptions codegenOptions) {
        return new McpServerTypeMapper();
    }

    @Override
    public Set<TypeName> supportedAnnotations() {
        return ANNOTATIONS;
    }

    /**
     * Maps generic handler services to their raw class and supplies the default scope for MCP registrations.
     */
    static class McpServerTypeMapper implements TypeMapper {
        @Override
        public boolean supportsType(TypeInfo typeInfo) {
            if (typeInfo.kind() != ElementKind.CLASS) {
                return false;
            }
            if (ANNOTATIONS.stream().anyMatch(typeInfo::hasAnnotation)) {
                return true;
            }
            // A server can name a handler service that has no @Mcp.Register of its own.
            return !typeInfo.typeName().typeArguments().isEmpty()
                    && hasScopeAnnotation(typeInfo)
                    && McpCodegen.hasComponents(typeInfo);
        }

        @Override
        public Optional<TypeInfo> map(CodegenContext context, TypeInfo typeInfo) {
            var builder = TypeInfo.builder(typeInfo);
            // The service descriptor's static INSTANCE cannot refer to the handler's type parameters.
            if (!typeInfo.typeName().typeArguments().isEmpty() && !typeInfo.hasAnnotation(MCP_SERVER)) {
                builder.typeName(typeInfo.rawType());
            }
            if (!hasScopeAnnotation(typeInfo)) {
                TypeName scope = typeInfo.hasAnnotation(MCP_SERVER) ? SERVICE_PER_LOOKUP : SERVICE_SINGLETON;
                Annotation annotation = Annotation.builder()
                        .typeName(scope)
                        .addMetaAnnotation(Annotation.create(SCOPE_ANNOTATION))
                        .build();
                builder.addAnnotation(annotation)
                        // The service descriptor generator reads meta-annotations from this index.
                        .addReferencedTypeNamesToAnnotations(scope, annotation.metaAnnotations());
            }
            return Optional.of(builder.build());
        }

        private boolean hasScopeAnnotation(TypeInfo typeInfo) {
            return typeInfo.annotations()
                    .stream()
                    .anyMatch(it -> it.hasMetaAnnotation(SCOPE_ANNOTATION));
        }
    }
}
