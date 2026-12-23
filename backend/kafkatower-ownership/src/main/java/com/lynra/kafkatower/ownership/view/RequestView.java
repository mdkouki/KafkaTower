package com.lynra.kafkatower.ownership.view;

import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.RequestType;

import java.time.Instant;
import java.util.List;

/**
 * A request as one viewer may see it. The member lists are filled only for teams the viewer belongs to
 * (and for admins); {@code topicExists} is only checked (live) for pending requests and is null when unknown; {@code competing} says that other requests are pending on the topic, not which.
 */
public record RequestView(long id, String batchId, RequestType type, RequestState state, String cluster,
                          String topic, Boolean topicExists, TeamSnapshot initiator, List<String> initiatorMembers,
                          TeamSnapshot counterparty, List<String> counterpartyMembers, TeamSnapshot ownerAtRequest,
                          String requesterId, String requesterName, String reason, Instant createdAt,
                          long ageDays, boolean aged, PositionView counterpartyPosition, boolean competing,
                          boolean waitingForMe, OutcomeView outcome) {

    public RequestView withTopicExists(Boolean exists) {
        return new RequestView(id, batchId, type, state, cluster, topic, exists, initiator, initiatorMembers,
                counterparty, counterpartyMembers, ownerAtRequest, requesterId, requesterName, reason, createdAt,
                ageDays, aged, counterpartyPosition, competing, waitingForMe, outcome);
    }
}
