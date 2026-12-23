package com.lynra.kafkatower.ownership.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** A user who has signed in at least once; the only users an admin can add to a team. */
@Entity
@Table(name = "ownership_users")
public class KnownUser {

    @Id
    private String id;

    @Column(nullable = false)
    private String displayName;

    @Column(nullable = false)
    private Instant lastLogin;

    protected KnownUser() {
    }

    public KnownUser(String id, String displayName, Instant lastLogin) {
        this.id = id;
        this.displayName = displayName;
        this.lastLogin = lastLogin;
    }

    public void signedIn(String displayName, Instant at) {
        this.displayName = displayName;
        this.lastLogin = at;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Instant getLastLogin() {
        return lastLogin;
    }
}
