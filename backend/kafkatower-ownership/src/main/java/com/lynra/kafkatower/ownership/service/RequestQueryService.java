package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.domain.RequestOutcomeRepository;
import com.lynra.kafkatower.ownership.view.OwnerView;
import com.lynra.kafkatower.ownership.view.RequestCounters;
import com.lynra.kafkatower.ownership.view.RequestDetail;
import com.lynra.kafkatower.ownership.view.RequestDetail.SiblingView;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** Reads of requests and owners, always scoped to what the viewer may see. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class RequestQueryService {

    private final OwnershipRequestRepository requests;
    private final RequestOutcomeRepository outcomes;
    private final RequestViewAssembler assembler;
    private final OwnershipNotifier notifier;
    private final OwnershipLookup lookup;
    private final ReadTransaction readTransaction;
    private final PendingTopicChecker topicChecker;

    public RequestQueryService(OwnershipRequestRepository requests, RequestOutcomeRepository outcomes,
                               RequestViewAssembler assembler, OwnershipNotifier notifier, OwnershipLookup lookup,
                               ReadTransaction readTransaction, PendingTopicChecker topicChecker) {
        this.requests = requests;
        this.outcomes = outcomes;
        this.assembler = assembler;
        this.notifier = notifier;
        this.lookup = lookup;
        this.readTransaction = readTransaction;
        this.topicChecker = topicChecker;
    }

    /** Pending requests, oldest first: every one for an admin, else those where one of the viewer's teams takes part. */
    public List<RequestView> pending(Viewer viewer, boolean waitingForMeOnly) {
        List<RequestView> views = readTransaction.call(() -> {
            List<OwnershipRequest> visible = viewer.admin() ? requests.findPending()
                    : viewer.teamIds().isEmpty() ? List.of() : requests.findPendingInvolving(viewer.teamIds());
            return assembler.views(viewer, visible);
        });
        return topicChecker.check(views.stream().filter(requestView -> !waitingForMeOnly || requestView.waitingForMe()).toList());
    }

    public RequestCounters counters(Viewer viewer) {
        return notifier.countersFor(viewer);
    }

    public RequestDetail detail(Viewer viewer, long requestId) {
        RequestDetail detail = readTransaction.call(() -> {
            OwnershipRequest request = visibleRequest(viewer, requestId);
            RequestView view = assembler.views(viewer, List.of(request)).get(0);
            return new RequestDetail(view, assembler.positions(requestId), siblings(viewer, request),
                    superseded(viewer, request));
        });
        RequestView checked = topicChecker.check(List.of(detail.request())).get(0);
        return new RequestDetail(checked, detail.counterpartyDecisions(), detail.batchSiblings(), detail.supersededRequests());
    }

    /** The other pending requests on the same topic: what the admin compares, and what approving this one would close. */
    public List<RequestView> competitorsOf(Viewer admin, long requestId) {
        List<RequestView> views = readTransaction.call(() -> {
            OwnershipRequest request = visibleRequest(admin, requestId);
            List<OwnershipRequest> others = requests.findPendingOnTopic(request.getCluster(), request.getTopic()).stream()
                    .filter(pendingRequest -> !pendingRequest.getId().equals(requestId)).toList();
            return assembler.views(admin, others);
        });
        return topicChecker.check(views);
    }

    public Optional<OwnerView> ownerOf(TopicKey topic) {
        return lookup.ownerOf(topic).map(OwnerView::of);
    }

    /** The owners of a cluster, optionally of one team or of the viewer's own teams. */
    public List<OwnerView> owners(Viewer viewer, String cluster, Long teamId, boolean mine) {
        return lookup.ownershipsIn(cluster).stream()
                .filter(ownership -> teamId == null || ownership.owner().id() == teamId)
                .filter(ownership -> !mine || viewer.isMemberOf(ownership.owner().id()))
                .map(OwnerView::of).toList();
    }

    private OwnershipRequest visibleRequest(Viewer viewer, long requestId) {
        return requests.findById(requestId).filter(request -> RequestViewAssembler.canSee(viewer, request))
                .orElseThrow(() -> Refusal.notFound("There is no request " + requestId + "."));
    }

    private List<SiblingView> siblings(Viewer viewer, OwnershipRequest request) {
        if (request.getBatchId() == null) {
            return List.of();
        }
        return sibling(viewer, requests.findByBatchIdOrderByIdAsc(request.getBatchId()).stream()
                .filter(sibling -> !sibling.getId().equals(request.getId())).toList());
    }

    private List<SiblingView> superseded(Viewer viewer, OwnershipRequest winner) {
        List<Long> ids = outcomes.findBySupersededByRequestId(winner.getId()).stream()
                .map(RequestOutcome::getRequest).map(OwnershipRequest::getId).toList();
        return sibling(viewer, requests.findAllById(ids));
    }

    private List<SiblingView> sibling(Viewer viewer, List<OwnershipRequest> related) {
        List<OwnershipRequest> visible = related.stream().filter(request -> RequestViewAssembler.canSee(viewer, request)).toList();
        return assembler.views(viewer, visible).stream()
                .map(view -> new SiblingView(view.id(), view.cluster() + "/" + view.topic(), view.state().name())).toList();
    }
}
