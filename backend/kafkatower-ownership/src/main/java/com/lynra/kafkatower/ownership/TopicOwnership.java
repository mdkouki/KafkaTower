package com.lynra.kafkatower.ownership;

import java.time.Instant;

/** The current owner of one topic. */
public record TopicOwnership(TopicKey topic, TeamRef owner, Instant assignedAt) {
}
