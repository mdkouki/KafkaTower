package com.lynra.kafkatower.ownership.access;

import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnershipTopicAccessTest {

    private static final long MY_TEAM = 1;
    private static final long OTHER_TEAM = 2;

    private final ViewerResolver viewers = mock(ViewerResolver.class);
    private final OwnershipLookup lookup = mock(OwnershipLookup.class);
    private final Authentication user = new TestingAuthenticationToken("alice", "n");
    private final Authentication admin = new TestingAuthenticationToken("root", "n");

    private OwnershipTopicAccess access;

    @BeforeEach
    void setUp() {
        when(viewers.resolve(admin)).thenReturn(new Viewer("root", "Root", true, Set.of()));
        when(lookup.ownerOf(new TopicKey("prod", "A"))).thenReturn(Optional.of(owned("A", MY_TEAM)));
        when(lookup.ownerOf(new TopicKey("prod", "B"))).thenReturn(Optional.of(owned("B", OTHER_TEAM)));
        when(lookup.ownerOf(new TopicKey("prod", "U"))).thenReturn(Optional.empty());
        when(lookup.ownershipsIn("prod")).thenReturn(List.of(owned("A", MY_TEAM), owned("B", OTHER_TEAM)));
        access = accessWith(new OwnedByViewerTeamSource(lookup));
    }

    private OwnershipTopicAccess accessWith(TopicAccessSource... sources) {
        return new OwnershipTopicAccess(viewers, List.of(sources));
    }

    private void aliceIsInTeams(Long... teamIds) {
        when(viewers.resolve(user)).thenReturn(new Viewer("alice", "Alice", false, Set.of(teamIds)));
    }

    private static TopicOwnership owned(String topic, long teamId) {
        return new TopicOwnership(new TopicKey("prod", topic), new TeamRef(teamId, "team-" + teamId), Instant.EPOCH);
    }

    @Test
    void aMemberSeesOnlyTheTopicsOfTheirTeam() {
        aliceIsInTeams(MY_TEAM);

        assertThat(access.canAccess(user, "prod", "A")).isTrue();
        assertThat(access.canAccess(user, "prod", "B")).isFalse();
        assertThat(access.canAccess(user, "prod", "U")).isFalse();
        assertThat(access.filter(user, "prod", List.of("A", "B", "U"))).containsExactly("A");
    }

    @Test
    void aUserInTwoTeamsSeesTheTopicsOfBoth() {
        aliceIsInTeams(MY_TEAM, OTHER_TEAM);

        assertThat(access.filter(user, "prod", List.of("A", "B", "U"))).containsExactly("A", "B");
    }

    @Test
    void aUserInNoTeamSeesNothing() {
        aliceIsInTeams();

        assertThat(access.canAccess(user, "prod", "A")).isFalse();
        assertThat(access.filter(user, "prod", List.of("A", "B", "U"))).isEmpty();
    }

    @Test
    void anAdminIsNeverLimited() {
        assertThat(access.isUnrestricted(admin)).isTrue();
        assertThat(access.canAccess(admin, "prod", "U")).isTrue();
        assertThat(access.filter(admin, "prod", List.of("A", "B", "U"))).containsExactly("A", "B", "U");
    }

    @Test
    void aNonAdminIsRestricted() {
        aliceIsInTeams(MY_TEAM);

        assertThat(access.isUnrestricted(user)).isFalse();
    }

    @Test
    void noSignedInUserGetsNothing() {
        assertThat(access.canAccess(null, "prod", "A")).isFalse();
        assertThat(access.isUnrestricted(null)).isFalse();
        assertThat(access.filter(null, "prod", List.of("A"))).isEmpty();
    }

    @Test
    void ownershipIsReadOnEveryCallSoATransferAppliesAtOnce() {
        aliceIsInTeams(MY_TEAM);
        assertThat(access.canAccess(user, "prod", "A")).isTrue();

        when(lookup.ownerOf(new TopicKey("prod", "A"))).thenReturn(Optional.of(owned("A", OTHER_TEAM)));

        assertThat(access.canAccess(user, "prod", "A")).isFalse();
    }

    @Test
    void anAdditionalSourceGrantsTopicsWithoutChangingThePolicy() {
        aliceIsInTeams(MY_TEAM);
        TopicAccessSource grantsB = (viewer, topic) -> topic.topic().equals("B");

        OwnershipTopicAccess withExtraSource = accessWith(new OwnedByViewerTeamSource(lookup), grantsB);

        assertThat(withExtraSource.canAccess(user, "prod", "B")).isTrue();
        assertThat(withExtraSource.canAccess(user, "prod", "U")).isFalse();
        assertThat(withExtraSource.filter(user, "prod", List.of("A", "B", "U"))).containsExactly("A", "B");
    }
}
