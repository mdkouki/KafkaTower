package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.domain.RequestType;

/**
 * @param teamId          the initiating team: the one asking to take the topics, or the owner handing them over
 * @param receivingTeamId the team receiving the topics; only for a handover
 */
public record CreateRequestCommand(RequestType type, long teamId, Long receivingTeamId, TopicSelection selection,
                                   String reason) {
}
