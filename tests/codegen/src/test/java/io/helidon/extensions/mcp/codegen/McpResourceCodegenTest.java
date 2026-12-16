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

import java.util.Map;

import io.helidon.codegen.CodegenException;
import io.helidon.codegen.classmodel.ClassModel;
import io.helidon.common.types.Annotation;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeInfo;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;

import org.junit.jupiter.api.Test;

import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_PARAMETERS;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_RESOURCE;
import static io.helidon.extensions.mcp.codegen.McpTypes.MCP_TEMPLATE_PARAM;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpResourceCodegenTest {
    @Test
    void reportsUnknownTemplateParamOnParameter() {
        assertInvalidTemplateParam("docs://{documentId}", TypeNames.STRING, "documentID",
                                   "@Mcp.TemplateParam value 'documentID' must name a simple {name} placeholder in URI "
                                           + "docs://{documentId}");
    }

    @Test
    void reportsMissingSimplePlaceholderForQueryExpansion() {
        assertInvalidTemplateParam("docs://library{?documentId}", TypeNames.STRING, "documentId",
                                   "@Mcp.TemplateParam value 'documentId' must name a simple {name} placeholder in URI "
                                           + "docs://library{?documentId}");
    }

    @Test
    void rejectsNestedBraces() {
        assertInvalidTemplateParam("docs://{{id}}", TypeNames.STRING, "id",
                                   "Invalid resource URI template 'docs://{{id}}': every brace must belong to a simple "
                                           + "{name} placeholder");
    }

    @Test
    void rejectsUnmatchedBraceAfterPlaceholder() {
        assertInvalidTemplateParam("docs://{id}}", TypeNames.STRING, "id",
                                   "Invalid resource URI template 'docs://{id}}': every brace must belong to a simple "
                                           + "{name} placeholder");
    }

    @Test
    void rejectsQueryOperatorInAlias() {
        assertInvalidTemplateParam("docs://library{?documentId}", TypeNames.STRING, "?documentId",
                                   "@Mcp.TemplateParam value '?documentId' must name a simple {name} placeholder in URI "
                                           + "docs://library{?documentId}");
    }

    @Test
    void rejectsTemplateParamOnInjectedParameters() {
        assertInvalidTemplateParam("docs://{documentId}", MCP_PARAMETERS, "documentId",
                                   "@Mcp.TemplateParam requires a String parameter");
    }

    private static void assertInvalidTemplateParam(String uri, TypeName type, String alias, String message) {
        var parameterOrigin = new Object();
        var parameter = TypedElementInfo.builder()
                .kind(ElementKind.PARAMETER)
                .elementName("id")
                .typeName(type)
                .addAnnotation(Annotation.create(MCP_TEMPLATE_PARAM, alias))
                .originatingElement(parameterOrigin)
                .build();
        var resource = TypedElementInfo.builder()
                .kind(ElementKind.METHOD)
                .elementName("document")
                .typeName(TypeNames.STRING)
                .addAnnotation(Annotation.create(MCP_RESOURCE, Map.of("uri", uri,
                                                                      "mediaType", "text/plain",
                                                                      "description", "Document ID")))
                .addParameterArgument(parameter)
                .build();
        var server = TypeInfo.builder()
                .kind(ElementKind.CLASS)
                .typeName(TypeName.create("example.Documents"))
                .addElementInfo(resource)
                .build();
        var generator = new McpResourceCodegen(new McpRecorder());

        var error = assertThrows(CodegenException.class,
                                 () -> generator.generate(ClassModel.builder(), server, "delegate"));

        assertAll(
                () -> assertThat(error.getMessage(), is(message)),
                () -> assertThat(error.originatingElement().orElseThrow(), sameInstance(parameterOrigin)));
    }
}
