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
package io.helidon.extensions.mcp.codegen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.helidon.codegen.CodegenException;
import io.helidon.common.types.TypeName;
import io.helidon.common.types.TypedElementInfo;

/**
 * MCP recorder tracks the generated classes in order to register them to the server.
 */
class McpRecorder {
    private final List<TypeName> tools;
    private final List<TypeName> prompts;
    private final List<TypeName> resources;
    private final List<TypeName> completions;
    private final List<TypeName> subscribers;
    private final List<TypeName> unsubscribers;
    private final Map<String, TypeName> toolOwners = new HashMap<>();
    private final Map<String, TypeName> promptOwners = new HashMap<>();
    private final Map<String, TypeName> resourceOwners = new HashMap<>();
    private final Map<String, TypeName> completionOwners = new HashMap<>();

    McpRecorder() {
        tools = new ArrayList<>();
        prompts = new ArrayList<>();
        resources = new ArrayList<>();
        completions = new ArrayList<>();
        subscribers = new ArrayList<>();
        unsubscribers = new ArrayList<>();
    }

    void tool(String name, TypeName type, TypeName owner, TypedElementInfo method) {
        checkOwner(toolOwners, name, owner, method, "tool name");
        tools.add(type);
    }

    void prompt(String name, TypeName type, TypeName owner, TypedElementInfo method) {
        checkOwner(promptOwners, name, owner, method, "prompt name");
        prompts.add(type);
    }

    void resource(String uri, TypeName type, TypeName owner, TypedElementInfo method) {
        checkOwner(resourceOwners, uri, owner, method, "resource URI");
        resources.add(type);
    }

    void completion(String referenceType, String reference, TypeName type, TypeName owner, TypedElementInfo method) {
        checkOwner(completionOwners, referenceType + ":" + reference, owner, method, "completion reference");
        completions.add(type);
    }

    void subscriber(TypeName type) {
        subscribers.add(type);
    }

    void unsubscriber(TypeName type) {
        unsubscribers.add(type);
    }

    List<TypeName> tools() {
        return tools;
    }

    List<TypeName> prompts() {
        return prompts;
    }

    List<TypeName> resources() {
        return resources;
    }

    List<TypeName> completions() {
        return completions;
    }

    List<TypeName> subscribers() {
        return subscribers;
    }

    List<TypeName> unsubscribers() {
        return unsubscribers;
    }

    void clear() {
        tools.clear();
        prompts.clear();
        resources.clear();
        completions.clear();
        subscribers.clear();
        unsubscribers.clear();
        toolOwners.clear();
        promptOwners.clear();
        resourceOwners.clear();
        completionOwners.clear();
    }

    private static void checkOwner(Map<String, TypeName> owners,
                                   String key,
                                   TypeName owner,
                                   TypedElementInfo method,
                                   String kind) {
        TypeName previous = owners.putIfAbsent(key, owner);
        if (previous != null && !previous.equals(owner)) {
            throw new CodegenException("Duplicate MCP " + kind + ": " + key + " in " + previous.fqName()
                                               + " and " + owner.fqName(), method.originatingElementValue());
        }
    }
}
