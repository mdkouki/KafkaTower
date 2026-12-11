package com.lynra.kafkatower.agents.specialists.kafka;

/**
 * Result of the metrics step that runs before {@code gatherAdminState}: the few entities (topics,
 * consumer groups, principals) that metrics rank as worth examining, so the admin step describes
 * those and not the whole population. Empty when the question needs no narrowing or metrics are
 * unavailable.
 */
public record EntityNarrowing(String summary) {

    static final String NOT_NEEDED_MARKER = "NO_NARROWING_NEEDED";

    static EntityNarrowing none() {
        return new EntityNarrowing("");
    }

    static EntityNarrowing fromResponse(String response) {
        if (response == null || response.contains(NOT_NEEDED_MARKER)) {
            return none();
        }
        return new EntityNarrowing(response.strip());
    }

    boolean hasEntities() {
        return !summary.isBlank();
    }
}
