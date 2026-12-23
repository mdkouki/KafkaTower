package com.lynra.kafkatower.ownership;

import java.util.Collection;
import java.util.Map;

/** Whether topics currently exist in a cluster, checked live against Kafka; a cluster that cannot be asked is never reported as "absent". */
public interface TopicExistence {

    /** Throws a 503 refusal when the cluster cannot be asked. */
    boolean exists(String cluster, String topicName);

    /** Existence per topic name of one cluster; empty when the cluster cannot be asked (unknown). */
    Map<String, Boolean> presence(String cluster, Collection<String> topicNames);
}
