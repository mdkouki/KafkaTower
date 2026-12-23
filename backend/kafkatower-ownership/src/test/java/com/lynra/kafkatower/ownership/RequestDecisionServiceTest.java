package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.OwnershipEventType;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.ApprovalResult;
import com.lynra.kafkatower.ownership.view.HistoryEntryView;
import com.lynra.kafkatower.ownership.view.RequestDetail;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RequestDecisionServiceTest extends RequestDbTest {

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

    private RequestView pendingView(long id) {
        return queries.pending(admin(), false).stream().filter(v -> v.id() == id).findFirst().orElseThrow();
    }

    private RequestView archivedView(long id) {
        return queries.detail(admin(), id).request();
    }

    @Test
    void aTakeOnAnUnownedTopicIsApprovedByAnAdminDirectlyAndCreatesTheOwner() {
        OwnershipRequest request = takeOne(alice, payments, "orders");
        clock.advance(Duration.ofHours(3));

        ApprovalResult result = decisions.approve(admin(), request.getId(), "ok");

        assertThat(result.supersededRequestIds()).isEmpty();
        assertThat(ownerIdOf("orders")).isEqualTo(payments.getId());
        assertThat(archivedView(request.getId()).state()).isEqualTo(RequestState.APPROVED);
        HistoryEntryView event = history.historyOf(topic("orders")).get(0);
        assertThat(event.type()).isEqualTo(OwnershipEventType.CREATED);
        assertThat(event.teamName()).isEqualTo("Payments");
        assertThat(event.previousTeamName()).isNull();
        assertThat(event.requestId()).isEqualTo(request.getId());
        assertThat(event.requesterName()).isEqualTo("User alice");
        assertThat(event.requestedAt()).isEqualTo(request.getCreatedAt());
        assertThat(event.approverName()).isEqualTo("Root Admin");
        assertThat(event.decidedAt()).isEqualTo(clock.instant());
        assertThat(event.comment()).isEqualTo("ok");
    }

    @Test
    void approvingATransferChangesTheOwnerAndWritesAChangedEventWithBothTeamNames() {
        owns(billing, "orders");
        OwnershipRequest request = takeOne(alice, payments, "orders");

        decisions.approve(admin(), request.getId(), null);

        assertThat(ownerIdOf("orders")).isEqualTo(payments.getId());
        assertThat(history.historyOf(topic("orders"))).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo(OwnershipEventType.CHANGED);
            assertThat(e.teamName()).isEqualTo("Payments");
            assertThat(e.previousTeamName()).isEqualTo("Billing");
        });
    }

    @Test
    void anApprovedHandoverGivesTheTopicToTheReceivingTeam() {
        owns(payments, "orders");
        OwnershipRequest request = handover(alice, payments, billing, "moving", "orders").get(0);

        decisions.approve(admin(), request.getId(), null);

        assertThat(ownerIdOf("orders")).isEqualTo(billing.getId());
    }

    @Test
    void onlyAdminsCanApproveOrReject() {
        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertRefused(() -> decisions.approve(alice, request.getId(), null), HttpStatus.FORBIDDEN, "Only admins");
        assertRefused(() -> decisions.reject(alice, request.getId(), "no"), HttpStatus.FORBIDDEN, "Only admins");
    }

    @Test
    void anAdminRejectNeedsACommentAndIsFinal() {
        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertRefused(() -> decisions.reject(admin(), request.getId(), " "), HttpStatus.UNPROCESSABLE_ENTITY, "comment is required");
        decisions.reject(admin(), request.getId(), "not now");

        assertThat(archivedView(request.getId()).state()).isEqualTo(RequestState.REJECTED);
        assertThat(archivedView(request.getId()).outcome().comment()).isEqualTo("not now");
        assertRefused(() -> decisions.approve(admin(), request.getId(), null), HttpStatus.CONFLICT, "already treated");
        assertRefused(() -> decisions.reject(admin(), request.getId(), "again"), HttpStatus.CONFLICT, "already treated");
        assertRefused(() -> decisions.withdraw(alice, request.getId(), null), HttpStatus.CONFLICT, "already treated");
    }

    @Test
    void withdrawalIsForTheRequesterAndAdminsOnly() {
        Viewer carol = memberOf("carol", payments);
        OwnershipRequest first = takeOne(alice, payments, "orders");
        OwnershipRequest second = takeOne(alice, payments, "invoices");

        assertRefused(() -> decisions.withdraw(carol, first.getId(), null), HttpStatus.FORBIDDEN, "requester or an admin");
        assertRefused(() -> decisions.withdraw(bob, first.getId(), null), HttpStatus.FORBIDDEN, "requester or an admin");
        decisions.withdraw(alice, first.getId(), "changed our mind");
        decisions.withdraw(admin(), second.getId(), null);

        assertThat(archivedView(first.getId()).state()).isEqualTo(RequestState.WITHDRAWN);
        assertThat(archivedView(second.getId()).state()).isEqualTo(RequestState.WITHDRAWN);
    }

    @Test
    void anyMemberOfTheCounterpartyTeamCanApproveOrRejectAndTheRecordShowsTeamAndPerson() {
        owns(billing, "orders");
        Viewer dave = memberOf("dave", billing);
        OwnershipRequest request = takeOne(alice, payments, "orders");

        decisions.decideAsCounterparty(dave, request.getId(), DecisionKind.APPROVE, null);

        RequestDetail detail = queries.detail(admin(), request.getId());
        assertThat(detail.counterpartyDecisions()).singleElement().satisfies(p -> {
            assertThat(p.decision()).isEqualTo(DecisionKind.APPROVE);
            assertThat(p.userName()).isEqualTo("User dave");
            assertThat(p.teamName()).isEqualTo("Billing");
            assertThat(p.decidedAt()).isEqualTo(clock.instant());
        });
        assertThat(archivedView(request.getId()).state()).isEqualTo(RequestState.PENDING);
    }

    @Test
    void nobodyOutsideTheCounterpartyTeamCanDecideForIt() {
        owns(billing, "orders");
        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertRefused(() -> decisions.decideAsCounterparty(alice, request.getId(), DecisionKind.APPROVE, null),
                HttpStatus.FORBIDDEN, "member of the counterparty team");
        assertRefused(() -> decisions.decideAsCounterparty(admin(), request.getId(), DecisionKind.APPROVE, null),
                HttpStatus.FORBIDDEN, "member of the counterparty team");
    }

    @Test
    void aRequestWithoutCounterpartyTakesNoCounterpartyDecision() {
        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertRefused(() -> decisions.decideAsCounterparty(bob, request.getId(), DecisionKind.APPROVE, null),
                HttpStatus.UNPROCESSABLE_ENTITY, "no counterparty");
    }

    @Test
    void aUserInBothTeamsIsNotRestrictedAndTheDecisionIsRecordedForTheCounterpartyTeam() {
        owns(billing, "orders");
        Viewer both = memberOf("both", payments, billing);
        OwnershipRequest request = takeOne(both, payments, "orders");

        decisions.decideAsCounterparty(both, request.getId(), DecisionKind.APPROVE, "fine by us");

        assertThat(queries.detail(admin(), request.getId()).counterpartyDecisions())
                .singleElement().extracting("teamName").isEqualTo("Billing");
    }

    @Test
    void aCounterpartyRejectionNeedsACommentBlocksApprovalAndCanBeChangedToApproval() {
        owns(billing, "orders");
        OwnershipRequest request = takeOne(alice, payments, "orders");

        assertRefused(() -> decisions.decideAsCounterparty(bob, request.getId(), DecisionKind.REJECT, null),
                HttpStatus.UNPROCESSABLE_ENTITY, "comment is required");
        decisions.decideAsCounterparty(bob, request.getId(), DecisionKind.REJECT, "we still use it");

        assertRefused(() -> decisions.approve(admin(), request.getId(), null), HttpStatus.CONFLICT, "rejected");
        assertThat(pendingView(request.getId()).counterpartyPosition().decision()).isEqualTo(DecisionKind.REJECT);

        clock.advance(Duration.ofMinutes(5));
        decisions.decideAsCounterparty(bob, request.getId(), DecisionKind.APPROVE, null);
        decisions.approve(admin(), request.getId(), null);

        assertThat(ownerIdOf("orders")).isEqualTo(payments.getId());
        assertThat(queries.detail(admin(), request.getId()).counterpartyDecisions())
                .extracting("decision").containsExactly(DecisionKind.REJECT, DecisionKind.APPROVE);
    }

    @Test
    void anAdminCanStillRejectWhileTheCounterpartyRejected() {
        owns(billing, "orders");
        OwnershipRequest request = takeOne(alice, payments, "orders");
        decisions.decideAsCounterparty(bob, request.getId(), DecisionKind.REJECT, "no");

        decisions.reject(admin(), request.getId(), "agreed");

        assertThat(archivedView(request.getId()).state()).isEqualTo(RequestState.REJECTED);
    }

    @Test
    void aCounterpartyApprovalNeverApprovesByItself() {
        owns(billing, "orders");
        OwnershipRequest request = takeOne(alice, payments, "orders");

        decisions.decideAsCounterparty(bob, request.getId(), DecisionKind.APPROVE, null);

        assertThat(ownerIdOf("orders")).isEqualTo(billing.getId());
        assertThat(pendingView(request.getId()).state()).isEqualTo(RequestState.PENDING);
    }

    @Test
    void competingRequestsAreFlaggedAndApprovingOneSupersedesTheOthersLinkedToTheWinner() {
        Team orders = team("Orders");
        Viewer carol = memberOf("carol", orders);
        OwnershipRequest first = takeOne(alice, payments, "topic-x");
        OwnershipRequest second = takeOne(carol, orders, "topic-x");
        OwnershipRequest unrelated = takeOne(alice, payments, "topic-y");

        assertThat(pendingView(first.getId()).competing()).isTrue();
        assertThat(pendingView(unrelated.getId()).competing()).isFalse();
        assertThat(queries.competitorsOf(admin(), first.getId())).extracting(RequestView::id).containsExactly(second.getId());

        ApprovalResult result = decisions.approve(admin(), first.getId(), null);

        assertThat(result.supersededRequestIds()).containsExactly(second.getId());
        RequestView superseded = archivedView(second.getId());
        assertThat(superseded.state()).isEqualTo(RequestState.SUPERSEDED);
        assertThat(superseded.outcome().supersededByRequestId()).isEqualTo(first.getId());
        assertThat(queries.detail(admin(), first.getId()).supersededRequests()).extracting("id").containsExactly(second.getId());
        assertThat(pendingView(unrelated.getId()).state()).isEqualTo(RequestState.PENDING);
    }

    @Test
    void theSupersededTeamCanFileANewRequestWhoseCounterpartyIsTheNewOwner() {
        Team orders = team("Orders");
        Viewer carol = memberOf("carol", orders);
        OwnershipRequest first = takeOne(alice, payments, "topic-x");
        takeOne(carol, orders, "topic-x");
        decisions.approve(admin(), first.getId(), null);

        OwnershipRequest again = takeOne(carol, orders, "topic-x");

        assertThat(again.getCounterpartyTeamId()).isEqualTo(payments.getId());
    }

    @Test
    void counterpartyDecisionsOfASupersededRequestAreNotCarriedOver() {
        owns(billing, "topic-x");
        OwnershipRequest first = takeOne(alice, payments, "topic-x");
        decisions.decideAsCounterparty(bob, first.getId(), DecisionKind.APPROVE, null);
        Team orders = team("Orders");
        OwnershipRequest second = takeOne(memberOf("carol", orders), orders, "topic-x");

        decisions.approve(admin(), second.getId(), null);

        assertThat(archivedView(first.getId()).state()).isEqualTo(RequestState.SUPERSEDED);
        assertThat(ownerIdOf("topic-x")).isEqualTo(orders.getId());
    }

    @Test
    void aPendingRequestOnAVanishedTopicCannotBeApprovedButCanBeRejectedOrWithdrawn() {
        OwnershipRequest toApprove = takeOne(alice, payments, "gone-1");
        OwnershipRequest toReject = takeOne(alice, payments, "gone-2");
        OwnershipRequest toWithdraw = takeOne(alice, payments, "gone-3");
        missingTopics.addAll(List.of(topic("gone-1"), topic("gone-2"), topic("gone-3")));

        assertRefused(() -> decisions.approve(admin(), toApprove.getId(), null), HttpStatus.CONFLICT, "no longer exists");
        assertThat(pendingView(toApprove.getId()).topicExists()).isFalse();
        decisions.reject(admin(), toReject.getId(), "topic is gone");
        decisions.withdraw(alice, toWithdraw.getId(), null);

        assertThat(archivedView(toReject.getId()).state()).isEqualTo(RequestState.REJECTED);
        assertThat(archivedView(toWithdraw.getId()).state()).isEqualTo(RequestState.WITHDRAWN);
        assertThat(ownerIdOf("gone-1")).isNull();
    }

    @Test
    void aRequestWhoseOwnerChangedBehindItsBackCannotBeApproved() {
        OwnershipRequest request = takeOne(alice, payments, "orders");
        owns(billing, "orders");

        assertRefused(() -> decisions.approve(admin(), request.getId(), null), HttpStatus.CONFLICT, "changed since");
    }

    @Test
    void anUnknownRequestIsNotFound() {
        assertRefused(() -> decisions.approve(admin(), 4242, null), HttpStatus.NOT_FOUND, "no request");
    }

    @Test
    void aRenamedTeamKeepsItsOldNameInRequestsAndHistory() {
        OwnershipRequest request = takeOne(alice, payments, "orders");
        decisions.approve(admin(), request.getId(), null);

        teamService.rename(payments.getId(), "Payments Platform");

        assertThat(archivedView(request.getId()).initiator().name()).isEqualTo("Payments");
        assertThat(history.historyOf(topic("orders")).get(0).teamName()).isEqualTo("Payments");
        assertThat(lookup.ownerOf(topic("orders"))).get().extracting(o -> o.owner().name()).isEqualTo("Payments Platform");
    }
}
