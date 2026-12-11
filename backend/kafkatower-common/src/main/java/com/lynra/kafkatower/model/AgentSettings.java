package com.lynra.kafkatower.model;

/** Tuning of the investigation agents, saved from the admin console. */
public record AgentSettings(int maxRounds, long slowCallWarningMs) {

    public static final String SECTION = "agent";

    public static final int MIN_ROUNDS = 1;
    public static final int MAX_ROUNDS = 10;
}
