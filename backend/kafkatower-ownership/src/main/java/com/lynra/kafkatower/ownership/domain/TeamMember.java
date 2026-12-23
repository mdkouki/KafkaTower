package com.lynra.kafkatower.ownership.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A user's membership of a team, with the sources it comes from: picked directly, via a linked group, or both. */
@Entity
@Table(name = "ownership_team_members")
public class TeamMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long teamId;

    @Column(nullable = false)
    private String userId;

    @Column(nullable = false)
    private boolean direct;

    @Column(nullable = false)
    private boolean viaGroup;

    protected TeamMember() {
    }

    public TeamMember(Long teamId, String userId) {
        this.teamId = teamId;
        this.userId = userId;
    }

    public void setDirect(boolean direct) {
        this.direct = direct;
    }

    public void setViaGroup(boolean viaGroup) {
        this.viaGroup = viaGroup;
    }

    public boolean hasNoSource() {
        return !direct && !viaGroup;
    }

    public MemberSource source() {
        return MemberSource.of(direct, viaGroup);
    }

    public Long getTeamId() {
        return teamId;
    }

    public String getUserId() {
        return userId;
    }

    public boolean isDirect() {
        return direct;
    }

    public boolean isViaGroup() {
        return viaGroup;
    }
}
