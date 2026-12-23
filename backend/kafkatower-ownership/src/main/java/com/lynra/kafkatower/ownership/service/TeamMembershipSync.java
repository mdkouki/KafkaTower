package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamGroup;
import com.lynra.kafkatower.ownership.domain.TeamGroupRepository;
import com.lynra.kafkatower.ownership.domain.TeamMember;
import com.lynra.kafkatower.ownership.domain.TeamMemberRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Applies group links at login: the user joins every team linked to one of their groups and leaves the
 * teams whose groups they no longer have. Only the group source is touched; direct memberships stay.
 */
@Service
@ConditionalOnTopicOwnershipEnabled
public class TeamMembershipSync {

    private final TeamGroupRepository teamGroupRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamRepository teamRepository;

    public TeamMembershipSync(TeamGroupRepository teamGroupRepository, TeamMemberRepository teamMemberRepository,
                              TeamRepository teamRepository) {
        this.teamGroupRepository = teamGroupRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamRepository = teamRepository;
    }

    /** @param caseInsensitive whether group values are compared ignoring case (LDAP group names) or exactly (OIDC) */
    @Transactional
    public void sync(String userId, Collection<String> userGroups, boolean caseInsensitive) {
        UnaryOperator<String> normalizeGroupValue = caseInsensitive
                ? groupValue -> groupValue.toLowerCase(Locale.ROOT) : groupValue -> groupValue;
        Set<String> normalizedUserGroups = userGroups.stream().map(normalizeGroupValue).collect(Collectors.toSet());
        Set<Long> activeTeamIds = teamRepository.findByDeletedFalseOrderByNameAsc().stream().map(Team::getId).collect(Collectors.toSet());
        Set<Long> teamIdsLinkedToUserGroups = teamGroupRepository.findAll().stream()
                .filter(teamGroup -> activeTeamIds.contains(teamGroup.getTeamId())
                        && normalizedUserGroups.contains(normalizeGroupValue.apply(teamGroup.getGroupValue())))
                .map(TeamGroup::getTeamId).collect(Collectors.toSet());
        List<TeamMember> currentMemberships = teamMemberRepository.findByUserId(userId);
        currentMemberships.stream()
                .filter(membership -> membership.isViaGroup() && !teamIdsLinkedToUserGroups.contains(membership.getTeamId()))
                .forEach(this::dropGroupSource);
        Set<Long> teamIdsAlreadyMemberOf = currentMemberships.stream().map(TeamMember::getTeamId).collect(Collectors.toSet());
        currentMemberships.stream().filter(membership -> teamIdsLinkedToUserGroups.contains(membership.getTeamId()))
                .forEach(membership -> membership.setViaGroup(true));
        teamIdsLinkedToUserGroups.stream().filter(teamId -> !teamIdsAlreadyMemberOf.contains(teamId))
                .forEach(teamId -> addGroupMember(teamId, userId));
    }

    private void dropGroupSource(TeamMember teamMember) {
        teamMember.setViaGroup(false);
        if (teamMember.hasNoSource()) {
            teamMemberRepository.delete(teamMember);
        }
    }

    private void addGroupMember(Long teamId, String userId) {
        TeamMember teamMember = new TeamMember(teamId, userId);
        teamMember.setViaGroup(true);
        teamMemberRepository.save(teamMember);
    }
}
