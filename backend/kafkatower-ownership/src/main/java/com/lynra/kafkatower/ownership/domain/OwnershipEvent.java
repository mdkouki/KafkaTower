package com.lynra.kafkatower.ownership.domain;

import com.lynra.kafkatower.ownership.TopicKey;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** One entry of a topic's ownership history. Append-only; corrections are new events. */
@Entity
@Immutable
@Table(name = "ownership_history")
public class OwnershipEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cluster_name", nullable = false)
    private String cluster;

    @Column(name = "topic_name", nullable = false)
    private String topic;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OwnershipEventType eventType;

    private Long teamId;

    private String teamName;

    private Long previousTeamId;

    private String previousTeamName;

    private Long requestId;

    private String requesterId;

    private String requesterName;

    private Instant requestedAt;

    @Column(nullable = false)
    private String actorId;

    @Column(nullable = false)
    private String actorName;

    @Column(name = "comment_text")
    private String comment;

    @Column(nullable = false)
    private Instant occurredAt;

    protected OwnershipEvent() {
    }

    private OwnershipEvent(Builder builder) {
        this.cluster = builder.topic.cluster();
        this.topic = builder.topic.topic();
        this.eventType = builder.type;
        this.teamId = builder.teamId;
        this.teamName = builder.teamName;
        this.previousTeamId = builder.previousTeamId;
        this.previousTeamName = builder.previousTeamName;
        this.requestId = builder.requestId;
        this.requesterId = builder.requesterId;
        this.requesterName = builder.requesterName;
        this.requestedAt = builder.requestedAt;
        this.actorId = builder.actorId;
        this.actorName = builder.actorName;
        this.comment = builder.comment;
        this.occurredAt = builder.occurredAt;
    }

    public static Builder builder(OwnershipEventType type, TopicKey topic) {
        return new Builder(type, topic);
    }

    public Long getId() {
        return id;
    }

    public String getCluster() {
        return cluster;
    }

    public String getTopic() {
        return topic;
    }

    public OwnershipEventType getEventType() {
        return eventType;
    }

    public Long getTeamId() {
        return teamId;
    }

    public String getTeamName() {
        return teamName;
    }

    public Long getPreviousTeamId() {
        return previousTeamId;
    }

    public String getPreviousTeamName() {
        return previousTeamName;
    }

    public Long getRequestId() {
        return requestId;
    }

    public String getRequesterId() {
        return requesterId;
    }

    public String getRequesterName() {
        return requesterName;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public String getActorId() {
        return actorId;
    }

    public String getActorName() {
        return actorName;
    }

    public String getComment() {
        return comment;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public static final class Builder {
        private final OwnershipEventType type;
        private final TopicKey topic;
        private Long teamId;
        private String teamName;
        private Long previousTeamId;
        private String previousTeamName;
        private Long requestId;
        private String requesterId;
        private String requesterName;
        private Instant requestedAt;
        private String actorId;
        private String actorName;
        private String comment;
        private Instant occurredAt;

        private Builder(OwnershipEventType type, TopicKey topic) {
            this.type = type;
            this.topic = topic;
        }

        public Builder team(Long id, String name) {
            this.teamId = id;
            this.teamName = name;
            return this;
        }

        public Builder previousTeam(Long id, String name) {
            this.previousTeamId = id;
            this.previousTeamName = name;
            return this;
        }

        public Builder request(OwnershipRequest request) {
            this.requestId = request.getId();
            this.requesterId = request.getRequesterId();
            this.requesterName = request.getRequesterName();
            this.requestedAt = request.getCreatedAt();
            return this;
        }

        public Builder actor(String id, String name) {
            this.actorId = id;
            this.actorName = name;
            return this;
        }

        public Builder comment(String comment) {
            this.comment = comment;
            return this;
        }

        public Builder occurredAt(Instant occurredAt) {
            this.occurredAt = occurredAt;
            return this;
        }

        public OwnershipEvent build() {
            return new OwnershipEvent(this);
        }
    }
}
