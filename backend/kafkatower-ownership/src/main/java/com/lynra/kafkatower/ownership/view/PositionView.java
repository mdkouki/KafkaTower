package com.lynra.kafkatower.ownership.view;

import com.lynra.kafkatower.ownership.domain.DecisionKind;

import java.time.Instant;

/** One counterparty decision: who took it, for which team, and when. */
public record PositionView(DecisionKind decision, String comment, String userId, String userName,
                           String teamName, Instant decidedAt) {
}
