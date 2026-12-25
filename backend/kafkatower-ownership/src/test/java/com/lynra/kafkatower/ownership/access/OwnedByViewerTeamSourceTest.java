package com.lynra.kafkatower.ownership.access;

import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnedByViewerTeamSourceTest {

    private final OwnershipLookup lookup = mock(OwnershipLookup.class);
    private final OwnedByViewerTeamSource source = new OwnedByViewerTeamSource(lookup);
    private final Viewer member = new Viewer("alice", "Alice", false, Set.of(1L));

    private static TopicOwnership owned(String topic, long teamId) {
        return new TopicOwnership(new TopicKey("prod", topic), new TeamRef(teamId, "team"), Instant.EPOCH);
    }

    @Test
    void grantsATopicOwnedByATeamOfTheViewer() {
        when(lookup.ownerOf(new TopicKey("prod", "A"))).thenReturn(Optional.of(owned("A", 1)));

        assertThat(source.grants(member, new TopicKey("prod", "A"))).isTrue();
    }

    @Test
    void doesNotGrantTopicsOfOtherTeamsOrWithoutOwner() {
        when(lookup.ownerOf(new TopicKey("prod", "B"))).thenReturn(Optional.of(owned("B", 2)));
        when(lookup.ownerOf(new TopicKey("prod", "U"))).thenReturn(Optional.empty());

        assertThat(source.grants(member, new TopicKey("prod", "B"))).isFalse();
        assertThat(source.grants(member, new TopicKey("prod", "U"))).isFalse();
    }

    @Test
    void grantsInBulkFromOneListingOfTheCluster() {
        when(lookup.ownershipsIn("prod")).thenReturn(List.of(owned("A", 1), owned("B", 2)));

        assertThat(source.grantedAmong(member, "prod", List.of("A", "B", "U"))).containsExactly("A");
    }
}
