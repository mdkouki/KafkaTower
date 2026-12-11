package com.lynra.kafkatower.agents.core.lifecycle;

import com.embabel.agent.api.tool.callback.BeforeLlmCallContext;
import com.embabel.agent.api.tool.callback.ToolLoopTransformer;
import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.chat.Message;
import com.embabel.common.core.validation.ValidationSeverity;

import java.util.List;

/**
 * Stops the tool loop of an agent process that was killed, because the chat it served is gone. Killing
 * a process only keeps it from starting its next action; an action that is a tool loop would otherwise go
 * on, one LLM call and one tool call after the other, until the model is satisfied. Attach it to every
 * runner whose tools the LLM drives, with {@code withToolLoopTransformers}.
 * <p>
 * It is a transformer, not a tool-call inspector, because Embabel swallows an exception thrown by an
 * inspector and runs the tool anyway. It throws {@link GuardRailViolationException} because Embabel does
 * not retry that one: any other exception sends the LLM call back for several more attempts, each
 * starting the tool loop afresh.
 */
public final class ProcessKilledGuard implements ToolLoopTransformer {

    public static final ProcessKilledGuard INSTANCE = new ProcessKilledGuard();

    static final String GUARD_NAME = "process-killed";

    private ProcessKilledGuard() {
    }

    @Override
    public List<Message> transformBeforeLlmCall(BeforeLlmCallContext context) {
        AgentProcess process = AgentProcess.get();
        if (process != null && process.getStatus() == AgentProcessStatusCode.KILLED) {
            throw new GuardRailViolationException(GUARD_NAME,
                    "The request was cancelled before LLM call " + (context.getIteration() + 1) + " of the tool loop.",
                    ValidationSeverity.INFO);
        }
        return context.getHistory();
    }
}
