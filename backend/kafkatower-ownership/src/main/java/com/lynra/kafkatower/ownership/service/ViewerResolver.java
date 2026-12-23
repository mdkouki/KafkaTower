package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.domain.KnownUserRepository;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamMember;
import com.lynra.kafkatower.ownership.domain.TeamMemberRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.stream.Collectors;

/** Turns the signed-in user into a {@link Viewer}: their display name and the active teams they belong to. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class ViewerResolver {

    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

    private final KnownUserRepository users;
    private final TeamMemberRepository members;
    private final TeamRepository teams;

    public ViewerResolver(KnownUserRepository users, TeamMemberRepository members, TeamRepository teams) {
        this.users = users;
        this.members = members;
        this.teams = teams;
    }

    public Viewer resolve(Authentication authentication) {
        String id = authentication.getName();
        String displayName = users.findById(id).map(KnownUser::getDisplayName).orElse(id);
        boolean admin = authentication.getAuthorities().stream().anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
        return new Viewer(id, displayName, admin, activeTeamIdsOf(id));
    }

    private Set<Long> activeTeamIdsOf(String userId) {
        Set<Long> memberOf = members.findByUserId(userId).stream().map(TeamMember::getTeamId).collect(Collectors.toSet());
        return teams.findAllById(memberOf).stream().filter(team -> !team.isDeleted()).map(Team::getId).collect(Collectors.toSet());
    }
}
