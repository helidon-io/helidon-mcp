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

import java.util.concurrent.CompletableFuture;

import io.helidon.common.LazyValue;

import com.networknt.schema.SchemaContext;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.regex.RegularExpression;
import com.networknt.schema.regex.RegularExpressionFactory;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextAction;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

/**
 * Evaluates schema patterns using the ECMAScript RegExp built-in.
 */
final class McpSchemaPatterns implements RegularExpressionFactory {
    private final ContextFactory engine = new ContextFactory();
    private final LazyValue<Scriptable> scope =
            LazyValue.create(() -> inContext(cx -> cx.initSafeStandardObjects(null, true)));

    @Override
    public RegularExpression getRegularExpression(String pattern) {
        return compile(pattern, "u");
    }

    @Override
    public RegularExpression getRegularExpression(String pattern, SchemaContext context) {
        var version = context == null ? null : context.getDialect().getSpecificationVersion();
        boolean unicode = version == null || version.getOrder() >= SpecificationVersion.DRAFT_2019_09.getOrder();
        return compile(pattern, unicode ? "u" : "");
    }

    private RegularExpression compile(String pattern, String flags) {
        Scriptable global = scope.get();
        Object compiled = inContext(cx -> ScriptRuntime.checkRegExpProxy(cx).compileRegExp(cx, pattern, flags));
        return name -> inContext(cx -> {
            Scriptable regexp = ScriptRuntime.checkRegExpProxy(cx).wrapRegExp(cx, global, compiled);
            return Boolean.TRUE.equals(ScriptableObject.callMethod(cx, regexp, "test", new Object[] {name}));
        });
    }

    private <T> T inContext(ContextAction<T> action) {
        Context current = Context.getCurrentContext();
        if (current == null || current.getFactory() == engine) {
            return engine.call(action);
        }
        // Rhino would reuse the host application's current context, including its language version and regex engine.
        return CompletableFuture.supplyAsync(() -> engine.call(action), Thread::startVirtualThread).join();
    }
}
