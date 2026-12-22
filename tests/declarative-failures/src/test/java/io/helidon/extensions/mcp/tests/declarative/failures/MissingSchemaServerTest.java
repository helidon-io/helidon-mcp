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

package io.helidon.extensions.mcp.tests.declarative.failures;

import io.helidon.json.schema.spi.JsonSchemaProvider;
import io.helidon.service.registry.ServiceRegistryException;
import io.helidon.webserver.http.HttpRouting;

import org.junit.jupiter.api.Test;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MissingSchemaServerTest {
    @Test
    void testMissingSchemaFailsDuringSetup() {
        var server = new MissingSchemaServer__McpServer();
        var routing = HttpRouting.builder();

        var failure = assertThrows(ServiceRegistryException.class, () -> server.setup(routing));

        assertAll(
                () -> assertThat(failure.getMessage(), containsString(JsonSchemaProvider.class.getName())),
                () -> assertThat(failure.getMessage(), containsString(MissingSchemaServer.Event.class.getCanonicalName())));
    }
}
