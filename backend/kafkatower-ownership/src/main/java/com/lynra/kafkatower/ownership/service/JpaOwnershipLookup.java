package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import com.lynra.kafkatower.ownership.domain.TopicOwner;
import com.lynra.kafkatower.ownership.domain.TopicOwnerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@ConditionalOnTopicOwnershipEnabled
@Transactional(readOnly = true)
public class JpaOwnershipLookup implements OwnershipLookup {

    private final TopicOwnerRepository owners;
    private final TeamRepository teams;

    public JpaOwnershipLookup(TopicOwnerRepository owners, TeamRepository teams) {
        this.owners = owners;
        this.teams = teams;
    }

    @Override
    public Optional<TopicOwnership> ownerOf(TopicKey topic) {
        return owners.findById(topic).map(owner -> toOwnership(owner, teamsById(List.of(owner))));
    }

    @Override
    public List<TopicOwnership> ownershipsIn(String cluster) {
        return toOwnerships(owners.findByKeyClusterOrderByKeyTopicAsc(cluster));
    }

    @Override
    public List<TopicOwnership> topicsOwnedBy(long teamId) {
        return toOwnerships(owners.findByTeamIdOrderByKeyClusterAscKeyTopicAsc(teamId));
    }

    @Override
    public List<TopicOwnership> topicsOwnedBy(long teamId, String cluster) {
        return toOwnerships(owners.findByTeamIdAndKeyClusterOrderByKeyTopicAsc(teamId, cluster));
    }

    @Override
    public List<TopicOwnership> topicsOwnedByTeamNamed(String teamName) {
        return teams.findByNameIgnoreCaseAndDeletedFalse(teamName).map(team -> topicsOwnedBy(team.getId())).orElse(List.of());
    }

    @Override
    public List<TopicOwnership> topicsOwnedByTeamNamed(String teamName, String cluster) {
        return teams.findByNameIgnoreCaseAndDeletedFalse(teamName).map(team -> topicsOwnedBy(team.getId(), cluster))
                .orElse(List.of());
    }

    private List<TopicOwnership> toOwnerships(List<TopicOwner> rows) {
        Map<Long, Team> byId = teamsById(rows);
        return rows.stream().map(row -> toOwnership(row, byId)).toList();
    }

    private Map<Long, Team> teamsById(List<TopicOwner> rows) {
        List<Long> ids = rows.stream().map(TopicOwner::getTeamId).distinct().toList();
        return teams.findAllById(ids).stream().collect(Collectors.toMap(Team::getId, Function.identity()));
    }

    private static TopicOwnership toOwnership(TopicOwner row, Map<Long, Team> teamsById) {
        Team team = teamsById.get(row.getTeamId());
        return new TopicOwnership(row.getKey(), new TeamRef(team.getId(), team.getName()), row.getAssignedAt());
    }
}
