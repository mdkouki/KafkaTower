package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.CreateRequestCommand;
import com.lynra.kafkatower.ownership.service.TopicSelection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RequestCreationServiceTest extends RequestDbTest {

    private Team payments;
    private Team billing;

    @BeforeEach
    void teams() {
        payments = team("Payments");
        billing = team("Billing");
    }

    @Test
    void aTakeOnAnOwnedTopicHasTheOwnerAsCounterpartyAndRecordsRequesterAndNames() {
        Viewer alice = memberOf("alice", payments);
        owns(billing, "orders");

        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertThat(request.getType()).isEqualTo(RequestType.TAKE);
        assertThat(request.getInitiatorTeamName()).isEqualTo("Payments");
        assertThat(request.getCounterpartyTeamId()).isEqualTo(billing.getId());
        assertThat(request.getCounterpartyTeamName()).isEqualTo("Billing");
        assertThat(request.getOwnerTeamName()).isEqualTo("Billing");
        assertThat(request.getRequesterId()).isEqualTo("alice");
        assertThat(request.getRequesterName()).isEqualTo("User alice");
        assertThat(request.getCreatedAt()).isEqualTo(clock.instant());
        assertThat(request.getBatchId()).isNull();
    }

    @Test
    void aTakeOnAnUnownedTopicHasNoCounterparty() {
        Viewer alice = memberOf("alice", payments);

        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertThat(request.hasCounterparty()).isFalse();
        assertThat(request.getOwnerTeamId()).isNull();
    }

    @Test
    void aHandoverHasTheReceivingTeamAsCounterparty() {
        Viewer alice = memberOf("alice", payments);
        owns(payments, "orders");

        OwnershipRequest request = handover(alice, payments, billing, "moving", "orders").get(0);

        assertThat(request.getType()).isEqualTo(RequestType.HANDOVER);
        assertThat(request.getCounterpartyTeamId()).isEqualTo(billing.getId());
        assertThat(request.getOwnerTeamId()).isEqualTo(payments.getId());
        assertThat(request.newOwnerTeamId()).isEqualTo(billing.getId());
    }

    @Test
    void aTopicThatDoesNotExistInTheClusterIsRefused() {
        Viewer alice = memberOf("alice", payments);
        missingTopics.add(topic("ghost"));

        assertRefused(() -> take(alice, payments, "why", "ghost"), HttpStatus.UNPROCESSABLE_ENTITY, "does not exist");
    }

    @Test
    void theOwnerCannotTakeItsOwnTopic() {
        Viewer alice = memberOf("alice", payments);
        owns(payments, "orders");

        assertRefused(() -> take(alice, payments, "why", "orders"), HttpStatus.UNPROCESSABLE_ENTITY, "already owns");
    }

    @Test
    void aHandoverToTheOwningTeamItselfIsRefused() {
        Viewer alice = memberOf("alice", payments);
        owns(payments, "orders");

        assertRefused(() -> handover(alice, payments, payments, "why", "orders"),
                HttpStatus.UNPROCESSABLE_ENTITY, "already owns");
    }

    @Test
    void aHandoverByATeamThatDoesNotOwnTheTopicIsRefused() {
        Viewer alice = memberOf("alice", payments);
        owns(billing, "orders");
        team("Unrelated");

        assertRefused(() -> handover(alice, payments, billing, "why", "orders"),
                HttpStatus.UNPROCESSABLE_ENTITY, "does not own");
        assertRefused(() -> handover(alice, payments, billing, "why", "unowned"),
                HttpStatus.UNPROCESSABLE_ENTITY, "does not own");
    }

    @Test
    void aHandoverNeedsAReceivingTeam() {
        Viewer alice = memberOf("alice", payments);
        owns(payments, "orders");

        assertRefused(() -> creation.create(alice, new CreateRequestCommand(RequestType.HANDOVER, payments.getId(), null,
                        new TopicSelection(CLUSTER, List.of("orders"), null), "why")),
                HttpStatus.UNPROCESSABLE_ENTITY, "receives");
    }

    @Test
    void theReasonIsMandatoryAndLimited() {
        Viewer alice = memberOf("alice", payments);

        assertRefused(() -> take(alice, payments, null, "orders"), HttpStatus.UNPROCESSABLE_ENTITY, "reason is required");
        assertRefused(() -> take(alice, payments, "   ", "orders"), HttpStatus.UNPROCESSABLE_ENTITY, "reason is required");
        assertRefused(() -> take(alice, payments, "x".repeat(OwnershipLimits.MAX_REASON_LENGTH + 1), "orders"),
                HttpStatus.UNPROCESSABLE_ENTITY, "limited to 1000");
        assertThat(take(alice, payments, "x".repeat(OwnershipLimits.MAX_REASON_LENGTH), "orders")).hasSize(1);
    }

    @Test
    void aNonMemberOfTheInitiatingTeamCannotFileForIt() {
        Viewer bob = memberOf("bob", billing);

        assertRefused(() -> take(bob, payments, "why", "orders"), HttpStatus.FORBIDDEN, "member of 'Payments'");
    }

    @Test
    void anAdminWhoIsNoMemberCannotFileForATeamEither() {
        assertRefused(() -> take(admin(), payments, "why", "orders"), HttpStatus.FORBIDDEN, "member of");
    }

    @Test
    void aDeletedTeamCannotBeRequestingOrReceiving() {
        Viewer alice = memberOf("alice", payments);
        Team gone = team("Gone");
        teamService.delete(gone.getId());
        owns(payments, "orders");

        assertRefused(() -> handover(alice, payments, gone, "why", "orders"), HttpStatus.NOT_FOUND, "no team");
    }

    @Test
    void aBatchCreatesOneIndependentRequestPerTopicWithOneBatchIdAndReason() {
        Viewer alice = memberOf("alice", payments);

        List<OwnershipRequest> batch = take(alice, payments, "all of them", "a", "b", "c");

        assertThat(batch).hasSize(3);
        assertThat(batch).extracting(OwnershipRequest::getTopic).containsExactly("a", "b", "c");
        assertThat(batch).extracting(OwnershipRequest::getBatchId).doesNotContainNull().containsOnly(batch.get(0).getBatchId());
        assertThat(batch).extracting(OwnershipRequest::getReason).containsOnly("all of them");
    }

    @Test
    void aBatchWithOneInvalidTopicCreatesNothing() {
        Viewer alice = memberOf("alice", payments);
        owns(payments, "b");

        assertRefused(() -> take(alice, payments, "why", "a", "b"), HttpStatus.UNPROCESSABLE_ENTITY, "already owns");
        assertThat(queries.pending(admin(), false)).isEmpty();
    }

    @Test
    void allTopicsOfATeamInOneClusterCanBeSelectedForABatch() {
        Viewer bob = memberOf("bob", billing);
        owns(payments, "a");
        owns(payments, "b");
        registry.assign(new TopicKey("other", "c"), payments.getId());

        List<OwnershipRequest> batch = creation.create(bob, new CreateRequestCommand(RequestType.TAKE, billing.getId(), null,
                new TopicSelection(CLUSTER, List.of(), payments.getId()), "take over"));

        assertThat(batch).extracting(OwnershipRequest::getTopic).containsExactly("a", "b");
    }

    @Test
    void selectingNothingIsRefused() {
        Viewer alice = memberOf("alice", payments);

        assertRefused(() -> take(alice, payments, "why"), HttpStatus.UNPROCESSABLE_ENTITY, "at least one topic");
    }

    @Test
    void moreTopicsThanTheBulkLimitAreRefusedBeforeKafkaIsAsked() {
        Viewer alice = memberOf("alice", payments);
        String[] tooMany = java.util.stream.IntStream.rangeClosed(1, OwnershipLimits.MAX_TOPICS_PER_BULK + 1)
                .mapToObj(i -> "t" + i).toArray(String[]::new);

        assertRefused(() -> take(alice, payments, "why", tooMany), HttpStatus.UNPROCESSABLE_ENTITY, "At most");
        org.mockito.Mockito.verifyNoInteractions(existence);
    }

    @Test
    void aBulkRequestAsksKafkaOnceForAllItsTopics() {
        Viewer alice = memberOf("alice", payments);

        assertThat(take(alice, payments, "why", "a", "b", "c")).hasSize(3);
        org.mockito.Mockito.verify(existence, org.mockito.Mockito.times(1)).presence(org.mockito.ArgumentMatchers.eq("prod"), org.mockito.ArgumentMatchers.anyCollection());
        org.mockito.Mockito.verify(existence, org.mockito.Mockito.never()).exists(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
