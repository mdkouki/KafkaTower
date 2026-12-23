package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamGroup;
import com.lynra.kafkatower.ownership.domain.TeamGroupRepository;
import com.lynra.kafkatower.ownership.domain.TeamMember;
import com.lynra.kafkatower.ownership.domain.TeamMemberRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import com.lynra.kafkatower.ownership.domain.KnownUserRepository;
import com.lynra.kafkatower.ownership.view.TeamOption;
import com.lynra.kafkatower.ownership.view.TeamView;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Admin management of teams, their direct members and linked groups. */
@Service
@ConditionalOnTopicOwnershipEnabled
@Transactional
public class TeamService {

    private static final int MAX_NAME_LENGTH = 255;

    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamGroupRepository teamGroupRepository;
    private final KnownUserRepository knownUserRepository;
    private final OwnershipRequestRepository ownershipRequestRepository;
    private final OwnershipLookup ownershipLookup;
    private final TeamDirectory teamDirectory;
    private final Clock clock;

    public TeamService(TeamRepository teamRepository, TeamMemberRepository teamMemberRepository, TeamGroupRepository teamGroupRepository,
                       KnownUserRepository knownUserRepository, OwnershipRequestRepository ownershipRequestRepository, OwnershipLookup ownershipLookup,
                       TeamDirectory teamDirectory, Clock clock) {
        this.teamRepository = teamRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamGroupRepository = teamGroupRepository;
        this.knownUserRepository = knownUserRepository;
        this.ownershipRequestRepository = ownershipRequestRepository;
        this.ownershipLookup = ownershipLookup;
        this.teamDirectory = teamDirectory;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TeamView> all() {
        return teamDirectory.activeTeams();
    }

    @Transactional(readOnly = true)
    public List<TeamView> of(Viewer viewer) {
        return teamDirectory.activeTeams().stream().filter(team -> viewer.isMemberOf(team.id())).toList();
    }

    @Transactional(readOnly = true)
    public List<TeamOption> options(boolean includeDeleted) {
        List<Team> listedTeams = includeDeleted ? teamRepository.findAll(Sort.by("name")) : teamRepository.findByDeletedFalseOrderByNameAsc();
        return listedTeams.stream().map(team -> new TeamOption(team.getId(), team.getName(), team.isDeleted())).toList();
    }

    public TeamView create(String name) {
        String trimmedName = validName(name);
        if (teamRepository.existsByNameIgnoreCase(trimmedName)) {
            throw Refusal.conflict("The team name '" + trimmedName + "' is already taken (names of deleted teams stay reserved).");
        }
        return teamDirectory.view(teamRepository.save(new Team(trimmedName, clock.instant())));
    }

    public TeamView rename(long teamId, String name) {
        Team team = teamDirectory.activeTeam(teamId);
        String trimmedName = validName(name);
        if (teamRepository.existsByNameIgnoreCaseAndIdNot(trimmedName, teamId)) {
            throw Refusal.conflict("The team name '" + trimmedName + "' is already taken (names of deleted teams stay reserved).");
        }
        team.rename(trimmedName);
        return teamDirectory.view(team);
    }

    public void delete(long teamId) {
        Team team = teamDirectory.activeTeam(teamId);
        List<String> deletionBlockers = deletionBlockersOf(team);
        if (!deletionBlockers.isEmpty()) {
            throw Refusal.conflict("Team '" + team.getName() + "' cannot be deleted: " + String.join("; ", deletionBlockers) + ".");
        }
        team.softDelete();
    }

    public TeamView linkGroups(long teamId, Collection<String> groupValues) {
        Team team = teamDirectory.activeTeam(teamId);
        List<String> groupValuesToLink = groupValues.stream().filter(Objects::nonNull).map(String::trim)
                .filter(groupValue -> !groupValue.isEmpty()).distinct().toList();
        teamGroupRepository.deleteByTeamId(teamId);
        teamGroupRepository.flush();
        teamGroupRepository.saveAll(groupValuesToLink.stream().map(groupValue -> new TeamGroup(teamId, groupValue)).toList());
        return teamDirectory.view(team);
    }

    public TeamView addMember(long teamId, String userId) {
        Team team = teamDirectory.activeTeam(teamId);
        if (!knownUserRepository.existsById(userId)) {
            throw Refusal.invalid("User '" + userId + "' has never signed in, so they cannot be added to a team.");
        }
        TeamMember teamMember = teamMemberRepository.findByTeamIdAndUserId(teamId, userId).orElseGet(() -> new TeamMember(teamId, userId));
        teamMember.setDirect(true);
        teamMemberRepository.save(teamMember);
        return teamDirectory.view(team);
    }

    /** Ends the direct membership; a membership that comes from a linked group ends at the user's next login. */
    public TeamView removeMember(long teamId, String userId) {
        Team team = teamDirectory.activeTeam(teamId);
        teamMemberRepository.findByTeamIdAndUserId(teamId, userId).ifPresent(teamMember -> {
            teamMember.setDirect(false);
            if (teamMember.hasNoSource()) {
                teamMemberRepository.delete(teamMember);
            }
        });
        return teamDirectory.view(team);
    }

    private List<String> deletionBlockersOf(Team team) {
        List<String> deletionBlockers = new ArrayList<>();
        List<TopicOwnership> ownedTopics = ownershipLookup.topicsOwnedBy(team.getId());
        if (!ownedTopics.isEmpty()) {
            deletionBlockers.add("it owns " + ownedTopics.size() + " topic(s): " + String.join(", ",
                    ownedTopics.stream().map(ownership -> ownership.topic().cluster() + "/" + ownership.topic().topic()).toList()));
        }
        List<OwnershipRequest> pendingRequests = ownershipRequestRepository.findPendingInvolving(List.of(team.getId()));
        if (!pendingRequests.isEmpty()) {
            deletionBlockers.add("it has " + pendingRequests.size() + " pending request(s): " + String.join(", ",
                    pendingRequests.stream().map(request -> "#" + request.getId() + " " + request.getCluster() + "/" + request.getTopic()).toList()));
        }
        return deletionBlockers;
    }

    private static String validName(String name) {
        String trimmedName = name == null ? "" : name.trim();
        if (trimmedName.isEmpty() || trimmedName.length() > MAX_NAME_LENGTH) {
            throw Refusal.invalid("A team name must have 1 to " + MAX_NAME_LENGTH + " characters.");
        }
        return trimmedName;
    }
}
