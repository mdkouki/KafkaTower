package com.lynra.kafkatower.ownership.domain;

/** How many requests are pending on one topic. */
public record PendingOnTopic(String cluster, String topic, long count) {
}
