package com.lynra.kafkatower.ownership;

import java.util.Set;

/** Who is acting: the signed-in user, whether they are an admin, and the active teams they belong to. */
public record Viewer(String id, String displayName, boolean admin, Set<Long> teamIds) {

    public boolean isMemberOf(Long teamId) {
        return teamId != null && teamIds.contains(teamId);
    }
}
