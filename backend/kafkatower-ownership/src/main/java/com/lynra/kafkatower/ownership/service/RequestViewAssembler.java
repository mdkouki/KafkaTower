package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipSettings;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecision;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecisionRepository;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.PendingOnTopic;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.domain.RequestOutcomeRepository;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.view.OutcomeView;
import com.lynra.kafkatower.ownership.view.PositionView;
import com.lynra.kafkatower.ownership.view.RequestView;
import com.lynra.kafkatower.ownership.view.TeamSnapshot;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds what one viewer is allowed to see of requests: members only of their own teams, no competitors' details. */
@Component
@ConditionalOnTopicOwnershipEnabled
@Transactional(readOnly = true)
public class RequestViewAssembler {

    private final RequestOutcomeRepository outcomes;
    private final CounterpartyDecisionRepository decisions;
    private final OwnershipRequestRepository requests;
    private final TeamDirectory directory;
    private final OwnershipSettings settings;
    private final Clock clock;

    public RequestViewAssembler(RequestOutcomeRepository outcomes, CounterpartyDecisionRepository decisions,
                                OwnershipRequestRepository requests, TeamDirectory directory,
                                OwnershipSettings settings, Clock clock) {
        this.outcomes = outcomes;
        this.decisions = decisions;
        this.requests = requests;
        this.directory = directory;
        this.settings = settings;
        this.clock = clock;
    }

    public static boolean canSee(Viewer viewer, OwnershipRequest request) {
        return viewer.admin() || viewer.isMemberOf(request.getInitiatorTeamId())
                || viewer.isMemberOf(request.getCounterpartyTeamId());
    }

    public List<RequestView> views(Viewer viewer, List<OwnershipRequest> toShow) {
        List<Long> ids = toShow.stream().map(OwnershipRequest::getId).toList();
        Map<Long, RequestOutcome> outcomeById = outcomes.findByRequestIdIn(ids).stream()
                .collect(Collectors.toMap(outcome -> outcome.getRequest().getId(), Function.identity()));
        Map<Long, List<CounterpartyDecision>> decisionsById = decisions.findByRequestIdInOrderByIdAsc(ids).stream()
                .collect(Collectors.groupingBy(CounterpartyDecision::getRequestId));
        Map<TopicKey, Long> pendingPerTopic = pendingPerTopic(toShow);
        return toShow.stream().map(request -> view(viewer, request, outcomeById.get(request.getId()),
                decisionsById.getOrDefault(request.getId(), List.of()), pendingPerTopic)).toList();
    }

    private Map<TopicKey, Long> pendingPerTopic(List<OwnershipRequest> shown) {
        List<String> topics = shown.stream().map(OwnershipRequest::getTopic).distinct().toList();
        if (topics.isEmpty()) {
            return Map.of();
        }
        return requests.countPendingOnTopics(topics).stream()
                .collect(Collectors.toMap(pending -> new TopicKey(pending.cluster(), pending.topic()), PendingOnTopic::count));
    }

    public List<PositionView> positions(Long requestId) {
        return decisions.findByRequestIdOrderByIdAsc(requestId).stream().map(RequestViewAssembler::position).toList();
    }

    private RequestView view(Viewer viewer, OwnershipRequest request, RequestOutcome outcome,
                             List<CounterpartyDecision> counterpartyDecisions,
                             Map<TopicKey, Long> pendingPerTopic) {
        boolean pending = outcome == null;
        Instant until = pending ? clock.instant() : outcome.getDecidedAt();
        Duration age = Duration.between(request.getCreatedAt(), until);
        PositionView position = counterpartyDecisions.isEmpty() ? null : position(counterpartyDecisions.get(counterpartyDecisions.size() - 1));
        long pendingOnTopic = pendingPerTopic.getOrDefault(request.topicKey(), 0L);
        return new RequestView(request.getId(), request.getBatchId(), request.getType(), pending ? RequestState.PENDING : outcome.getState(),
                request.getCluster(), request.getTopic(), null,
                new TeamSnapshot(request.getInitiatorTeamId(), request.getInitiatorTeamName()), membersFor(viewer, request.getInitiatorTeamId()),
                snapshot(request.getCounterpartyTeamId(), request.getCounterpartyTeamName()), membersFor(viewer, request.getCounterpartyTeamId()),
                snapshot(request.getOwnerTeamId(), request.getOwnerTeamName()), request.getRequesterId(), request.getRequesterName(), request.getReason(),
                request.getCreatedAt(), age.toDays(), pending && age.compareTo(Duration.ofDays(settings.agingThresholdDays())) > 0,
                position, pending && pendingOnTopic > 1, pending && waitingForViewer(viewer, request, counterpartyDecisions),
                pending ? null : new OutcomeView(outcome.getState(), outcome.getActorName(), outcome.getComment(),
                        outcome.getDecidedAt(), outcome.getSupersededByRequestId()));
    }

    /** An admin has every pending request to decide; a team member waits for their team to state its position. */
    static boolean waitingForViewer(Viewer viewer, OwnershipRequest request,
                                   List<CounterpartyDecision> counterpartyDecisions) {
        return viewer.admin() || (counterpartyDecisions.isEmpty() && viewer.isMemberOf(request.getCounterpartyTeamId()));
    }

    private List<String> membersFor(Viewer viewer, Long teamId) {
        return viewer.admin() || viewer.isMemberOf(teamId) ? directory.memberNames(teamId) : List.of();
    }

    private static TeamSnapshot snapshot(Long id, String name) {
        return id == null ? null : new TeamSnapshot(id, name);
    }

    private static PositionView position(CounterpartyDecision decision) {
        return new PositionView(decision.getDecision(), decision.getComment(), decision.getUserId(),
                decision.getUserName(), decision.getTeamName(),
                decision.getDecidedAt());
    }
}
