package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

@ConditionalOnTopicOwnershipEnabled
public interface OwnershipRequestRepository extends AppendOnlyRepository<OwnershipRequest, Long> {

    String PENDING = "not exists (select outcome.id from RequestOutcome outcome where outcome.request = request)";

    @Query("select request from OwnershipRequest request where " + PENDING + " order by request.createdAt, request.id")
    List<OwnershipRequest> findPending();

    @Query("select request from OwnershipRequest request where request.cluster = :cluster and request.topic = :topic and " + PENDING
            + " order by request.createdAt, request.id")
    List<OwnershipRequest> findPendingOnTopic(@Param("cluster") String cluster, @Param("topic") String topic);

    @Query("select request from OwnershipRequest request where (request.initiatorTeamId in :teamIds or request.counterpartyTeamId in :teamIds) and "
            + PENDING + " order by request.createdAt, request.id")
    List<OwnershipRequest> findPendingInvolving(@Param("teamIds") Collection<Long> teamIds);

    @Query("select count(request) from OwnershipRequest request where " + PENDING)
    long countPending();

    @Query("select new com.lynra.kafkatower.ownership.domain.PendingOnTopic(request.cluster, request.topic, count(request)) "
            + "from OwnershipRequest request where request.topic in :topics and " + PENDING + " group by request.cluster, request.topic")
    List<PendingOnTopic> countPendingOnTopics(@Param("topics") Collection<String> topics);

    List<OwnershipRequest> findByBatchIdOrderByIdAsc(String batchId);
}
