package com.lynra.kafkatower.content;

import org.apache.kafka.common.Uuid;

import java.util.Optional;
import java.util.Set;
import java.util.OptionalLong;

/** Cluster metadata the search needs beyond what a consumer offers; every answer may be unavailable. */
public interface TopicCatalog {

    /** The topic's id, which changes when the topic is recreated. */
    Optional<Uuid> topicId(String cluster, String topic);

    /** Names of all topics, empty when the cluster cannot be asked (so "unknown" is told apart from "no such topic"). */
    Optional<Set<String>> topicNames(String cluster);

    /** Logical size on disk (largest replica of each partition), when the brokers allow reading it. */
    OptionalLong sizeBytes(String cluster, String topic);
}
