package com.lynra.kafkatower.access;

import java.util.Collection;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Decides which ACL resource names stay visible. A name ending in {@code *} comes from a PREFIXED
 * or wildcard binding and stays when it covers at least one accessible topic; any other name is a
 * LITERAL binding and stays only for an accessible topic.
 */
public final class AclTopicNames {

    private static final String PREFIX_MARK = "*";

    private AclTopicNames() {
    }

    public static Predicate<String> visibleFor(Collection<String> accessibleTopics) {
        Set<String> accessible = Set.copyOf(accessibleTopics);
        return aclName -> covers(aclName, accessible);
    }

    private static boolean covers(String aclName, Set<String> accessible) {
        if (!aclName.endsWith(PREFIX_MARK)) {
            return accessible.contains(aclName);
        }
        String stem = aclName.substring(0, aclName.length() - PREFIX_MARK.length());
        return accessible.stream().anyMatch(topic -> topic.startsWith(stem));
    }
}
