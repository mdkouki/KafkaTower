package com.lynra.kafkatower.ownership.view;

/** The in-app badges: pending requests waiting for the admins, and for the viewer's teams. */
public record RequestCounters(long pendingNeedsAdmin, long waitingForMyTeam) {
}
