package com.lynra.kafkatower.ownership.access;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/** Grants the topics owned by one of the viewer's active teams. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class OwnedByViewerTeamSource implements TopicAccessSource {

    private final OwnershipLookup lookup;

    public OwnedByViewerTeamSource(OwnershipLookup lookup) {
        this.lookup = lookup;
    }

    @Override
    public boolean grants(Viewer viewer, TopicKey topic) {
        return lookup.ownerOf(topic).map(ownership -> viewer.isMemberOf(ownership.owner().id())).orElse(false);
    }

    @Override
    public Set<String> grantedAmong(Viewer viewer, String cluster, Collection<String> candidates) {
        Set<String> ownedByViewerTeams = lookup.ownershipsIn(cluster).stream()
                .filter(ownership -> viewer.isMemberOf(ownership.owner().id()))
                .map(TopicOwnership::topic)
                .map(TopicKey::topic)
                .collect(Collectors.toSet());
        return candidates.stream().filter(ownedByViewerTeams::contains).collect(Collectors.toSet());
    }
}
