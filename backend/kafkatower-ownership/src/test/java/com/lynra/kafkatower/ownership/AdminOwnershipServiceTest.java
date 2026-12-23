package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.OwnershipEventType;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.TopicSelection;
import com.lynra.kafkatower.ownership.view.AdminOwnerView;
import com.lynra.kafkatower.ownership.view.HistoryEntryView;
import com.lynra.kafkatower.ownership.view.ItemResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

class AdminOwnershipServiceTest extends RequestDbTest {

    private Team payments;
    private Team billing;
    private Viewer alice;

    @BeforeEach
    void teamsAndMembers() {
        payments = team("Payments");
        billing = team("Billing");
        alice = memberOf("alice", payments);
    }

    private TopicSelection topics(String... names) {
        return new TopicSelection(CLUSTER, List.of(names), null);
    }

    private List<HistoryEntryView> historyOf(String topicName) {
        return history.historyOf(topic(topicName));
    }

    @Test
    void assigningAnUnownedTopicWritesAnAssignedEventWithoutRequestLink() {
        List<ItemResult> results = direct.assign(admin(), topics("orders"), payments.getId(), "initial owner");

        assertThat(results).extracting(ItemResult::success).containsExactly(true);
        assertThat(ownerIdOf("orders")).isEqualTo(payments.getId());
        assertThat(historyOf("orders")).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(OwnershipEventType.ADMIN_ASSIGNED);
            assertThat(e.requestId()).isNull();
            assertThat(e.approverName()).isEqualTo("Root Admin");
            assertThat(e.teamName()).isEqualTo("Payments");
            assertThat(e.comment()).isEqualTo("initial owner");
        });
    }

    @Test
    void reassigningWritesAReassignedEventAndSupersedesPendingRequests() {
        owns(payments, "orders");
        OwnershipRequest pending = takeOne(memberOf("bob", billing), billing, "orders");

        direct.assign(admin(), topics("orders"), billing.getId(), null);

        assertThat(ownerIdOf("orders")).isEqualTo(billing.getId());
        assertThat(historyOf("orders")).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(OwnershipEventType.ADMIN_REASSIGNED);
            assertThat(e.previousTeamName()).isEqualTo("Payments");
            assertThat(e.requestId()).isNull();
        });
        RequestOutcomeCheck.assertSuperseded(queries.detail(admin(), pending.getId()).request());
    }

    @Test
    void clearingRemovesTheOwnerWritesAClearedEventAndSupersedesPendingRequests() {
        owns(payments, "orders");
        OwnershipRequest pending = takeOne(memberOf("bob", billing), billing, "orders");

        List<ItemResult> results = direct.clear(admin(), topics("orders", "unowned"), "retired");

        assertThat(results).extracting(ItemResult::success).containsExactly(true, false);
        assertThat(lookup.ownerOf(topic("orders"))).isEmpty();
        assertThat(historyOf("orders")).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(OwnershipEventType.ADMIN_CLEARED);
            assertThat(e.previousTeamName()).isEqualTo("Payments");
            assertThat(e.teamName()).isNull();
            assertThat(e.requestId()).isNull();
        });
        RequestOutcomeCheck.assertSuperseded(queries.detail(admin(), pending.getId()).request());
    }

    @Test
    void bulkAssignReportsEachTopicAndSkipsOnesTheTeamAlreadyOwnsOrThatDoNotExist() {
        owns(payments, "mine");
        missingTopics.add(topic("ghost"));

        List<ItemResult> results = direct.assign(admin(), topics("mine", "ghost", "fresh"), payments.getId(), null);

        assertThat(results).extracting(ItemResult::success).containsExactly(false, false, true);
        assertThat(results.get(0).message()).contains("already owns");
        assertThat(results.get(1).message()).contains("does not exist");
        assertThat(historyOf("mine")).isEmpty();
        assertThat(ownerIdOf("fresh")).isEqualTo(payments.getId());
    }

    @Test
    void assigningToAllTopicsOfAnotherTeamMovesThemAll() {
        owns(payments, "a");
        owns(payments, "b");

        List<ItemResult> results = direct.assign(admin(), new TopicSelection(CLUSTER, List.of(), payments.getId()),
                billing.getId(), null);

        assertThat(results).hasSize(2).extracting(ItemResult::success).containsOnly(true);
        assertThat(lookup.topicsOwnedBy(payments.getId())).isEmpty();
        assertThat(lookup.topicsOwnedBy(billing.getId(), CLUSTER)).hasSize(2);
    }

    @Test
    void anAssignmentToAnUnknownTeamIsRefused() {
        assertRefused(() -> direct.assign(admin(), topics("orders"), 9999, null), HttpStatus.NOT_FOUND, "no team");
    }

    @Test
    void purgeRemovesTheOwnershipOfAVanishedTopicAndWritesAPurgedEvent() {
        owns(payments, "gone");
        missingTopics.add(topic("gone"));

        direct.purge(admin(), topic("gone"), "cleanup");

        assertThat(lookup.ownerOf(topic("gone"))).isEmpty();
        assertThat(historyOf("gone")).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(OwnershipEventType.PURGED);
            assertThat(e.previousTeamName()).isEqualTo("Payments");
            assertThat(e.requestId()).isNull();
        });
    }

    @Test
    void purgeIsRefusedForATopicThatStillExistsOrHasNoOwner() {
        owns(payments, "alive");

        assertRefused(() -> direct.purge(admin(), topic("alive"), null), HttpStatus.CONFLICT, "still exists");
        assertRefused(() -> direct.purge(admin(), topic("nobody"), null), HttpStatus.UNPROCESSABLE_ENTITY, "no owner");
        assertThat(lookup.ownerOf(topic("alive"))).isPresent();
    }

    @Test
    void whenKafkaCannotBeAskedThePurgeIsRefusedAndTheOwnersShowNoVerdict() {
        owns(payments, "unknown");
        org.mockito.Mockito.doThrow(Refusal.unavailable("Cluster 'prod' cannot be reached")).when(existence).exists(any(), any());
        when(existence.presence(any(), anyCollection())).thenReturn(java.util.Map.of());

        assertRefused(() -> direct.purge(admin(), topic("unknown"), null), HttpStatus.SERVICE_UNAVAILABLE, "cannot be reached");
        assertThat(lookup.ownerOf(topic("unknown"))).isPresent();
        assertThat(direct.ownersIn(CLUSTER)).singleElement().satisfies(o -> assertThat(o.topicExists()).isNull());
    }

    @Test
    void historySurvivesAndKeepsGrowingInOrder() {
        direct.assign(admin(), topics("orders"), payments.getId(), null);
        clock.advance(java.time.Duration.ofMinutes(1));
        direct.assign(admin(), topics("orders"), billing.getId(), null);
        clock.advance(java.time.Duration.ofMinutes(1));
        direct.clear(admin(), topics("orders"), null);

        assertThat(historyOf("orders")).extracting(HistoryEntryView::type).containsExactly(
                OwnershipEventType.ADMIN_ASSIGNED, OwnershipEventType.ADMIN_REASSIGNED, OwnershipEventType.ADMIN_CLEARED);
    }

    @Test
    void adminsSeeWhichOwnedTopicsHaveVanished() {
        owns(payments, "alive");
        owns(payments, "gone");
        missingTopics.add(topic("gone"));

        List<AdminOwnerView> owners = direct.ownersIn(CLUSTER);

        assertThat(owners).extracting(o -> o.owner().topic() + ":" + o.topicExists()).containsExactly("alive:true", "gone:false");
    }

    /** Asserts the state without repeating the lookup in each test. */
    private static final class RequestOutcomeCheck {
        static void assertSuperseded(com.lynra.kafkatower.ownership.view.RequestView view) {
            assertThat(view.state()).isEqualTo(RequestState.SUPERSEDED);
            assertThat(view.outcome().supersededByRequestId()).isNull();
        }
    }
}
