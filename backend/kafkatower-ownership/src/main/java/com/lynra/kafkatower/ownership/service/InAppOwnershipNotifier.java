package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecision;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecisionRepository;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.view.RequestCounters;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Counters and badges shown in the Requests tab. */
@Component
@ConditionalOnTopicOwnershipEnabled
@Transactional(readOnly = true)
public class InAppOwnershipNotifier implements OwnershipNotifier {

    private final OwnershipRequestRepository requests;
    private final CounterpartyDecisionRepository decisions;

    public InAppOwnershipNotifier(OwnershipRequestRepository requests, CounterpartyDecisionRepository decisions) {
        this.requests = requests;
        this.decisions = decisions;
    }

    @Override
    public RequestCounters countersFor(Viewer viewer) {
        long needsAdmin = viewer.admin() ? requests.countPending() : 0;
        return new RequestCounters(needsAdmin, waitingForTeamsOf(viewer));
    }

    private long waitingForTeamsOf(Viewer viewer) {
        if (viewer.teamIds().isEmpty()) {
            return 0;
        }
        List<OwnershipRequest> asCounterparty = requests.findPendingInvolving(viewer.teamIds()).stream()
                .filter(request -> viewer.isMemberOf(request.getCounterpartyTeamId())).toList();
        Set<Long> alreadyDecided = decisions.findByRequestIdInOrderByIdAsc(
                        asCounterparty.stream().map(OwnershipRequest::getId).toList()).stream()
                .map(CounterpartyDecision::getRequestId).collect(Collectors.toSet());
        return asCounterparty.stream().filter(request -> !alreadyDecided.contains(request.getId())).count();
    }
}
