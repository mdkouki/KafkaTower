package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

@ConditionalOnTopicOwnershipEnabled
public interface TeamGroupRepository extends JpaRepository<TeamGroup, Long> {

    List<TeamGroup> findByTeamId(Long teamId);

    void deleteByTeamId(Long teamId);
}
