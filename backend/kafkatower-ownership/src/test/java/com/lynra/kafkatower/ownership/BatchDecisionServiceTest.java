package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.view.ItemResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BatchDecisionServiceTest extends RequestDbTest {

    private Team payments;
    private Team billing;
    private Viewer alice;
    private Viewer bob;

    @BeforeEach
    void teamsAndMembers() {
        payments = team("Payments");
        billing = team("Billing");
        alice = memberOf("alice", payments);
        bob = memberOf("bob", billing);
    }

    private RequestState stateOf(OwnershipRequest request) {
        return queries.detail(admin(), request.getId()).request().state();
    }

    @Test
    void approveAllSettlesEveryRequestOfTheBatchAndLeavesOthersAlone() {
        List<OwnershipRequest> batch = take(alice, payments, "all", "a", "b");
        OwnershipRequest outsider = takeOne(alice, payments, "c");

        List<ItemResult> results = batches.approveAll(admin(), batch.get(0).getBatchId(), null);

        assertThat(results).extracting(ItemResult::success).containsExactly(true, true);
        assertThat(ownerIdOf("a")).isEqualTo(payments.getId());
        assertThat(ownerIdOf("b")).isEqualTo(payments.getId());
        assertThat(stateOf(outsider)).isEqualTo(RequestState.PENDING);
    }

    @Test
    void approveAllReportsBlockedAndVanishedRequestsIndividuallyAndApprovesTheRest() {
        owns(billing, "blocked");
        List<OwnershipRequest> batch = take(alice, payments, "all", "blocked", "vanished", "fine");
        decisions.decideAsCounterparty(bob, batch.get(0).getId(), DecisionKind.REJECT, "ours");
        missingTopics.add(topic("vanished"));

        List<ItemResult> results = batches.approveAll(admin(), batch.get(0).getBatchId(), null);

        assertThat(results).extracting(ItemResult::success).containsExactly(false, false, true);
        assertThat(results.get(0).message()).contains("rejected");
        assertThat(results.get(1).message()).contains("no longer exists");
        assertThat(stateOf(batch.get(0))).isEqualTo(RequestState.PENDING);
        assertThat(stateOf(batch.get(2))).isEqualTo(RequestState.APPROVED);
        assertThat(ownerIdOf("fine")).isEqualTo(payments.getId());
        assertThat(ownerIdOf("blocked")).isEqualTo(billing.getId());
    }

    @Test
    void rejectAllNeedsACommentPerRequestAndRejectsThemAll() {
        List<OwnershipRequest> batch = take(alice, payments, "all", "a", "b");

        List<ItemResult> withoutComment = batches.rejectAll(admin(), batch.get(0).getBatchId(), null);
        List<ItemResult> withComment = batches.rejectAll(admin(), batch.get(0).getBatchId(), "no");

        assertThat(withoutComment).extracting(ItemResult::success).containsExactly(false, false);
        assertThat(withComment).extracting(ItemResult::success).containsExactly(true, true);
        assertThat(batch).extracting(this::stateOf).containsOnly(RequestState.REJECTED);
    }

    @Test
    void partialOutcomesAreValidAndAlreadyTreatedRequestsAreSkipped() {
        List<OwnershipRequest> batch = take(alice, payments, "all", "a", "b");
        decisions.reject(admin(), batch.get(0).getId(), "no to a");

        List<ItemResult> results = batches.approveAll(admin(), batch.get(0).getBatchId(), null);

        assertThat(results).singleElement().satisfies(r -> {
            assertThat(r.topic()).isEqualTo("b");
            assertThat(r.success()).isTrue();
        });
        assertThat(stateOf(batch.get(0))).isEqualTo(RequestState.REJECTED);
        assertThat(stateOf(batch.get(1))).isEqualTo(RequestState.APPROVED);
    }

    @Test
    void theCounterpartyTeamCanStateItsPositionOnTheWholeBatchAndRequestsOfOtherTeamsAreNeitherDecidedNorReported() {
        owns(billing, "a");
        team("Orders");
        Team orders = teamRepository.findByNameIgnoreCaseAndDeletedFalse("Orders").orElseThrow();
        owns(orders, "b");
        List<OwnershipRequest> batch = take(alice, payments, "all", "a", "b");

        List<ItemResult> results = batches.decideAllAsCounterparty(bob, batch.get(0).getBatchId(), DecisionKind.APPROVE, null);

        assertThat(results).extracting(ItemResult::topic).containsExactly("a");
        assertThat(queries.detail(admin(), batch.get(0).getId()).counterpartyDecisions()).hasSize(1);
        assertThat(queries.detail(admin(), batch.get(1).getId()).counterpartyDecisions()).isEmpty();
    }

    @Test
    void anUnknownBatchIsNotFound() {
        assertRefused(() -> batches.approveAll(admin(), "nope", null), HttpStatus.NOT_FOUND, "no batch");
    }

    @Test
    void aBatchWithNoRequestOfTheViewersTeamsIsNotFound() {
        owns(billing, "a");
        Viewer outsider = memberOf("carol", team("Orders"));
        List<OwnershipRequest> batch = take(alice, payments, "all", "a");

        assertRefused(() -> batches.decideAllAsCounterparty(outsider, batch.get(0).getBatchId(), DecisionKind.APPROVE, null),
                HttpStatus.NOT_FOUND, "no batch");
    }
}
