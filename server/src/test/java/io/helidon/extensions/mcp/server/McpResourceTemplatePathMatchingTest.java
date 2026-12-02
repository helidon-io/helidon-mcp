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

import java.util.regex.PatternSyntaxException;

import io.helidon.common.media.type.MediaTypes;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpResourceTemplatePathMatchingTest {
    private final McpResourceConfig.Builder builder = McpResourceConfig.builder()
            .name("name")
            .description("description")
            .mediaType(MediaTypes.TEXT_PLAIN)
            .resource(request -> McpResourceResult.create());

    @Test
    void testSingleVariablePath() {
        var resource = builder.uri("https://{path}").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));

        assertThat(template.matches("https://foo"), is(true));
        assertThat(template.matches("https://foo/"), is(false));
        assertThat(template.matches("https://foo-bar"), is(true));
        assertThat(template.matches("https://foo-bar/"), is(false));
        assertThat(template.matches("https://foo bar"), is(true));
        assertThat(template.matches("https://foo bar/"), is(false));

        assertThat(template.matches("https://foo/bar"), is(false));
        assertThat(template.matches("https://foo/bar/"), is(false));
        assertThat(template.matches("https:/foo/bar/"), is(false));
        assertThat(template.matches("https:/foo/bar"), is(false));
    }

    @Test
    void testMultipleVariablePath() {
        var resource = builder.uri("https://{path}/{path1}").build();
        McpResourceTemplate template = new McpResourceTemplate(new McpResourceImpl(resource));

        assertThat(template.matches("https://foo/bar"), is(true));
        assertThat(template.matches("https://foo-bar/foo-bar"), is(true));
        assertThat(template.matches("https://foo bar/ foo bar"), is(true));
        assertThat(template.matches("https://foo bar/ "), is(true));

        assertThat(template.matches("https://foo/bar/foo"), is(false));
        assertThat(template.matches("https://foo/"), is(false));
        assertThat(template.matches("http:/foo/bar/"), is(false));
        assertThat(template.matches("http:/foo bar/"), is(false));
        assertThat(template.matches("https:/foo-bar/bar/foo"), is(false));
    }

    @Test
    void rejectsSlashInVariableName() {
        assertMalformedTemplate("https://{path/path1}");
    }

    @Test
    void rejectsUnclosedVariable() {
        assertMalformedTemplate("https://{path");
    }

    @Test
    void rejectsIncompletePercentEncoding() {
        assertMalformedTemplate("https://{path%2}");
    }

    @Test
    void rejectsNonHexPercentEncoding() {
        assertMalformedTemplate("https://{path%GG}");
    }

    private void assertMalformedTemplate(String uri) {
        var resource = builder.uri(uri).build();
        var template = new McpResourceTemplate(new McpResourceImpl(resource));

        assertThrows(PatternSyntaxException.class, () -> template.matches("https://foo"));
    }
}
