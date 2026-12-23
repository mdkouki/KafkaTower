package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.RequestType;

import java.time.Instant;

/**
 * The combinable archive filters; null means "not filtered". The time range is on the decision date,
 * or on the request date when {@code byRequestDate} is set; {@code from} is inclusive, {@code until} exclusive.
 */
public record ArchiveFilter(String topic, String cluster, String requester, Long requestingTeamId, Long owningTeamId,
                            boolean noOwningTeam, RequestState outcome, RequestType type, Instant from, Instant until,
                            boolean byRequestDate) {

    public static ArchiveFilter none() {
        return new ArchiveFilter(null, null, null, null, null, false, null, null, null, null, false);
    }
}
