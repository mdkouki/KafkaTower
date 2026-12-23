package com.lynra.kafkatower.ownership.view;

import com.lynra.kafkatower.ownership.domain.OwnershipEventType;

import java.time.Instant;

/** One history event: who asked, who decided, the teams as named at the time, and the request if any. */
public record HistoryEntryView(long id, OwnershipEventType type, String teamName, String previousTeamName,
                               Long requestId, String requesterName, Instant requestedAt, String approverName,
                               Instant decidedAt, String comment) {
}
