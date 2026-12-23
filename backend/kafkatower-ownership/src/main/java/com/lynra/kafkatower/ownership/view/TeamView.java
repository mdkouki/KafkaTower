package com.lynra.kafkatower.ownership.view;

import java.util.List;

/** A team with its members and linked groups; {@code noMembers} lets the admin UI flag an empty team. */
public record TeamView(long id, String name, boolean noMembers, List<MemberView> members, List<String> groups) {
}
