package com.lynra.kafkatower.ownership.access;

import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/** One reason a user may access a topic. A topic is accessible when any source grants it. */
public interface TopicAccessSource {

    boolean grants(Viewer viewer, TopicKey topic);

    /** The candidates of one cluster this source grants; sources that can answer in bulk override it. */
    default Set<String> grantedAmong(Viewer viewer, String cluster, Collection<String> candidates) {
        return candidates.stream()
                .filter(candidate -> grants(viewer, new TopicKey(cluster, candidate)))
                .collect(Collectors.toSet());
    }
}
