package com.lynra.kafkatower.utils;

import com.embabel.agent.api.tool.DelegatingTool;
import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.tool.ToolCallContext;
import com.lynra.kafkatower.access.AssistantCaller;

/** Runs each call of a tool as the user named in the call's context, on whatever thread the call lands. */
final class CallerBindingTool implements DelegatingTool {

    private final Tool delegate;

    CallerBindingTool(Tool delegate) {
        this.delegate = delegate;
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
        return delegate.call(input);
    }

    @Override
    public Result call(String input, ToolCallContext context) {
        return AssistantCaller.runAs(context, () -> delegate.call(input, context));
    }
}
