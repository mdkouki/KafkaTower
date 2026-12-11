package com.lynra.kafkatower.offload;

import com.embabel.agent.api.common.PromptRunner;

/**
 * What an agent needs to work with tool results that are too large for its context. The agent
 * keeps building its own {@link PromptRunner}; the offloader only decides how the question is run on it.
 */
public interface ContextOffloader {

    /** Runs {@code question} on {@code runner}, which must already carry the agent's own tools and system prompt. */
    String answer(PromptRunner runner, String question);

    /** Instructions for the agent's system prompt on how to read what this offloader hands out. */
    String guidance();
}
