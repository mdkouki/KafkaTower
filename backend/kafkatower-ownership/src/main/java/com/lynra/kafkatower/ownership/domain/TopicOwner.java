package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.ownership.TopicKey;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

/** The current owner of a topic; changes are recorded in {@link OwnershipEvent}. */
@Entity
@Table(name = "ownership_topic_owners")
public class TopicOwner {

    @EmbeddedId
    private TopicKey key;

    @Column(nullable = false)
    private Long teamId;

    @Column(nullable = false)
    private Instant assignedAt;

    protected TopicOwner() {
    }

    public TopicOwner(TopicKey key, Long teamId, Instant assignedAt) {
        this.key = key;
        this.teamId = teamId;
        this.assignedAt = assignedAt;
    }

    public void transferTo(Long newTeamId, Instant at) {
        this.teamId = newTeamId;
        this.assignedAt = at;
    }

    public TopicKey getKey() {
        return key;
    }

    public Long getTeamId() {
        return teamId;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }
}
