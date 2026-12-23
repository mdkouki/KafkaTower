package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Written by {@code OwnershipRegistry} and read through {@code OwnershipLookup}; nothing else touches it. */
@ConditionalOnTopicOwnershipEnabled
public interface TopicOwnerRepository extends JpaRepository<TopicOwner, TopicKey> {

    List<TopicOwner> findByKeyClusterOrderByKeyTopicAsc(String cluster);

    List<TopicOwner> findByTeamIdOrderByKeyClusterAscKeyTopicAsc(Long teamId);

    List<TopicOwner> findByTeamIdAndKeyClusterOrderByKeyTopicAsc(Long teamId, String cluster);
}
