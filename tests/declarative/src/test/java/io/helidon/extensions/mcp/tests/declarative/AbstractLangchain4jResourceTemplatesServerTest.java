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

package io.helidon.extensions.mcp.tests.declarative;

import java.util.List;

import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.McpReadResourceResult;
import dev.langchain4j.mcp.client.McpResourceContents;
import dev.langchain4j.mcp.client.McpResourceTemplate;
import dev.langchain4j.mcp.client.McpTextResourceContents;
import dev.langchain4j.mcp.client.transport.McpTransport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static io.helidon.extensions.mcp.tests.declarative.McpResourceTemplatesServer.RESOURCE_DESCRIPTION;
import static io.helidon.extensions.mcp.tests.declarative.McpResourceTemplatesServer.RESOURCE_MEDIA_TYPE;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;

abstract class AbstractLangchain4jResourceTemplatesServerTest {
    private final McpClient client;

    AbstractLangchain4jResourceTemplatesServerTest(McpTransport transport) {
        client = new DefaultMcpClient.Builder().transport(transport).build();
    }

    @AfterEach
    void closeClient() throws Exception {
        client.close();
    }

    @Test
    void readResource() {
        List<McpResourceTemplate> result = client.listResourceTemplates();
        assertThat(result.size(), is(9));

        McpResourceTemplate first = result.getFirst();
        assertThat(first.name(), is("resource"));
        assertThat(first.uriTemplate(), is("resource::{path}"));
        assertThat(first.mimeType(), is(RESOURCE_MEDIA_TYPE));
        assertThat(first.description(), is(RESOURCE_DESCRIPTION));

        McpResourceTemplate second = result.get(1);
        assertThat(second.name(), is("resource1"));
        assertThat(second.uriTemplate(), is("https://{path}"));
        assertThat(second.mimeType(), is(RESOURCE_MEDIA_TYPE));
        assertThat(second.description(), is(RESOURCE_DESCRIPTION));

        McpResourceTemplate third = result.get(2);
        assertThat(third.name(), is("resource2"));
        assertThat(third.uriTemplate(), is("file://{path}"));
        assertThat(third.mimeType(), is(RESOURCE_MEDIA_TYPE));
        assertThat(third.description(), is(RESOURCE_DESCRIPTION));

        McpResourceTemplate fourth = result.get(3);
        assertThat(fourth.name(), is("resource3"));
        assertThat(fourth.uriTemplate(), is("git://{path}"));
        assertThat(fourth.mimeType(), is(RESOURCE_MEDIA_TYPE));
        assertThat(fourth.description(), is(RESOURCE_DESCRIPTION));

        McpResourceTemplate fifth = result.get(4);
        assertThat(fifth.name(), is("resource4"));
        assertThat(fifth.uriTemplate(), is("https://{path}/foo"));
        assertThat(fifth.mimeType(), is(RESOURCE_MEDIA_TYPE));
        assertThat(fifth.description(), is(RESOURCE_DESCRIPTION));

        McpResourceTemplate sixth = result.get(5);
        assertThat(sixth.name(), is("resource5"));
        assertThat(sixth.uriTemplate(), is("{protocol}://{path}"));
        assertThat(sixth.mimeType(), is(RESOURCE_MEDIA_TYPE));
        assertThat(sixth.description(), is(RESOURCE_DESCRIPTION));

        McpResourceTemplate seventh = result.get(6);
        assertThat(seventh.name(), is("resource6"));
        assertThat(seventh.uriTemplate(), is("docs://{collection}/{documentId}"));

        McpResourceTemplate eighth = result.get(7);
        assertThat(eighth.name(), is("resource7"));
        assertThat(eighth.uriTemplate(), is("manuals://documents/{document.id}"));

        assertThat(result.get(8).uriTemplate(), is("manuals://encoded/{document%2Did}/{document%2did}"));
    }

    @Test
    void readResource4() {
        McpReadResourceResult result = client.readResource("https://foo/foo");
        List<McpResourceContents> contents = result.contents();
        assertThat(contents.size(), is(1));

        McpResourceContents content = contents.getFirst();
        assertThat(content, instanceOf(McpTextResourceContents.class));

        McpTextResourceContents text = (McpTextResourceContents) content;
        assertThat(text.text(), is("foo"));
        assertThat(text.uri(), is("https://foo/foo"));
        assertThat(text.mimeType(), is(RESOURCE_MEDIA_TYPE));
    }

    @Test
    void readResource5() {
        McpReadResourceResult result = client.readResource("foo://bar");
        List<McpResourceContents> contents = result.contents();
        assertThat(contents.size(), is(1));

        McpResourceContents content = contents.getFirst();
        assertThat(content, instanceOf(McpTextResourceContents.class));

        McpTextResourceContents text = (McpTextResourceContents) content;
        assertThat(text.text(), is("foobar"));
        assertThat(text.uri(), is("foo://bar"));
        assertThat(text.mimeType(), is(RESOURCE_MEDIA_TYPE));
    }

    @Test
    void readResourceWithExplicitTemplateParam() {
        McpReadResourceResult result = client.readResource("docs://manuals/42");

        McpTextResourceContents content = (McpTextResourceContents) result.contents().getFirst();
        assertThat(content.text(), is("manuals/42"));
    }

    @Test
    void readResourceWithDottedTemplateParam() {
        McpReadResourceResult result = client.readResource("manuals://documents/42");

        McpTextResourceContents content = (McpTextResourceContents) result.contents().getFirst();
        assertThat(content.text(), is("42"));
    }

    @Test
    void readResourceWithPercentEncodedVariableNames() {
        McpReadResourceResult result = client.readResource("manuals://encoded/first/second");

        McpTextResourceContents content = (McpTextResourceContents) result.contents().getFirst();
        assertThat(content.text(), is("first/second"));
    }
}
