package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicExistence;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipEvent;
import com.lynra.kafkatower.ownership.domain.OwnershipEventType;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.view.AdminOwnerView;
import com.lynra.kafkatower.ownership.view.ItemResult;
import com.lynra.kafkatower.ownership.view.OwnerView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Admin changes of ownership that need no request: assign, reassign, clear and purge. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class AdminOwnershipService {

    static final String SUPERSEDED_BY_ADMIN = "Closed: an admin changed the owner of the topic directly.";

    private final OwnershipLookup ownershipLookup;
    private final OwnershipRegistry ownershipRegistry;
    private final TopicOwnershipHistory ownershipHistory;
    private final RequestSupersession requestSupersession;
    private final TopicExistence topicExistence;
    private final TeamDirectory teamDirectory;
    private final PerItemTransaction perItemTransaction;
    private final Clock clock;

    public AdminOwnershipService(OwnershipLookup ownershipLookup, OwnershipRegistry ownershipRegistry, TopicOwnershipHistory ownershipHistory,
                                 RequestSupersession requestSupersession, TopicExistence topicExistence, TeamDirectory teamDirectory,
                                 PerItemTransaction perItemTransaction, Clock clock) {
        this.ownershipLookup = ownershipLookup;
        this.ownershipRegistry = ownershipRegistry;
        this.ownershipHistory = ownershipHistory;
        this.requestSupersession = requestSupersession;
        this.topicExistence = topicExistence;
        this.teamDirectory = teamDirectory;
        this.perItemTransaction = perItemTransaction;
        this.clock = clock;
    }

    /** The owners of a cluster, each flagged with whether its topic exists; the flag is null when Kafka cannot be asked. */
    public List<AdminOwnerView> ownersIn(String cluster) {
        List<TopicOwnership> ownedTopics = ownershipLookup.ownershipsIn(cluster);
        Map<TopicKey, Boolean> presence = TopicPresence.lookup(topicExistence, ownedTopics.stream().map(TopicOwnership::topic).toList());
        return ownedTopics.stream().map(ownership -> new AdminOwnerView(OwnerView.of(ownership), presence.get(ownership.topic()))).toList();
    }

    /** Makes the team the owner of each topic: an assignment when it had no owner, a reassignment otherwise. */
    public List<ItemResult> assign(Viewer admin, TopicSelection selection, long teamId, String comment) {
        Team team = teamDirectory.activeTeam(teamId);
        String normalizedComment = TextRules.optionalComment(comment);
        List<TopicKey> topics = selection.resolve(ownershipLookup);
        Map<TopicKey, Boolean> presence = TopicPresence.require(topicExistence, topics);
        return topics.stream()
                .map(topic -> perItemTransaction.run(null, topic.cluster(), topic.topic(), () -> assignOne(admin, topic, team, normalizedComment, presence.get(topic))))
                .toList();
    }

    /** Removes the owner of each topic. */
    public List<ItemResult> clear(Viewer admin, TopicSelection selection, String comment) {
        String normalizedComment = TextRules.optionalComment(comment);
        return selection.resolve(ownershipLookup).stream()
                .map(topic -> perItemTransaction.run(null, topic.cluster(), topic.topic(), () -> clearOne(admin, topic, normalizedComment)))
                .toList();
    }

    /** Removes the ownership of a topic that no longer exists in Kafka. */
    @Transactional
    public void purge(Viewer admin, TopicKey topic, String comment) {
        TeamRef previous = currentOwner(topic).orElseThrow(() -> Refusal.invalid("The topic has no owner to purge."));
        if (topicExistence.exists(topic.cluster(), topic.topic())) {
            throw Refusal.conflict("The topic " + topic.cluster() + "/" + topic.topic() + " still exists; clear its owner instead.");
        }
        ownershipRegistry.clear(topic);
        record(OwnershipEventType.PURGED, topic, admin, null, previous, TextRules.optionalComment(comment));
    }

    private void assignOne(Viewer admin, TopicKey topic, Team team, String comment, boolean topicExists) {
        if (!topicExists) {
            throw Refusal.invalid("The topic does not exist in the cluster.");
        }
        Optional<TeamRef> previous = currentOwner(topic);
        if (previous.filter(previousOwner -> previousOwner.id() == team.getId()).isPresent()) {
            throw Refusal.invalid("Team '" + team.getName() + "' already owns the topic.");
        }
        ownershipRegistry.assign(topic, team.getId());
        if (previous.isPresent()) {
            requestSupersession.supersedePendingOn(topic, null, admin, SUPERSEDED_BY_ADMIN);
        }
        record(previous.isPresent() ? OwnershipEventType.ADMIN_REASSIGNED : OwnershipEventType.ADMIN_ASSIGNED,
                topic, admin, new TeamRef(team.getId(), team.getName()), previous.orElse(null), comment);
    }

    private void clearOne(Viewer admin, TopicKey topic, String comment) {
        TeamRef previous = currentOwner(topic).orElseThrow(() -> Refusal.invalid("The topic has no owner."));
        ownershipRegistry.clear(topic);
        requestSupersession.supersedePendingOn(topic, null, admin, SUPERSEDED_BY_ADMIN);
        record(OwnershipEventType.ADMIN_CLEARED, topic, admin, null, previous, comment);
    }

    private Optional<TeamRef> currentOwner(TopicKey topic) {
        return ownershipLookup.ownerOf(topic).map(TopicOwnership::owner);
    }

    private void record(OwnershipEventType type, TopicKey topic, Viewer admin, TeamRef team, TeamRef previous, String comment) {
        ownershipHistory.append(OwnershipEvent.builder(type, topic)
                .team(team == null ? null : team.id(), team == null ? null : team.name())
                .previousTeam(previous == null ? null : previous.id(), previous == null ? null : previous.name())
                .actor(admin.id(), admin.displayName()).comment(comment).occurredAt(clock.instant()).build());
    }

}
