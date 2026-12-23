package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.domain.KnownUserRepository;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamGroup;
import com.lynra.kafkatower.ownership.domain.TeamGroupRepository;
import com.lynra.kafkatower.ownership.domain.TeamMember;
import com.lynra.kafkatower.ownership.domain.TeamMemberRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import com.lynra.kafkatower.ownership.view.MemberView;
import com.lynra.kafkatower.ownership.view.TeamView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reads teams with their members and linked groups. */
@Service
@ConditionalOnTopicOwnershipEnabled
@Transactional(readOnly = true)
public class TeamDirectory {

    private final TeamRepository teams;
    private final TeamMemberRepository members;
    private final TeamGroupRepository groups;
    private final KnownUserRepository users;

    public TeamDirectory(TeamRepository teams, TeamMemberRepository members, TeamGroupRepository groups,
                         KnownUserRepository users) {
        this.teams = teams;
        this.members = members;
        this.groups = groups;
        this.users = users;
    }

    public Team activeTeam(long id) {
        return teams.findById(id).filter(team -> !team.isDeleted())
                .orElseThrow(() -> Refusal.notFound("There is no team " + id + "."));
    }

    public List<TeamView> activeTeams() {
        return teams.findByDeletedFalseOrderByNameAsc().stream().map(this::view).toList();
    }

    public TeamView view(Team team) {
        List<MemberView> teamMembers = members(team.getId());
        List<String> linkedGroups = groups.findByTeamId(team.getId()).stream().map(TeamGroup::getGroupValue).sorted().toList();
        return new TeamView(team.getId(), team.getName(), teamMembers.isEmpty(), teamMembers, linkedGroups);
    }

    public List<MemberView> members(long teamId) {
        List<TeamMember> rows = members.findByTeamId(teamId);
        Map<String, KnownUser> known = users.findAllById(rows.stream().map(TeamMember::getUserId).toList()).stream()
                .collect(Collectors.toMap(KnownUser::getId, Function.identity()));
        return rows.stream()
                .map(member -> new MemberView(member.getUserId(), known.get(member.getUserId()).getDisplayName(),
                        member.source()))
                .sorted(Comparator.comparing(MemberView::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public List<String> memberNames(Long teamId) {
        return teamId == null ? List.of() : members(teamId).stream().map(MemberView::displayName).toList();
    }
}
