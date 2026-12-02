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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import io.helidon.common.LazyValue;
import io.helidon.common.media.type.MediaType;
import io.helidon.json.JsonObject;
import io.helidon.jsonrpc.core.JsonRpcParams;

class McpResourceTemplate implements McpResource {
    // RFC 6570 section 2.3: percent-encoded octets are part of the variable name.
    private static final String VARIABLE_CHARACTER = "(?:\\w|%\\p{XDigit}\\p{XDigit})";
    private static final Pattern TEMPLATE_BRACE = Pattern.compile(
            "\\{(" + VARIABLE_CHARACTER + "(?:\\.?" + VARIABLE_CHARACTER + ")*+)}|[{}]");

    private final McpResource delegate;
    private final LazyValue<TemplatePattern> pattern;

    McpResourceTemplate(McpResource resource) {
        this.delegate = resource;
        this.pattern = LazyValue.create(() -> createPattern(resource.uri()));
    }

    @Override
    public String uri() {
        return delegate.uri();
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public String description() {
        return delegate.description();
    }

    @Override
    public MediaType mediaType() {
        return delegate.mediaType();
    }

    @Override
    public McpResourceResult resource(McpResourceRequest request) {
        return delegate.resource(request);
    }

    @Override
    public Optional<String> title() {
        return delegate.title();
    }

    @Override
    public List<McpIcon> icons() {
        return delegate.icons();
    }

    boolean matches(String uri) {
        return pattern.get().regex().matcher(uri).matches();
    }

    McpParameters parameters(JsonRpcParams params, String uri) {
        JsonObject.Builder builder = JsonObject.builder();
        TemplatePattern template = pattern.get();
        Matcher matcher = template.regex().matcher(uri);
        if (matcher.matches()) {
            for (int i = 0; i < matcher.groupCount(); i++) {
                builder.set(template.variables().get(i), matcher.group(i + 1));
            }
        }
        JsonObject parameters = builder.build();
        return new McpParameters(JsonRpcParams.create(parameters));
    }

    private static TemplatePattern createPattern(String uri) {
        Matcher matcher = TEMPLATE_BRACE.matcher(uri);
        List<String> variables = new ArrayList<>();
        StringBuilder regex = new StringBuilder();
        int start = 0;
        while (matcher.find()) {
            String variable = matcher.group(1);
            if (variable == null) {
                throw new PatternSyntaxException("Invalid template variable", uri, matcher.start());
            }
            variables.add(variable);
            regex.append(Pattern.quote(uri.substring(start, matcher.start()))).append("([^/]+)");
            start = matcher.end();
        }
        regex.append(Pattern.quote(uri.substring(start)));
        return new TemplatePattern(Pattern.compile(regex.toString()), variables);
    }

    private record TemplatePattern(Pattern regex, List<String> variables) {
    }
}
