package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicExistence;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.domain.Team;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Files take and handover ownershipRequestRepository, one per topic; a bulk request is refused as a whole if any topic is. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class RequestCreationService {

    private final OwnershipRequestRepository ownershipRequestRepository;
    private final OwnershipLookup ownershipLookup;
    private final TopicExistence topicExistence;
    private final TeamDirectory teamDirectory;
    private final Clock clock;

    public RequestCreationService(OwnershipRequestRepository ownershipRequestRepository, OwnershipLookup ownershipLookup,
                                  TopicExistence topicExistence, TeamDirectory teamDirectory, Clock clock) {
        this.ownershipRequestRepository = ownershipRequestRepository;
        this.ownershipLookup = ownershipLookup;
        this.topicExistence = topicExistence;
        this.teamDirectory = teamDirectory;
        this.clock = clock;
    }

    @Transactional
    public List<OwnershipRequest> create(Viewer requester, CreateRequestCommand command) {
        String requestReason = TextRules.reason(command.reason());
        Team initiatingTeam = teamDirectory.activeTeam(command.teamId());
        if (!requester.isMemberOf(initiatingTeam.getId())) {
            throw Refusal.forbidden("Only a member of '" + initiatingTeam.getName() + "' can file a request for it.");
        }
        Team receivingTeam = findReceivingTeam(command);
        List<TopicKey> topics = command.selection().resolve(ownershipLookup);
        Map<TopicKey, Boolean> topicPresence = TopicPresence.require(topicExistence, topics);
        List<Planned> plannedRequests = topics.stream()
                .map(topic -> plan(command.type(), initiatingTeam, receivingTeam, topic, topicPresence.get(topic))).toList();
        refuseIfAny(plannedRequests);
        String batchId = topics.size() > 1 ? UUID.randomUUID().toString() : null;
        return plannedRequests.stream().map(plannedRequest -> ownershipRequestRepository.save(OwnershipRequest.builder(command.type(), plannedRequest.topic())
                .batchId(batchId)
                .initiator(initiatingTeam.getId(), initiatingTeam.getName())
                .counterparty(plannedRequest.counterpartyTeam().map(TeamRef::id).orElse(null),
                        plannedRequest.counterpartyTeam().map(TeamRef::name).orElse(null))
                .ownerAtRequest(plannedRequest.currentOwner().map(TeamRef::id).orElse(null),
                        plannedRequest.currentOwner().map(TeamRef::name).orElse(null))
                .requester(requester.id(), requester.displayName())
                .reason(requestReason)
                .createdAt(clock.instant())
                .build())).toList();
    }

    private Team findReceivingTeam(CreateRequestCommand command) {
        if (command.type() != RequestType.HANDOVER) {
            return null;
        }
        if (command.receivingTeamId() == null) {
            throw Refusal.invalid("A handover needs the team that receives the topics.");
        }
        return teamDirectory.activeTeam(command.receivingTeamId());
    }

    private Planned plan(RequestType type, Team initiatingTeam, Team receivingTeam, TopicKey topic, boolean topicExists) {
        String topicLabel = topic.cluster() + "/" + topic.topic();
        if (!topicExists) {
            return Planned.refused(topic, "Topic " + topicLabel + " does not exist in the cluster.");
        }
        Optional<TeamRef> currentOwner = ownershipLookup.ownerOf(topic).map(TopicOwnership::owner);
        if (type == RequestType.TAKE) {
            return planTake(initiatingTeam, topic, topicLabel, currentOwner);
        }
        return planHandover(initiatingTeam, receivingTeam, topic, topicLabel, currentOwner);
    }

    private static Planned planTake(Team initiatingTeam, TopicKey topic, String topicLabel, Optional<TeamRef> currentOwner) {
        if (currentOwner.filter(owningTeam -> owningTeam.id() == initiatingTeam.getId()).isPresent()) {
            return Planned.refused(topic, "Team '" + initiatingTeam.getName() + "' already owns " + topicLabel + ".");
        }
        return new Planned(topic, currentOwner, currentOwner, null);
    }

    private static Planned planHandover(Team initiatingTeam, Team receivingTeam, TopicKey topic, String topicLabel, Optional<TeamRef> currentOwner) {
        if (currentOwner.filter(owningTeam -> owningTeam.id() == initiatingTeam.getId()).isEmpty()) {
            return Planned.refused(topic, "Team '" + initiatingTeam.getName() + "' does not own " + topicLabel + ", so it cannot hand it over.");
        }
        if (receivingTeam.getId().equals(initiatingTeam.getId())) {
            return Planned.refused(topic, "Team '" + receivingTeam.getName() + "' already owns " + topicLabel + ".");
        }
        return new Planned(topic, Optional.of(new TeamRef(receivingTeam.getId(), receivingTeam.getName())), currentOwner, null);
    }

    private static void refuseIfAny(List<Planned> plannedRequests) {
        List<String> refusalMessages = new ArrayList<>();
        plannedRequests.stream().map(Planned::refusal).filter(Objects::nonNull).forEach(refusalMessages::add);
        if (!refusalMessages.isEmpty()) {
            throw Refusal.invalid(String.join(" ", refusalMessages));
        }
    }

    /** One topic's request, ready to be filed or the refusal reason. */
    private record Planned(TopicKey topic, Optional<TeamRef> counterpartyTeam, Optional<TeamRef> currentOwner, String refusal) {

        static Planned refused(TopicKey topic, String refusal) {
            return new Planned(topic, Optional.empty(), Optional.empty(), refusal);
        }
    }
}
