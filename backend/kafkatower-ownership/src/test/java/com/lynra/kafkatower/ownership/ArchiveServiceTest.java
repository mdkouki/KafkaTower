package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.ArchiveFilter;
import com.lynra.kafkatower.ownership.service.ArchiveService;
import com.lynra.kafkatower.ownership.view.ArchivePage;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArchiveServiceTest extends RequestDbTest {

    @Autowired
    private ArchiveService archive;

    private Team payments;
    private Team billing;
    private Team orders;
    private Viewer alice;
    private Viewer bob;
    private Viewer carol;
    private OwnershipRequest approvedTake;
    private OwnershipRequest rejectedTake;
    private OwnershipRequest withdrawnHandover;
    private OwnershipRequest superseded;
    private OwnershipRequest stillPending;

    /**
     * Day 0: payments take "orders-main" (unowned) is approved on day 2; carol (orders) files a competing
     * request for it that is superseded. Day 5: billing's take of "billing-events" (owned by payments) is rejected.
     * Day 9: payments' handover of "pay-events" to billing is withdrawn.
     */
    @BeforeEach
    void history() {
        payments = team("Payments");
        billing = team("Billing");
        orders = team("Orders");
        alice = memberOf("alice", payments);
        bob = memberOf("bob", billing);
        carol = memberOf("carol", orders);
        approvedTake = takeOne(alice, payments, "orders-main");
        superseded = take(carol, orders, "competing", "orders-main").get(0);
        clock.advance(Duration.ofDays(2));
        decisions.approve(admin(), approvedTake.getId(), "go");
        owns(payments, "billing-events");
        clock.advance(Duration.ofDays(3));
        rejectedTake = takeOne(bob, billing, "billing-events");
        decisions.decideAsCounterparty(alice, rejectedTake.getId(), DecisionKind.REJECT, "ours");
        clock.advance(Duration.ofDays(1));
        decisions.reject(admin(), rejectedTake.getId(), "counterparty objects");
        owns(payments, "pay-events");
        clock.advance(Duration.ofDays(3));
        withdrawnHandover = handover(alice, payments, billing, "moving", "pay-events").get(0);
        clock.advance(Duration.ofDays(1));
        decisions.withdraw(alice, withdrawnHandover.getId(), "oops");
        stillPending = takeOne(alice, payments, "pending-topic");
    }

    private List<Long> ids(ArchiveFilter filter) {
        return archive.search(admin(), filter, 0, 50).items().stream().map(RequestView::id).toList();
    }

    private static ArchiveFilter with(java.util.function.UnaryOperator<Builder> change) {
        return change.apply(new Builder()).build();
    }

    @Test
    void theArchiveListsOnlyTreatedRequestsNewestDecisionFirst() {
        assertThat(ids(ArchiveFilter.none())).containsExactly(withdrawnHandover.getId(), rejectedTake.getId(),
                superseded.getId(), approvedTake.getId())
                .doesNotContain(stillPending.getId());
    }

    @Test
    void theTopicFilterIsACaseInsensitiveSubstring() {
        assertThat(ids(with(b -> b.topic("EVENTS")))).containsExactly(withdrawnHandover.getId(), rejectedTake.getId());
        assertThat(ids(with(b -> b.topic("orders-m")))).containsExactlyInAnyOrder(superseded.getId(), approvedTake.getId());
        assertThat(ids(with(b -> b.topic("100%")))).isEmpty();
    }

    @Test
    void theClusterAndRequesterFiltersWork() {
        assertThat(ids(with(b -> b.cluster("prod")))).hasSize(4);
        assertThat(ids(with(b -> b.cluster("other")))).isEmpty();
        assertThat(ids(with(b -> b.requester("bob")))).containsExactly(rejectedTake.getId());
        assertThat(ids(with(b -> b.requester("USER ALICE")))).containsExactly(withdrawnHandover.getId(), approvedTake.getId());
    }

    @Test
    void theRequestingTeamFilterSelectsOneTeam() {
        assertThat(ids(with(b -> b.requestingTeam(orders.getId())))).containsExactly(superseded.getId());
    }

    @Test
    void aSoftDeletedRequestingTeamStillResolvesInTheArchive() {
        Team oneShot = team("OneShot");
        Viewer dan = memberOf("dan", oneShot);
        OwnershipRequest request = takeOne(dan, oneShot, "one-shot-topic");
        decisions.reject(admin(), request.getId(), "no");
        teamService.delete(oneShot.getId());

        assertThat(ids(with(b -> b.requestingTeam(oneShot.getId())))).containsExactly(request.getId());
        assertThat(archive.search(admin(), ArchiveFilter.none(), 0, 1).items().get(0).initiator().name()).isEqualTo("OneShot");
    }

    @Test
    void theOwningTeamAtRequestTimeFilterIncludingNone() {
        assertThat(ids(with(b -> b.owningTeam(payments.getId())))).containsExactly(withdrawnHandover.getId(), rejectedTake.getId());
        assertThat(ids(with(Builder::noOwningTeam))).containsExactlyInAnyOrder(superseded.getId(), approvedTake.getId());
    }

    @Test
    void theOutcomeAndTypeFilters() {
        assertThat(ids(with(b -> b.outcome(RequestState.APPROVED)))).containsExactly(approvedTake.getId());
        assertThat(ids(with(b -> b.outcome(RequestState.SUPERSEDED)))).containsExactly(superseded.getId());
        assertThat(ids(with(b -> b.outcome(RequestState.WITHDRAWN)))).containsExactly(withdrawnHandover.getId());
        assertThat(ids(with(b -> b.outcome(RequestState.PENDING)))).hasSize(4);
        assertThat(ids(with(b -> b.type(RequestType.HANDOVER)))).containsExactly(withdrawnHandover.getId());
        assertThat(ids(with(b -> b.type(RequestType.TAKE)))).hasSize(3);
    }

    @Test
    void theDateRangeFiltersOnTheDecisionDateByDefaultAndOnTheRequestDateWhenToggled() {
        Instant day0 = Instant.parse("2026-03-01T00:00:00Z");
        ArchiveFilter decidedDay2To6 = with(b -> b.range(day0.plus(Duration.ofDays(2)), day0.plus(Duration.ofDays(7))));
        ArchiveFilter requestedDay0To1 = with(b -> b.range(day0, day0.plus(Duration.ofDays(1))).byRequestDate());

        assertThat(ids(decidedDay2To6)).containsExactlyInAnyOrder(approvedTake.getId(), superseded.getId(), rejectedTake.getId());
        assertThat(ids(requestedDay0To1)).containsExactlyInAnyOrder(approvedTake.getId(), superseded.getId());
    }

    @Test
    void filtersCombine() {
        assertThat(ids(with(b -> b.topic("events").outcome(RequestState.REJECTED).requestingTeam(billing.getId()))))
                .containsExactly(rejectedTake.getId());
        assertThat(ids(with(b -> b.topic("events").outcome(RequestState.APPROVED)))).isEmpty();
    }

    @Test
    void resultsArePaginatedAndTheTotalIsReported() {
        ArchivePage first = archive.search(admin(), ArchiveFilter.none(), 0, 3);
        ArchivePage second = archive.search(admin(), ArchiveFilter.none(), 1, 3);

        assertThat(first.total()).isEqualTo(4);
        assertThat(first.items()).extracting(RequestView::id).containsExactly(
                withdrawnHandover.getId(), rejectedTake.getId(), superseded.getId());
        assertThat(second.items()).extracting(RequestView::id).containsExactly(approvedTake.getId());
        assertThat(second.page()).isEqualTo(1);
    }

    @Test
    void anUnreasonablePageSizeIsClamped() {
        assertThat(archive.search(admin(), ArchiveFilter.none(), -3, 100_000).size()).isEqualTo(OwnershipLimits.MAX_PAGE_SIZE);
        assertThat(archive.search(admin(), ArchiveFilter.none(), 0, 0).size()).isEqualTo(1);
    }

    @Test
    void aUserSeesOnlyArchivedRequestsOfTheirOwnTeamsWithTheSameFilters() {
        assertThat(archive.search(alice, ArchiveFilter.none(), 0, 50).items()).extracting(RequestView::id)
                .containsExactly(withdrawnHandover.getId(), rejectedTake.getId(), approvedTake.getId());
        assertThat(archive.search(carol, ArchiveFilter.none(), 0, 50).items()).extracting(RequestView::id)
                .containsExactly(superseded.getId());
        assertThat(archive.search(alice, with(b -> b.outcome(RequestState.REJECTED)), 0, 50).items())
                .extracting(RequestView::id).containsExactly(rejectedTake.getId());
        assertThat(archive.search(memberOf("loner"), ArchiveFilter.none(), 0, 50).total()).isZero();
    }

    @Test
    void theDetailShowsDecisionsTheAdminOutcomeAndTheSupersedingRequest() {
        var detail = queries.detail(admin(), rejectedTake.getId());
        var supersededDetail = queries.detail(admin(), superseded.getId());

        assertThat(detail.counterpartyDecisions()).singleElement().satisfies(p -> {
            assertThat(p.userName()).isEqualTo("User alice");
            assertThat(p.teamName()).isEqualTo("Payments");
            assertThat(p.comment()).isEqualTo("ours");
        });
        assertThat(detail.request().outcome().actorName()).isEqualTo("Root Admin");
        assertThat(detail.request().outcome().comment()).isEqualTo("counterparty objects");
        assertThat(detail.request().topicExists()).isNull();
        assertThat(supersededDetail.request().outcome().supersededByRequestId()).isEqualTo(approvedTake.getId());
    }

    @Test
    void theCsvExportAppliesTheSameFiltersAndQuotesCells() {
        String csv = archive.exportCsv(admin(), with(b -> b.topic("events").outcome(RequestState.REJECTED)));

        String[] lines = csv.split("\r\n");
        assertThat(lines).hasSize(2);
        assertThat(lines[0]).startsWith("id,batchId,type,outcome,cluster,topic");
        assertThat(lines[1]).contains("billing-events").contains("REJECTED").contains("counterparty objects");
        assertThat(archive.exportCsv(admin(), ArchiveFilter.none()).split("\r\n")).hasSize(5);
    }

    @Test
    void theCsvExportIsScopedLikeTheArchiveForUsers() {
        assertThat(archive.exportCsv(carol, ArchiveFilter.none()).split("\r\n")).hasSize(2);
    }

    @Test
    void theCsvExportStopsAtTheConfiguredMaximumNumberOfRows() {
        ArchiveService limited = new ArchiveService(archiveQueries, assembler, new OwnershipSettings(2, 14));

        assertThat(limited.exportCsv(admin(), ArchiveFilter.none()).split("\r\n")).hasSize(3);
    }

    @Autowired
    private com.lynra.kafkatower.ownership.service.ArchiveQueries archiveQueries;
    @Autowired
    private com.lynra.kafkatower.ownership.service.RequestViewAssembler assembler;

    /** Reads better than the ten-argument filter constructor. */
    private static final class Builder {
        private String topic;
        private String cluster;
        private String requester;
        private Long requestingTeamId;
        private Long owningTeamId;
        private boolean noOwningTeam;
        private RequestState outcome;
        private RequestType type;
        private Instant from;
        private Instant until;
        private boolean byRequestDate;

        Builder topic(String v) { topic = v; return this; }
        Builder cluster(String v) { cluster = v; return this; }
        Builder requester(String v) { requester = v; return this; }
        Builder requestingTeam(long v) { requestingTeamId = v; return this; }
        Builder owningTeam(long v) { owningTeamId = v; return this; }
        Builder noOwningTeam() { noOwningTeam = true; return this; }
        Builder outcome(RequestState v) { outcome = v; return this; }
        Builder type(RequestType v) { type = v; return this; }
        Builder range(Instant f, Instant u) { from = f; until = u; return this; }
        Builder byRequestDate() { byRequestDate = true; return this; }

        ArchiveFilter build() {
            return new ArchiveFilter(topic, cluster, requester, requestingTeamId, owningTeamId, noOwningTeam, outcome,
                    type, from, until, byRequestDate);
        }
    }
}
