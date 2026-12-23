package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.RequestOutcomeRepository;
import com.lynra.kafkatower.ownership.view.ItemResult;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Consumer;

/**
 * Decides every pending request of a batch with the same per-request rules. A request that cannot be
 * decided (a rejection blocks it, the topic vanished, the user is not of the counterparty team) is
 * reported as failed on its own; the rest go through. Only requests the viewer may see are touched or reported.
 */
@Service
@ConditionalOnTopicOwnershipEnabled
public class BatchDecisionService {

    private final OwnershipRequestRepository ownershipRequests;
    private final RequestOutcomeRepository requestOutcomes;
    private final RequestDecisionService requestDecisionService;
    private final PerItemTransaction perItemTransaction;

    public BatchDecisionService(OwnershipRequestRepository ownershipRequests, RequestOutcomeRepository requestOutcomes,
                                RequestDecisionService requestDecisionService, PerItemTransaction perItemTransaction) {
        this.ownershipRequests = ownershipRequests;
        this.requestOutcomes = requestOutcomes;
        this.requestDecisionService = requestDecisionService;
        this.perItemTransaction = perItemTransaction;
    }

    public List<ItemResult> approveAll(Viewer admin, String batchId, String comment) {
        return eachPending(admin, batchId, request -> requestDecisionService.approve(admin, request.getId(), comment));
    }

    public List<ItemResult> rejectAll(Viewer admin, String batchId, String comment) {
        return eachPending(admin, batchId, request -> requestDecisionService.reject(admin, request.getId(), comment));
    }

    public List<ItemResult> decideAllAsCounterparty(Viewer viewer, String batchId, DecisionKind kind, String comment) {
        return eachPending(viewer, batchId, request -> requestDecisionService.decideAsCounterparty(viewer, request.getId(), kind, comment));
    }

    private List<ItemResult> eachPending(Viewer viewer, String batchId, Consumer<OwnershipRequest> decideRequest) {
        List<OwnershipRequest> batchRequests = ownershipRequests.findByBatchIdOrderByIdAsc(batchId).stream()
                .filter(request -> RequestViewAssembler.canSee(viewer, request)).toList();
        if (batchRequests.isEmpty()) {
            throw Refusal.notFound("There is no batch " + batchId + ".");
        }
        List<Long> treatedRequestIds = requestOutcomes.findByRequestIdIn(batchRequests.stream().map(OwnershipRequest::getId).toList()).stream()
                .map(outcome -> outcome.getRequest().getId()).toList();
        return batchRequests.stream().filter(request -> !treatedRequestIds.contains(request.getId()))
                .map(request -> perItemTransaction.run(request.getId(), request.getCluster(), request.getTopic(), () -> decideRequest.accept(request))).toList();
    }
}
