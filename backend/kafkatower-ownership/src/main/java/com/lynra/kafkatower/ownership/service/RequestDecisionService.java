package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicExistence;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecision;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecisionRepository;
import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.OwnershipEvent;
import com.lynra.kafkatower.ownership.domain.OwnershipEventType;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.domain.RequestOutcomeRepository;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/** Counterparty positions, admin decisions and withdrawals; each call settles exactly one request. */
@Service
@ConditionalOnTopicOwnershipEnabled
@Transactional
public class RequestDecisionService {

    private final OwnershipRequestRepository ownershipRequests;
    private final RequestOutcomeRepository requestOutcomes;
    private final CounterpartyDecisionRepository counterpartyDecisions;
    private final TeamRepository teamRepository;
    private final OwnershipLookup ownershipLookup;
    private final OwnershipRegistry ownershipRegistry;
    private final TopicOwnershipHistory ownershipHistory;
    private final RequestSupersession requestSupersession;
    private final TopicExistence topicExistence;
    private final Clock clock;

    public RequestDecisionService(OwnershipRequestRepository ownershipRequests, RequestOutcomeRepository requestOutcomes,
                                  CounterpartyDecisionRepository counterpartyDecisions, TeamRepository teamRepository,
                                  OwnershipLookup ownershipLookup, OwnershipRegistry ownershipRegistry, TopicOwnershipHistory ownershipHistory,
                                  RequestSupersession requestSupersession, TopicExistence topicExistence, Clock clock) {
        this.ownershipRequests = ownershipRequests;
        this.requestOutcomes = requestOutcomes;
        this.counterpartyDecisions = counterpartyDecisions;
        this.teamRepository = teamRepository;
        this.ownershipLookup = ownershipLookup;
        this.ownershipRegistry = ownershipRegistry;
        this.ownershipHistory = ownershipHistory;
        this.requestSupersession = requestSupersession;
        this.topicExistence = topicExistence;
        this.clock = clock;
    }

    /** A member of the counterparty team states the team's position; the latest position counts. */
    public void decideAsCounterparty(Viewer viewer, long requestId, DecisionKind kind, String comment) {
        OwnershipRequest request = pendingRequest(requestId);
        if (!request.hasCounterparty()) {
            throw Refusal.invalid("Request " + requestId + " has no counterparty; only admins decide it.");
        }
        if (!viewer.isMemberOf(request.getCounterpartyTeamId())) {
            throw Refusal.forbidden("Only a member of the counterparty team can decide for it.");
        }
        String normalizedComment = kind == DecisionKind.REJECT ? TextRules.requiredComment(comment) : TextRules.optionalComment(comment);
        Team team = teamRepository.findById(request.getCounterpartyTeamId()).orElseThrow();
        counterpartyDecisions.save(new CounterpartyDecision(requestId, kind, viewer.id(), viewer.displayName(), team.getId(),
                team.getName(), normalizedComment, clock.instant()));
    }

    /** Admin approval: blocked by a standing counterparty rejection or a vanished topic; closes competing requests. */
    public ApprovalResult approve(Viewer admin, long requestId, String comment) {
        requireAdmin(admin);
        OwnershipRequest request = pendingRequest(requestId);
        String normalizedComment = TextRules.optionalComment(comment);
        if (!topicExistence.exists(request.topicKey().cluster(), request.topicKey().topic())) {
            throw Refusal.conflict("The topic " + request.getCluster() + "/" + request.getTopic()
                    + " no longer exists, so the request cannot be approved.");
        }
        if (standingRejection(requestId).isPresent()) {
            throw Refusal.conflict("The counterparty team rejected this request; an admin cannot approve it.");
        }
        Optional<TeamRef> previousOwner = ownershipLookup.ownerOf(request.topicKey()).map(TopicOwnership::owner);
        requireOwnerUnchanged(request, previousOwner);
        Team newOwnerTeam = teamRepository.findById(request.newOwnerTeamId()).orElseThrow();
        ownershipRegistry.assign(request.topicKey(), newOwnerTeam.getId());
        requestOutcomes.save(new RequestOutcome(request, RequestState.APPROVED, admin.id(), admin.displayName(), normalizedComment, null,
                clock.instant()));
        List<Long> closedRequestIds = requestSupersession.supersedePendingOn(request.topicKey(), requestId, admin, null).stream()
                .map(OwnershipRequest::getId).toList();
        ownershipHistory.append(OwnershipEvent.builder(previousOwner.isPresent() ? OwnershipEventType.CHANGED : OwnershipEventType.CREATED,
                        request.topicKey())
                .team(newOwnerTeam.getId(), newOwnerTeam.getName())
                .previousTeam(previousOwner.map(TeamRef::id).orElse(null), previousOwner.map(TeamRef::name).orElse(null))
                .request(request).actor(admin.id(), admin.displayName()).comment(normalizedComment).occurredAt(clock.instant()).build());
        return new ApprovalResult(requestId, closedRequestIds);
    }

    public void reject(Viewer admin, long requestId, String comment) {
        requireAdmin(admin);
        OwnershipRequest request = pendingRequest(requestId);
        close(request, RequestState.REJECTED, admin, TextRules.requiredComment(comment));
    }

    public void withdraw(Viewer viewer, long requestId, String comment) {
        OwnershipRequest request = pendingRequest(requestId);
        if (!viewer.admin() && !viewer.id().equals(request.getRequesterId())) {
            throw Refusal.forbidden("Only the requester or an admin can withdraw a request.");
        }
        close(request, RequestState.WITHDRAWN, viewer, TextRules.optionalComment(comment));
    }

    private void close(OwnershipRequest request, RequestState state, Viewer actor, String comment) {
        requestOutcomes.save(new RequestOutcome(request, state, actor.id(), actor.displayName(), comment, null, clock.instant()));
    }

    private Optional<CounterpartyDecision> standingRejection(long requestId) {
        List<CounterpartyDecision> decisionsInOrder = counterpartyDecisions.findByRequestIdOrderByIdAsc(requestId);
        return decisionsInOrder.isEmpty() ? Optional.empty()
                : Optional.of(decisionsInOrder.get(decisionsInOrder.size() - 1)).filter(decision -> decision.getDecision() == DecisionKind.REJECT);
    }

    private void requireOwnerUnchanged(OwnershipRequest request, Optional<TeamRef> currentOwner) {
        boolean sameOwner = currentOwner.map(TeamRef::id).equals(Optional.ofNullable(request.getOwnerTeamId()));
        if (!sameOwner) {
            throw Refusal.conflict("The owner of " + request.getCluster() + "/" + request.getTopic()
                    + " changed since the request was filed; file a new request.");
        }
    }

    private OwnershipRequest pendingRequest(long requestId) {
        OwnershipRequest request = ownershipRequests.findById(requestId)
                .orElseThrow(() -> Refusal.notFound("There is no request " + requestId + "."));
        if (requestOutcomes.findByRequestId(requestId).isPresent()) {
            throw Refusal.conflict("Request " + requestId + " is already treated.");
        }
        return request;
    }

    private static void requireAdmin(Viewer viewer) {
        if (!viewer.admin()) {
            throw Refusal.forbidden("Only admins can decide a request.");
        }
    }
}
