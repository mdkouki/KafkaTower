package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.domain.RequestOutcomeRepository;
import com.lynra.kafkatower.ownership.domain.RequestState;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/** Closes the pending requests of a topic whose ownership has just been settled another way. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class RequestSupersession {

    private final OwnershipRequestRepository requests;
    private final RequestOutcomeRepository outcomes;
    private final Clock clock;

    public RequestSupersession(OwnershipRequestRepository requests, RequestOutcomeRepository outcomes, Clock clock) {
        this.requests = requests;
        this.outcomes = outcomes;
        this.clock = clock;
    }

    /**
     * @param winnerRequestId the approved request they are linked to, or null when an admin changed the owner directly
     * @return the requests that were closed
     */
    @Transactional
    public List<OwnershipRequest> supersedePendingOn(TopicKey topic, Long winnerRequestId, Viewer actor, String comment) {
        List<OwnershipRequest> losers = requests.findPendingOnTopic(topic.cluster(), topic.topic()).stream()
                .filter(pendingRequest -> !pendingRequest.getId().equals(winnerRequestId)).toList();
        losers.forEach(loser -> outcomes.save(new RequestOutcome(loser, RequestState.SUPERSEDED, actor.id(),
                actor.displayName(), comment, winnerRequestId, clock.instant())));
        return losers;
    }
}
