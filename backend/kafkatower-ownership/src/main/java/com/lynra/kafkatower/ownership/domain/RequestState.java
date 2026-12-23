package com.lynra.kafkatower.ownership.domain;

public enum RequestState {
    PENDING, APPROVED, REJECTED, WITHDRAWN, SUPERSEDED;

    public boolean isArchived() {
        return this != PENDING;
    }
}
