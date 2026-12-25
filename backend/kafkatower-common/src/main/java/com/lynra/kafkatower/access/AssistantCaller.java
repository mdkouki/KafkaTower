package com.lynra.kafkatower.access;

import com.embabel.agent.api.tool.ToolCallContext;
import org.springframework.security.core.Authentication;

import java.util.Map;
import java.util.function.Supplier;

/**
 * The signed-in user behind the assistant request that is running. The security context is empty
 * on the threads that run the agent's tools, so the request thread hands the user to the agent
 * explicitly, in the {@link ToolCallContext} of the process. Each tool call binds that user to its
 * own thread for the duration of the call only, so a pooled thread never keeps a user for a later call.
 */
public final class AssistantCaller {

    static final String CONTEXT_KEY = "kafkatower.caller";

    private static final ThreadLocal<Authentication> CURRENT = new ThreadLocal<>();

    private AssistantCaller() {
    }

    public static void register(Authentication user) {
        CURRENT.set(user);
    }

    /** The user bound to this thread, or null when none is: access checks treat that as a user nothing is granted to. */
    public static Authentication current() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }

    /** The context to start the agent process with, so every tool call knows who asks. */
    public static ToolCallContext contextOf(Authentication user) {
        return user == null ? ToolCallContext.EMPTY : ToolCallContext.of(Map.of(CONTEXT_KEY, user));
    }

    /** The user named by a tool call's context, or null when it names none. */
    public static Authentication fromContext(ToolCallContext context) {
        return context == null ? null : context.get(CONTEXT_KEY);
    }

    /** Runs the action as the context's user (if it names one) on this thread, then restores what the thread had. */
    public static <T> T runAs(ToolCallContext context, Supplier<T> action) {
        Authentication user = fromContext(context);
        if (user == null) {
            return action.get();
        }
        Authentication previous = CURRENT.get();
        CURRENT.set(user);
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
