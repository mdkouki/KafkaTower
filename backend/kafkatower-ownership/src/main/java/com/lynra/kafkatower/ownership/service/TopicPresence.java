package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TopicExistence;
import com.lynra.kafkatower.ownership.TopicKey;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Asks Kafka once per cluster for a whole selection of topics. */
final class TopicPresence {

    private TopicPresence() {
    }

    /** Existence per topic; topics of clusters that cannot be asked are missing from the result (unknown). */
    static Map<TopicKey, Boolean> lookup(TopicExistence existence, Collection<TopicKey> topics) {
        Map<TopicKey, Boolean> presence = new HashMap<>();
        topics.stream().collect(Collectors.groupingBy(TopicKey::cluster))
                .forEach((cluster, topicsOfCluster) -> existence
                        .presence(cluster, topicsOfCluster.stream().map(TopicKey::topic).toList())
                        .forEach((topicName, exists) -> presence.put(new TopicKey(cluster, topicName), exists)));
        return presence;
    }

    /** Like {@link #lookup} but refuses when a cluster cannot be asked. */
    static Map<TopicKey, Boolean> require(TopicExistence existence, Collection<TopicKey> topics) {
        Map<TopicKey, Boolean> presence = lookup(existence, topics);
        topics.stream().filter(topic -> !presence.containsKey(topic)).findFirst().ifPresent(unchecked -> {
            throw Refusal.unavailable("Cluster '" + unchecked.cluster() + "' cannot be reached, so the topic cannot be checked.");
        });
        return presence;
    }
}
