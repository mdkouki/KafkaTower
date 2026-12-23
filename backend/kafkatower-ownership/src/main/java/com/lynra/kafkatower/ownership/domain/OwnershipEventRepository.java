package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;

import java.util.List;

@ConditionalOnTopicOwnershipEnabled
public interface OwnershipEventRepository extends AppendOnlyRepository<OwnershipEvent, Long> {

    List<OwnershipEvent> findByClusterAndTopicOrderByOccurredAtAscIdAsc(String cluster, String topic);
}
