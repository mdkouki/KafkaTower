package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.view.OwnerView;
import com.lynra.kafkatower.ownership.view.RequestCounters;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RequestQueryServiceTest extends RequestDbTest {

    private Team payments;
    private Team billing;
    private Team orders;
    private Viewer alice;
    private Viewer bob;
    private Viewer carol;

    @BeforeEach
    void teamsAndMembers() {
        payments = team("Payments");
        billing = team("Billing");
        orders = team("Orders");
        alice = memberOf("alice", payments);
        bob = memberOf("bob", billing);
        carol = memberOf("carol", orders);
    }

    @Test
    void aUserSeesPendingRequestsOnlyWhereTheirTeamIsInitiatorOrCounterparty() {
        owns(billing, "t1");
        OwnershipRequest forAlice = takeOne(alice, payments, "t1");
        OwnershipRequest unrelated = takeOne(carol, orders, "t2");

        assertThat(queries.pending(alice, false)).extracting(RequestView::id).containsExactly(forAlice.getId());
        assertThat(queries.pending(bob, false)).extracting(RequestView::id).containsExactly(forAlice.getId());
        assertThat(queries.pending(carol, false)).extracting(RequestView::id).containsExactly(unrelated.getId());
        assertThat(queries.pending(admin(), false)).extracting(RequestView::id)
                .containsExactly(forAlice.getId(), unrelated.getId());
    }

    @Test
    void aUserSeesThatCompetingRequestsExistButNotTheirDetails() {
        OwnershipRequest mine = takeOne(alice, payments, "t1");
        OwnershipRequest theirs = takeOne(carol, orders, "t1");

        RequestView seen = queries.pending(alice, false).get(0);

        assertThat(seen.competing()).isTrue();
        assertThat(queries.pending(alice, false)).extracting(RequestView::id).doesNotContain(theirs.getId());
        assertRefused(() -> queries.detail(alice, theirs.getId()), HttpStatus.NOT_FOUND, "no request");
        assertThat(mine.getId()).isNotEqualTo(theirs.getId());
    }

    @Test
    void membersOfOtherTeamsAreHiddenFromUsersButShownToAdminsAndOwnTeams() {
        owns(billing, "t1");
        takeOne(alice, payments, "t1");

        RequestView forAlice = queries.pending(alice, false).get(0);
        RequestView forAdmin = queries.pending(admin(), false).get(0);

        assertThat(forAlice.initiatorMembers()).containsExactly("User alice");
        assertThat(forAlice.counterpartyMembers()).isEmpty();
        assertThat(forAdmin.initiatorMembers()).containsExactly("User alice");
        assertThat(forAdmin.counterpartyMembers()).containsExactly("User bob");
        assertThat(forAlice.reason()).isEqualTo("we need it");
        assertThat(forAlice.requesterName()).isEqualTo("User alice");
    }

    @Test
    void requestsOlderThanTheThresholdAreFlaggedAndTheOldestComeFirst() {
        OwnershipRequest old = takeOne(alice, payments, "old");
        clock.advance(Duration.ofDays(OwnershipLimits.DEFAULT_AGING_THRESHOLD_DAYS).plusHours(1));
        OwnershipRequest fresh = takeOne(alice, payments, "fresh");
        clock.advance(Duration.ofDays(1));

        List<RequestView> views = queries.pending(admin(), false);

        assertThat(views).extracting(RequestView::id).containsExactly(old.getId(), fresh.getId());
        assertThat(views.get(0).aged()).isTrue();
        assertThat(views.get(0).ageDays()).isEqualTo(15);
        assertThat(views.get(1).aged()).isFalse();
        assertThat(views.get(1).ageDays()).isEqualTo(1);
    }

    @Test
    void theCountersCountWhatAdminsAndTeamMembersWaitFor() {
        owns(billing, "t1");
        owns(billing, "t2");
        takeOne(alice, payments, "t1");
        OwnershipRequest second = takeOne(alice, payments, "t2");
        takeOne(carol, orders, "free");

        assertThat(queries.counters(admin())).isEqualTo(new RequestCounters(3, 0));
        assertThat(queries.counters(bob)).isEqualTo(new RequestCounters(0, 2));
        assertThat(queries.counters(alice)).isEqualTo(new RequestCounters(0, 0));

        decisions.decideAsCounterparty(bob, second.getId(), DecisionKind.APPROVE, null);

        assertThat(queries.counters(bob)).isEqualTo(new RequestCounters(0, 1));
        decisions.reject(admin(), second.getId(), "no");
        assertThat(queries.counters(admin()).pendingNeedsAdmin()).isEqualTo(2);
    }

    @Test
    void theWaitingForMeFilterKeepsWhatAwaitsTheViewersTeamOldestFirst() {
        owns(billing, "t1");
        owns(billing, "t2");
        OwnershipRequest first = takeOne(alice, payments, "t1");
        clock.advance(Duration.ofDays(2));
        OwnershipRequest second = takeOne(alice, payments, "t2");
        takeOne(bob, billing, "mine");
        decisions.decideAsCounterparty(bob, first.getId(), DecisionKind.APPROVE, null);
        clock.advance(Duration.ofDays(1));

        assertThat(queries.pending(bob, true)).extracting(RequestView::id).containsExactly(second.getId());
        assertThat(queries.pending(alice, true)).isEmpty();
        assertThat(queries.pending(admin(), true)).hasSize(3);
        assertThat(queries.pending(admin(), true).get(0).id()).isEqualTo(first.getId());
    }

    @Test
    void aUserWithoutTeamsSeesNothing() {
        takeOne(alice, payments, "t1");
        Viewer loner = memberOf("loner");

        assertThat(queries.pending(loner, false)).isEmpty();
        assertThat(queries.counters(loner)).isEqualTo(new RequestCounters(0, 0));
    }

    @Test
    void ownersAreVisibleToAllAndFilterableByTeamAndMyTeams() {
        owns(payments, "a");
        owns(billing, "b");
        owns(payments, "c");

        assertThat(queries.owners(carol, CLUSTER, null, false)).extracting(OwnerView::topic).containsExactly("a", "b", "c");
        assertThat(queries.owners(carol, CLUSTER, billing.getId(), false)).extracting(OwnerView::topic).containsExactly("b");
        assertThat(queries.owners(alice, CLUSTER, null, true)).extracting(OwnerView::topic).containsExactly("a", "c");
        assertThat(queries.owners(carol, CLUSTER, null, true)).isEmpty();
        assertThat(queries.ownerOf(topic("b"))).get().extracting(OwnerView::teamName).isEqualTo("Billing");
        assertThat(queries.ownerOf(topic("nobody"))).isEmpty();
    }

    @Test
    void batchSiblingsAreListedInTheDetailOnlyWhenTheViewerMaySeeThem() {
        owns(billing, "b1");
        owns(orders, "o1");
        List<OwnershipRequest> batch = take(alice, payments, "bulk", "b1", "o1");

        assertThat(queries.detail(alice, batch.get(0).getId()).batchSiblings()).extracting("topic").containsExactly("prod/o1");
        assertThat(queries.detail(bob, batch.get(0).getId()).batchSiblings()).isEmpty();
        assertThat(queries.detail(admin(), batch.get(0).getId()).batchSiblings()).hasSize(1);
    }
}
