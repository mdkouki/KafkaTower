package com.lynra.kafkatower.ownership.domain;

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

/** One position taken by a member of the counterparty team. Append-only: the latest one is the team's position. */
@Entity
@Immutable
@Table(name = "ownership_counterparty_decisions")
public class CounterpartyDecision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long requestId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DecisionKind decision;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false)
    private String userName;

    @Column(nullable = false)
    private Long teamId;

    @Column(nullable = false)
    private String teamName;

    @Column(name = "comment_text")
    private String comment;

    @Column(nullable = false)
    private Instant decidedAt;

    protected CounterpartyDecision() {
    }

    public CounterpartyDecision(Long requestId, DecisionKind decision, String userId, String userName,
                                Long teamId, String teamName, String comment, Instant decidedAt) {
        this.requestId = requestId;
        this.decision = decision;
        this.userId = userId;
        this.userName = userName;
        this.teamId = teamId;
        this.teamName = teamName;
        this.comment = comment;
        this.decidedAt = decidedAt;
    }

    public Long getId() {
        return id;
    }

    public Long getRequestId() {
        return requestId;
    }

    public DecisionKind getDecision() {
        return decision;
    }

    public String getUserId() {
        return userId;
    }

    public String getUserName() {
        return userName;
    }

    public Long getTeamId() {
        return teamId;
    }

    public String getTeamName() {
        return teamName;
    }

    public String getComment() {
        return comment;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
