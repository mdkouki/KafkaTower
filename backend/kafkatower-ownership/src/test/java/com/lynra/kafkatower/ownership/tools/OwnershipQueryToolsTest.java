package com.lynra.kafkatower.ownership.tools;

import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.web.OwnershipLookupController;
import com.lynra.kafkatower.access.AssistantCaller;
import com.lynra.kafkatower.access.TopicAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OwnershipQueryToolsTest {

    private final OwnershipLookup lookup = mock(OwnershipLookup.class);
    private final TopicAccess access = mock(TopicAccess.class);
    private final OwnershipQueryTools tools = new OwnershipQueryTools(lookup, access);
    private final TopicOwnership orders = new TopicOwnership(new TopicKey("prod", "orders"), new TeamRef(1, "Payments"),
            Instant.parse("2026-03-01T10:00:00Z"));

    @BeforeEach
    void everythingIsAccessibleUnlessATestSaysOtherwise() {
        when(access.canAccess(any(), anyString(), anyString())).thenReturn(true);
    }

    @AfterEach
    void clearCaller() {
        AssistantCaller.clear();
    }

    @Test
    void anInaccessibleTopicIsAnsweredLikeAnUnownedOne() {
        TestingAuthenticationToken alice = new TestingAuthenticationToken("alice", "n");
        AssistantCaller.register(alice);
        when(access.canAccess(alice, "prod", "orders")).thenReturn(false);
        when(lookup.ownerOf(new TopicKey("prod", "orders"))).thenReturn(Optional.of(orders));

        assertThat(tools.whoOwnsTopic("prod", "orders")).isEqualTo("Topic 'orders' on 'prod' has no owner.")
                .doesNotContain("Payments");
    }

    @Test
    void topicsOfTeamKeepsOnlyTheTopicsTheCallerMayAccess() {
        TestingAuthenticationToken alice = new TestingAuthenticationToken("alice", "n");
        AssistantCaller.register(alice);
        TopicOwnership hidden = new TopicOwnership(new TopicKey("prod", "secret"), new TeamRef(1, "Payments"),
                Instant.parse("2026-03-01T10:00:00Z"));
        when(lookup.topicsOwnedByTeamNamed("Payments")).thenReturn(List.of(orders, hidden));
        when(access.canAccess(alice, "prod", "secret")).thenReturn(false);

        assertThat(tools.topicsOfTeam("Payments", "")).contains("1 topic(s)").contains("prod / orders").doesNotContain("secret");
    }

    @Test
    void topicsOfTeamSaysTheTeamOwnsNothingWhenEveryTopicIsHidden() {
        when(lookup.topicsOwnedByTeamNamed("Payments")).thenReturn(List.of(orders));
        when(access.canAccess(any(), anyString(), anyString())).thenReturn(false);

        assertThat(tools.topicsOfTeam("Payments", "")).contains("owns no topics");
    }

    @Test
    void whoOwnsTopicNamesTheOwningTeamOrSaysThereIsNone() {
        when(lookup.ownerOf(new TopicKey("prod", "orders"))).thenReturn(Optional.of(orders));
        when(lookup.ownerOf(new TopicKey("prod", "free"))).thenReturn(Optional.empty());

        assertThat(tools.whoOwnsTopic("prod", "orders")).contains("Payments").contains("2026-03-01T10:00:00Z");
        assertThat(tools.whoOwnsTopic("prod", "free")).contains("has no owner");
    }

    @Test
    void topicsOfTeamListsTheOwnedTopicsInOneOrAllClusters() {
        when(lookup.topicsOwnedByTeamNamed("Payments")).thenReturn(List.of(orders));
        when(lookup.topicsOwnedByTeamNamed("Payments", "prod")).thenReturn(List.of(orders));
        when(lookup.topicsOwnedByTeamNamed("Nobody")).thenReturn(List.of());

        assertThat(tools.topicsOfTeam("Payments", "")).contains("1 topic(s)").contains("prod / orders");
        assertThat(tools.topicsOfTeam("Payments", null)).contains("prod / orders");
        assertThat(tools.topicsOfTeam("Payments", "prod")).contains("prod / orders");
        assertThat(tools.topicsOfTeam("Nobody", " ")).contains("owns no topics");
        assertThat(tools.topicsOfTeam("Nobody", "prod")).contains("in cluster 'prod'");
    }

    @Test
    void theToolsAnswerFromTheSameLookupAsTheApi() {
        when(lookup.ownerOf(new TopicKey("prod", "orders"))).thenReturn(Optional.of(orders));

        TopicOwnership api = new OwnershipLookupController(lookup).ownerOfTopic("prod", "orders");

        assertThat(tools.whoOwnsTopic("prod", "orders")).contains(api.owner().name());
    }
}
