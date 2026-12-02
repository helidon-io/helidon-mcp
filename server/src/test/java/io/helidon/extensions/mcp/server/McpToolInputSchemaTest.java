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

import java.time.DayOfWeek;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertAll;

class McpToolInputSchemaTest {
    @Test
    void isolatesSchemaPatternsFromTheCallersRhinoContext() {
        try (var host = new ContextFactory().enterContext()) {
            host.setLanguageVersion(Context.VERSION_1_8);
            var schema = McpToolInputSchema.create("""
                    {"type":"object","properties":{"days":{"type":"array","items":{"pattern":"^MON"}}}}
                    """);

            var allowed = schema.allowedEnumItems("days", DayOfWeek.class);

            assertAll(() -> assertThat(allowed, is(Set.of(DayOfWeek.MONDAY))),
                      () -> assertThat(Context.getCurrentContext(), sameInstance(host)),
                      () -> assertThat(host.getLanguageVersion(), is(Context.VERSION_1_8)));
        }
    }
}
