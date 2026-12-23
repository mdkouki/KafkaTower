package com.lynra.kafkatower.ownership.view;

import com.lynra.kafkatower.ownership.domain.RequestState;

import java.time.Instant;

public record OutcomeView(RequestState state, String actorName, String comment, Instant decidedAt,
                          Long supersededByRequestId) {
}
