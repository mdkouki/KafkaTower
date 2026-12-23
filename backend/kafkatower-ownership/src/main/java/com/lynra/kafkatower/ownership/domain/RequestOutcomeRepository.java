package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@ConditionalOnTopicOwnershipEnabled
public interface RequestOutcomeRepository extends AppendOnlyRepository<RequestOutcome, Long> {

    Optional<RequestOutcome> findByRequestId(Long requestId);

    List<RequestOutcome> findByRequestIdIn(Collection<Long> requestIds);

    List<RequestOutcome> findBySupersededByRequestId(Long requestId);
}
