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

import io.helidon.common.media.type.MediaTypes;
import io.helidon.extensions.mcp.server.Mcp;
import io.helidon.extensions.mcp.server.McpFeatures;
import io.helidon.extensions.mcp.server.McpLogger;
import io.helidon.extensions.mcp.server.McpRequest;
import io.helidon.extensions.mcp.server.McpSubscribeRequest;
import io.helidon.extensions.mcp.server.McpUnsubscribeRequest;
import io.helidon.service.registry.Service;

@Mcp.Server
@Mcp.Path("/subscribers")
@Mcp.Register(McpSubscribersServer.ServerRegistered.class)
class McpSubscribersServer {
    /**
     * Content returned by the resource.
     */
    public static final String RESOURCE_CONTENT = "resource content";
    /**
     * Description advertised for the resource.
     */
    public static final String RESOURCE_DESCRIPTION = "Resource description";
    /**
     * Media type of the resource content.
     */
    public static final String RESOURCE_MEDIA_TYPE = MediaTypes.TEXT_PLAIN_VALUE;

    private volatile String state = RESOURCE_CONTENT;

    @Service.Inject
    ServerRegistered callbacks;

    @Mcp.Resource(uri = "file://split", mediaType = RESOURCE_MEDIA_TYPE, description = RESOURCE_DESCRIPTION)
    String split() {
        return callbacks.splitState;
    }

    @Mcp.Resource(
            uri = "http://myresource",
            mediaType = RESOURCE_MEDIA_TYPE,
            description = RESOURCE_DESCRIPTION)
    String resource() {
        return state;
    }

    @Mcp.ResourceSubscriber("http://myresource")
    void subscribe(McpRequest request, McpFeatures features, McpLogger logger) {
        state = "subscribed";
    }

    @Mcp.ResourceUnsubscriber("http://myresource")
    void unsubscribe(McpRequest request, McpFeatures features, McpLogger logger) {
        state = "unsubscribed";
    }

    @Service.Singleton
    static class ServerRegistered {
        private volatile String splitState = RESOURCE_CONTENT;

        private volatile String state = RESOURCE_CONTENT;

        @Mcp.ResourceSubscriber("file://split")
        void subscribeSplit() {
            splitState = "subscribed";
        }

        @Mcp.Resource(uri = "file://server-registered", mediaType = RESOURCE_MEDIA_TYPE, description = RESOURCE_DESCRIPTION)
        String resource() {
            return state;
        }

        @Mcp.ResourceSubscriber("file://server-registered")
        void subscribe(McpSubscribeRequest request, McpFeatures features, McpLogger logger) {
            state = "subscribed";
        }

        @Mcp.ResourceUnsubscriber("file://server-registered")
        void unsubscribe(McpUnsubscribeRequest request, McpFeatures features, McpLogger logger) {
            state = "unsubscribed";
        }
    }

    @Mcp.Register(McpSubscribersServer.class)
    static class SelfRegistered {
        private volatile String state = RESOURCE_CONTENT;

        @Service.Inject
        ServerRegistered callbacks;

        @Mcp.ResourceUnsubscriber("file://split")
        void unsubscribeSplit() {
            callbacks.splitState = "unsubscribed";
        }

        @Mcp.Resource(uri = "file://self-registered", mediaType = RESOURCE_MEDIA_TYPE, description = RESOURCE_DESCRIPTION)
        String resource() {
            return state;
        }

        @Mcp.ResourceSubscriber("file://self-registered")
        void subscribe() {
            state = "subscribed";
        }

        @Mcp.ResourceUnsubscriber("file://self-registered")
        void unsubscribe() {
            state = "unsubscribed";
        }
    }
}
