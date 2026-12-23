package com.lynra.kafkatower.ownership;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Identifies what is owned: one topic of one cluster. The single abstraction for the ownership key, so
 * that per-cluster teams or permissions can later widen or narrow it in one place.
 */
@Embeddable
public record TopicKey(@Column(name = "cluster_name") String cluster, @Column(name = "topic_name") String topic) {
}
