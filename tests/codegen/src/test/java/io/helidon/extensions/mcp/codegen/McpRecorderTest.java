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

import io.helidon.codegen.CodegenException;
import io.helidon.common.types.ElementKind;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypeNames;
import io.helidon.common.types.TypedElementInfo;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpRecorderTest {
    private static final TypeName FIRST = TypeName.create("example.FirstHandler");
    private static final TypeName SECOND = TypeName.create("example.SecondHandler");
    private static final TypedElementInfo METHOD = TypedElementInfo.builder()
            .elementName("handler")
            .kind(ElementKind.METHOD)
            .typeName(TypeNames.STRING)
            .build();

    @Test
    void rejectsDuplicateToolNames() {
        var recorder = new McpRecorder();
        recorder.tool("lookup", TypeName.create("example.FirstTool"), FIRST, METHOD);

        var error = assertThrows(CodegenException.class,
                                 () -> recorder.tool("lookup", TypeName.create("example.SecondTool"), SECOND, METHOD));
        assertThat(error.getMessage(), containsString("Duplicate MCP tool name: lookup"));
    }

    @Test
    void rejectsDuplicateResourceUris() {
        var recorder = new McpRecorder();
        recorder.resource("file://lookup", TypeName.create("example.FirstResource"), FIRST, METHOD);

        var error = assertThrows(CodegenException.class,
                                 () -> recorder.resource("file://lookup", TypeName.create("example.SecondResource"), SECOND, METHOD));
        assertThat(error.getMessage(), containsString("Duplicate MCP resource URI: file://lookup"));
    }
}
