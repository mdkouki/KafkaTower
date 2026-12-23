package com.lynra.kafkatower.ownership.domain;

public enum MemberSource {
    DIRECT, GROUP, BOTH;

    static MemberSource of(boolean direct, boolean viaGroup) {
        if (direct && viaGroup) return BOTH;
        return direct ? DIRECT : GROUP;
    }
}
