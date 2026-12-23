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

/**
 * A request to take or hand over one topic. Append-only: its progress is the {@link RequestOutcome}
 * (none while pending) and the {@link CounterpartyDecision}s recorded for it. Team and user names are
 * the ones at the time of the request.
 */
@Entity
@Immutable
@Table(name = "ownership_requests")
public class OwnershipRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String batchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_type", nullable = false)
    private RequestType type;

    @Column(name = "cluster_name", nullable = false)
    private String cluster;

    @Column(name = "topic_name", nullable = false)
    private String topic;

    @Column(nullable = false)
    private Long initiatorTeamId;

    @Column(nullable = false)
    private String initiatorTeamName;

    private Long counterpartyTeamId;

    private String counterpartyTeamName;

    private Long ownerTeamId;

    private String ownerTeamName;

    @Column(nullable = false)
    private String requesterId;

    @Column(nullable = false)
    private String requesterName;

    @Column(nullable = false, length = 1000)
    private String reason;

    @Column(nullable = false)
    private Instant createdAt;

    protected OwnershipRequest() {
    }

    private OwnershipRequest(Builder builder) {
        this.batchId = builder.batchId;
        this.type = builder.type;
        this.cluster = builder.topic.cluster();
        this.topic = builder.topic.topic();
        this.initiatorTeamId = builder.initiatorTeamId;
        this.initiatorTeamName = builder.initiatorTeamName;
        this.counterpartyTeamId = builder.counterpartyTeamId;
        this.counterpartyTeamName = builder.counterpartyTeamName;
        this.ownerTeamId = builder.ownerTeamId;
        this.ownerTeamName = builder.ownerTeamName;
        this.requesterId = builder.requesterId;
        this.requesterName = builder.requesterName;
        this.reason = builder.reason;
        this.createdAt = builder.createdAt;
    }

    public static Builder builder(RequestType type, TopicKey topic) {
        return new Builder(type, topic);
    }

    public TopicKey topicKey() {
        return new TopicKey(cluster, topic);
    }

    public boolean hasCounterparty() {
        return counterpartyTeamId != null;
    }

    /** The team that owns the topic once this request is approved. */
    public Long newOwnerTeamId() {
        return type == RequestType.TAKE ? initiatorTeamId : counterpartyTeamId;
    }

    public Long getId() {
        return id;
    }

    public String getBatchId() {
        return batchId;
    }

    public RequestType getType() {
        return type;
    }

    public String getCluster() {
        return cluster;
    }

    public String getTopic() {
        return topic;
    }

    public Long getInitiatorTeamId() {
        return initiatorTeamId;
    }

    public String getInitiatorTeamName() {
        return initiatorTeamName;
    }

    public Long getCounterpartyTeamId() {
        return counterpartyTeamId;
    }

    public String getCounterpartyTeamName() {
        return counterpartyTeamName;
    }

    public Long getOwnerTeamId() {
        return ownerTeamId;
    }

    public String getOwnerTeamName() {
        return ownerTeamName;
    }

    public String getRequesterId() {
        return requesterId;
    }

    public String getRequesterName() {
        return requesterName;
    }

    public String getReason() {
        return reason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public static final class Builder {
        private final RequestType type;
        private final TopicKey topic;
        private String batchId;
        private Long initiatorTeamId;
        private String initiatorTeamName;
        private Long counterpartyTeamId;
        private String counterpartyTeamName;
        private Long ownerTeamId;
        private String ownerTeamName;
        private String requesterId;
        private String requesterName;
        private String reason;
        private Instant createdAt;

        private Builder(RequestType type, TopicKey topic) {
            this.type = type;
            this.topic = topic;
        }

        public Builder batchId(String batchId) {
            this.batchId = batchId;
            return this;
        }

        public Builder initiator(Long teamId, String teamName) {
            this.initiatorTeamId = teamId;
            this.initiatorTeamName = teamName;
            return this;
        }

        public Builder counterparty(Long teamId, String teamName) {
            this.counterpartyTeamId = teamId;
            this.counterpartyTeamName = teamName;
            return this;
        }

        public Builder ownerAtRequest(Long teamId, String teamName) {
            this.ownerTeamId = teamId;
            this.ownerTeamName = teamName;
            return this;
        }

        public Builder requester(String id, String name) {
            this.requesterId = id;
            this.requesterName = name;
            return this;
        }

        public Builder reason(String reason) {
            this.reason = reason;
            return this;
        }

        public Builder createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public OwnershipRequest build() {
            return new OwnershipRequest(this);
        }
    }
}
