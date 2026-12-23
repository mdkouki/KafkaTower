package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

@ConditionalOnTopicOwnershipEnabled
public interface TeamRepository extends JpaRepository<Team, Long> {

    /** Counts soft-deleted teams too: their names stay reserved. */
    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    List<Team> findByDeletedFalseOrderByNameAsc();

    Optional<Team> findByNameIgnoreCaseAndDeletedFalse(String name);
}
