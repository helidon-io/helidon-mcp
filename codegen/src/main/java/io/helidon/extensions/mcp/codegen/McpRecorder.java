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
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
    private final Map<String, TypeName> subscribers = new LinkedHashMap<>();
    private final Map<String, TypeName> unsubscribers = new LinkedHashMap<>();
    private final Map<String, TypeName> toolOwners = new HashMap<>();
    private final Map<String, TypeName> promptOwners = new HashMap<>();
    private final Map<String, TypeName> resourceOwners = new HashMap<>();
    private final Map<String, TypeName> completionOwners = new HashMap<>();

    McpRecorder() {
        tools = new ArrayList<>();
        prompts = new ArrayList<>();
        resources = new ArrayList<>();
        completions = new ArrayList<>();
    }

    void tool(String name, TypeName type, TypeName owner, TypedElementInfo method) {
        checkUnique(toolOwners, name, owner, method, "tool name");
        tools.add(type);
    }

    void prompt(String name, TypeName type, TypeName owner, TypedElementInfo method) {
        checkUnique(promptOwners, name, owner, method, "prompt name");
        prompts.add(type);
    }

    void resource(String uri, TypeName type, TypeName owner, TypedElementInfo method) {
        checkUnique(resourceOwners, uri, owner, method, "resource URI");
        resources.add(type);
    }

    void completion(String referenceType, String reference, TypeName type, TypeName owner, TypedElementInfo method) {
        checkUnique(completionOwners, referenceType + ":" + reference, owner, method, "completion reference");
        completions.add(type);
    }

    void subscriber(String uri, TypeName type, TypedElementInfo method) {
        if (subscribers.putIfAbsent(uri, type) != null) {
            throw new CodegenException("Duplicate @Mcp.ResourceSubscriber for URI: " + uri,
                                       method.originatingElementValue());
        }
    }

    void unsubscriber(String uri, TypeName type, TypedElementInfo method) {
        if (unsubscribers.putIfAbsent(uri, type) != null) {
            throw new CodegenException("Duplicate @Mcp.ResourceUnsubscriber for URI: " + uri,
                                       method.originatingElementValue());
        }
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

    Collection<TypeName> subscribers() {
        return subscribers.values();
    }

    Collection<TypeName> unsubscribers() {
        return unsubscribers.values();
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

    private static void checkUnique(Map<String, TypeName> owners,
                                    String key,
                                    TypeName owner,
                                    TypedElementInfo method,
                                    String kind) {
        TypeName previous = owners.putIfAbsent(key, owner);
        if (previous != null) {
            String location = previous.equals(owner) ? owner.fqName() : previous.fqName() + " and " + owner.fqName();
            throw new CodegenException("Duplicate MCP " + kind + ": " + key + " in " + location,
                                       method.originatingElementValue());
        }
    }
}
