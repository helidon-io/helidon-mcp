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

package io.helidon.extensions.mcp.examples.secured;

import java.util.List;

import io.helidon.config.Config;
import io.helidon.config.ConfigSources;
import io.helidon.extensions.mcp.server.McpServerFeature;
import io.helidon.http.HeaderNames;
import io.helidon.http.HeaderValues;
import io.helidon.http.Status;
import io.helidon.security.AuthenticationResponse;
import io.helidon.security.Principal;
import io.helidon.security.Security;
import io.helidon.webclient.http1.Http1Client;
import io.helidon.webserver.WebServerConfig;
import io.helidon.webserver.context.ContextFeature;
import io.helidon.webserver.cors.CorsFeature;
import io.helidon.webserver.security.SecurityFeature;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpServer;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;

@ServerTest
class SecuredRoutingTest {
    private static final String INSPECTOR_ORIGIN = "http://localhost:6274";
    private static final String TEST_CREDENTIAL = "Bearer test-credential";
    private final Http1Client client;

    SecuredRoutingTest(Http1Client client) {
        this.client = client;
    }

    @SetUpServer
    static void setup(WebServerConfig.Builder builder) {
        Config config = Config.just(ConfigSources.classpath("application.yaml"));
        Security security = Security.builder()
                .addAuthenticationProvider(request -> {
                    var authorization = request.env().headers().get(HeaderNames.AUTHORIZATION.lowerCase());
                    return List.of(TEST_CREDENTIAL).equals(authorization)
                            ? AuthenticationResponse.success(Principal.create("test-user"))
                            : AuthenticationResponse.abstain();
                })
                .build();
        builder.featuresDiscoverServices(false)
                .addFeature(ContextFeature.create())
                .addFeature(CorsFeature.create(config.get("cors")))
                .addFeature(SecurityFeature.builder()
                                    .security(security)
                                    .config(config.get("server.features.security"))
                                    .build())
                .routing(routing -> routing.addFeature(McpServerFeature.builder()
                                                               .config(config.get("mcp.server"))));
    }

    @Test
    void getRequiresAuthentication() {
        try (var response = client.get("/secured").request()) {
            assertThat(response.status(), is(Status.UNAUTHORIZED_401));
        }
    }

    @Test
    void postPreflightSucceedsWithoutCredentials() {
        try (var response = client.options("/secured")
                .header(HeaderNames.ORIGIN, INSPECTOR_ORIGIN)
                .header(HeaderNames.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HeaderNames.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type")
                .request()) {
            assertThat(response.status(), is(Status.OK_200));
            var headers = response.headers();
            assertThat(headers.get(HeaderNames.ACCESS_CONTROL_ALLOW_ORIGIN).get(), anyOf(is(INSPECTOR_ORIGIN), is("*")));
            assertThat(headers.get(HeaderNames.ACCESS_CONTROL_ALLOW_METHODS).allValues(true), hasItem("POST"));
            assertThat(headers.get(HeaderNames.ACCESS_CONTROL_ALLOW_HEADERS).allValues(true),
                       hasItems("authorization", "content-type"));
        }
    }

    @Test
    void crossOriginPostRequiresAuthentication() {
        try (var response = client.post("/secured")
                .header(HeaderNames.ORIGIN, INSPECTOR_ORIGIN)
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .submit("{}")) {
            assertThat(response.status(), is(Status.UNAUTHORIZED_401));
        }
    }

    @Test
    void deleteRequiresAuthentication() {
        try (var response = client.delete("/secured").request()) {
            assertThat(response.status(), is(Status.UNAUTHORIZED_401));
        }
    }

    @Test
    void legacyPostRequiresAuthentication() {
        try (var response = client.post("/secured/message").request()) {
            assertThat(response.status(), is(Status.UNAUTHORIZED_401));
        }
    }

    @Test
    void authenticatedGetCannotOpenLegacyStream() {
        try (var response = client.get("/secured")
                .header(HeaderNames.AUTHORIZATION, TEST_CREDENTIAL)
                .header(HeaderNames.ACCEPT, "text/event-stream")
                .keepAlive(false)
                .request()) {
            assertThat(response.status(), is(Status.METHOD_NOT_ALLOWED_405));
        }
    }

    @Test
    void authenticatedPostReachesMcp() {
        try (var response = client.post("/secured")
                .header(HeaderNames.ORIGIN, INSPECTOR_ORIGIN)
                .header(HeaderNames.AUTHORIZATION, TEST_CREDENTIAL)
                .header(HeaderValues.CONTENT_TYPE_JSON)
                .submit("{}")) {
            assertThat(response.status(), is(Status.OK_200));
        }
    }
}
