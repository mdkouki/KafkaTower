package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;

import java.util.Collection;
import java.util.List;

@ConditionalOnTopicOwnershipEnabled
public interface CounterpartyDecisionRepository extends AppendOnlyRepository<CounterpartyDecision, Long> {

    List<CounterpartyDecision> findByRequestIdOrderByIdAsc(Long requestId);

    List<CounterpartyDecision> findByRequestIdInOrderByIdAsc(Collection<Long> requestIds);
}
