package com.lynra.kafkatower.ownership.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** How a request ended. Written once (one row per request is enforced by the database); a request without one is pending. */
@Entity
@Immutable
@Table(name = "ownership_request_outcomes")
public class RequestOutcome {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "request_id", nullable = false, updatable = false)
    private OwnershipRequest request;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RequestState state;

    @Column(nullable = false)
    private String actorId;

    @Column(nullable = false)
    private String actorName;

    @Column(name = "comment_text")
    private String comment;

    private Long supersededByRequestId;

    @Column(nullable = false)
    private Instant decidedAt;

    protected RequestOutcome() {
    }

    public RequestOutcome(OwnershipRequest request, RequestState state, String actorId, String actorName,
                          String comment, Long supersededByRequestId, Instant decidedAt) {
        this.request = request;
        this.state = state;
        this.actorId = actorId;
        this.actorName = actorName;
        this.comment = comment;
        this.supersededByRequestId = supersededByRequestId;
        this.decidedAt = decidedAt;
    }

    public OwnershipRequest getRequest() {
        return request;
    }

    public RequestState getState() {
        return state;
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

    public Long getSupersededByRequestId() {
        return supersededByRequestId;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
