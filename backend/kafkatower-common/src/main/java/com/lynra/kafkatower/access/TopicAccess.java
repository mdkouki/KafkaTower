package com.lynra.kafkatower.access;

import org.springframework.security.core.Authentication;

import java.util.Collection;
import java.util.List;

/**
 * Answers which topics a signed-in user may see and use. Every place that returns or acts on
 * topic data asks here, so how access is decided can change without touching those places.
 */
public interface TopicAccess {

    boolean canAccess(Authentication user, String cluster, String topic);

    /** True when the user is limited by nothing, so callers can return their data as it is. */
    boolean isUnrestricted(Authentication user);

    default List<String> filter(Authentication user, String cluster, Collection<String> topics) {
        return topics.stream().filter(topic -> canAccess(user, cluster, topic)).toList();
    }
}
