package com.lynra.kafkatower.agents.core.lifecycle;

import com.embabel.agent.api.tool.callback.BeforeLlmCallContext;
import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProcessKilledGuardTest {

    private final BeforeLlmCallContext llmCall = new BeforeLlmCallContext(List.of(), 2, List.of(), null);

    @AfterEach
    void clearProcess() {
        AgentProcess.Companion.remove();
    }

    private static AgentProcess processWithStatus(AgentProcessStatusCode status) {
        AgentProcess process = mock(AgentProcess.class);
        when(process.getStatus()).thenReturn(status);
        AgentProcess.Companion.set(process);
        return process;
    }

    @Test
    void theNextLlmCallOfAKilledProcessIsStoppedWithAnExceptionEmbabelDoesNotRetry() {
        processWithStatus(AgentProcessStatusCode.KILLED);

        assertThatThrownBy(() -> ProcessKilledGuard.INSTANCE.transformBeforeLlmCall(llmCall))
                .isInstanceOf(GuardRailViolationException.class)
                .hasMessageContaining("LLM call 3");
    }

    @Test
    void theNextLlmCallOfARunningProcessGoesAheadWithTheHistoryUnchanged() {
        processWithStatus(AgentProcessStatusCode.RUNNING);

        assertThat(ProcessKilledGuard.INSTANCE.transformBeforeLlmCall(llmCall)).isSameAs(llmCall.getHistory());
    }

    @Test
    void anLlmCallOutsideAnyProcessGoesAhead() {
        assertThatCode(() -> ProcessKilledGuard.INSTANCE.transformBeforeLlmCall(llmCall)).doesNotThrowAnyException();
    }
}
