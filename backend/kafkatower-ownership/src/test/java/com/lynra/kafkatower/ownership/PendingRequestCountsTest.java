package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.PendingOnTopic;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.InAppOwnershipNotifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PendingRequestCountsTest extends RequestDbTest {

    @Autowired
    private OwnershipRequestRepository requestRepository;
    @Autowired
    private InAppOwnershipNotifier notifier;

    @Test
    void pendingRequestsAreCountedPerTopicOnlyForTheAskedTopics() {
        Team payments = team("Payments");
        Team billing = team("Billing");
        Viewer alice = memberOf("alice", payments);
        Viewer bob = memberOf("bob", billing);
        takeOne(alice, payments, "orders");
        takeOne(bob, billing, "orders");
        takeOne(alice, payments, "invoices");
        takeOne(alice, payments, "unasked");

        List<PendingOnTopic> counts = requestRepository.countPendingOnTopics(List.of("orders", "invoices"));

        assertThat(counts).containsExactlyInAnyOrder(new PendingOnTopic(CLUSTER, "orders", 2),
                new PendingOnTopic(CLUSTER, "invoices", 1));
    }

    @Test
    void decidedRequestsAreNotCountedAsPending() {
        Team payments = team("Payments");
        Viewer alice = memberOf("alice", payments);
        long withdrawn = takeOne(alice, payments, "orders").getId();
        takeOne(alice, payments, "invoices");
        decisions.withdraw(alice, withdrawn, null);

        assertThat(requestRepository.countPending()).isEqualTo(1);
        assertThat(requestRepository.countPendingOnTopics(List.of("orders"))).isEmpty();
    }

    @Test
    void theAdminBadgeCountsAllPendingRequests() {
        Team payments = team("Payments");
        Viewer alice = memberOf("alice", payments);
        take(alice, payments, "reason", "a", "b", "c");

        assertThat(notifier.countersFor(admin()).pendingNeedsAdmin()).isEqualTo(3);
    }
}
