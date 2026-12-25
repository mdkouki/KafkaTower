package com.lynra.kafkatower.utils;

import com.embabel.agent.api.tool.DelegatingTool;
import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.tool.ToolCallContext;
import com.lynra.kafkatower.access.AssistantCaller;
import org.springframework.security.core.Authentication;

import java.time.Duration;

/** Serves a tool's results from {@link ToolResultCache}; the tool's name, schema and metadata are unchanged. */
final class CachingTool implements DelegatingTool {

    private static final char KEY_SEPARATOR = '\u0000';
    private static final String NO_CALLER = "";

    private final Tool delegate;
    private final ToolResultCache cache;
    private final Duration ttl;
    private final String keyPrefix;

    CachingTool(Tool delegate, String owner, ToolResultCache cache, Duration ttl) {
        this.delegate = delegate;
        this.cache = cache;
        this.ttl = ttl;
        this.keyPrefix = owner + KEY_SEPARATOR + delegate.getDefinition().getName() + KEY_SEPARATOR;
    }

    @Override
    public Tool getDelegate() {
        return delegate;
    }

    @Override
    public Definition getDefinition() {
        return delegate.getDefinition();
    }

    @Override
    public Metadata getMetadata() {
        return delegate.getMetadata();
    }

    @Override
    public Result call(String input) {
        return cache.getOrLoad(keyOf(input, AssistantCaller.current()), ttl, () -> delegate.call(input));
    }

    @Override
    public Result call(String input, ToolCallContext context) {
        return cache.getOrLoad(keyOf(input, callerOf(context)), ttl, () -> delegate.call(input, context));
    }

    /** What a tool returns can depend on who asks (topic access), so each caller has their own entries. */
    private static Authentication callerOf(ToolCallContext context) {
        Authentication named = AssistantCaller.fromContext(context);
        return named != null ? named : AssistantCaller.current();
    }

    private String keyOf(String input, Authentication caller) {
        return keyPrefix + (caller == null ? NO_CALLER : caller.getName()) + KEY_SEPARATOR + input;
    }
}
