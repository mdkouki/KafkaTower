package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.OwnershipLimits;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;

import java.util.List;

/**
 * The topics a bulk operation applies to, all in one cluster: the listed ones, or, when none are
 * listed, every topic the given team currently owns in that cluster.
 */
public record TopicSelection(String cluster, List<String> topics, Long topicsOfTeamId) {

    public List<TopicKey> resolve(OwnershipLookup lookup) {
        if (cluster == null || cluster.isBlank()) {
            throw Refusal.invalid("A cluster is required.");
        }
        if (topics != null && topics.size() > OwnershipLimits.MAX_TOPICS_PER_BULK) {
            throw tooMany();
        }
        List<TopicKey> keys = topics == null || topics.isEmpty() ? ownedByTeam(lookup)
                : topics.stream().map(String::trim).filter(topic -> !topic.isEmpty()).distinct()
                        .map(topic -> new TopicKey(cluster, topic)).toList();
        if (keys.isEmpty()) {
            throw Refusal.invalid("Select at least one topic.");
        }
        if (keys.size() > OwnershipLimits.MAX_TOPICS_PER_BULK) {
            throw tooMany();
        }
        return keys;
    }

    private static RuntimeException tooMany() {
        return Refusal.invalid("At most " + OwnershipLimits.MAX_TOPICS_PER_BULK + " topics can be selected at once.");
    }

    private List<TopicKey> ownedByTeam(OwnershipLookup lookup) {
        if (topicsOfTeamId == null) {
            return List.of();
        }
        return lookup.topicsOwnedBy(topicsOfTeamId, cluster).stream().map(TopicOwnership::topic).toList();
    }
}
