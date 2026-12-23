package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

@ConditionalOnTopicOwnershipEnabled
public interface KnownUserRepository extends JpaRepository<KnownUser, String> {

    @Query("""
            select knownUser from KnownUser knownUser
            where lower(knownUser.displayName) like lower(concat('%', :text, '%')) or lower(knownUser.id) like lower(concat('%', :text, '%'))
            order by knownUser.displayName, knownUser.id""")
    List<KnownUser> search(@Param("text") String text, Pageable page);
}
