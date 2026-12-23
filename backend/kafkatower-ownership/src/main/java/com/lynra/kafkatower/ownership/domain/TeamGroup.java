package com.lynra.kafkatower.ownership.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An LDAP group or OIDC group value linked to a team: everyone who signs in with it is a member. */
@Entity
@Table(name = "ownership_team_groups")
public class TeamGroup {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long teamId;

    @Column(nullable = false)
    private String groupValue;

    protected TeamGroup() {
    }

    public TeamGroup(Long teamId, String groupValue) {
        this.teamId = teamId;
        this.groupValue = groupValue;
    }

    public Long getTeamId() {
        return teamId;
    }

    public String getGroupValue() {
        return groupValue;
    }
}
