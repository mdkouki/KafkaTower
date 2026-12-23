package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.service.AdminOwnershipService;
import com.lynra.kafkatower.ownership.service.ApprovalResult;
import com.lynra.kafkatower.ownership.service.BatchDecisionService;
import com.lynra.kafkatower.ownership.service.TopicOwnershipHistory;
import com.lynra.kafkatower.ownership.service.RequestDecisionService;
import com.lynra.kafkatower.ownership.service.RequestQueryService;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import com.lynra.kafkatower.ownership.view.AdminOwnerView;
import com.lynra.kafkatower.ownership.view.HistoryEntryView;
import com.lynra.kafkatower.ownership.view.ItemResult;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Admin-only decisions, direct ownership changes and topic history; the role is enforced by {@code /api/admin/**}. */
@RestController
@ConditionalOnTopicOwnershipEnabled
@RequestMapping("/api/admin/ownership")
public class OwnershipAdminController {

    private final ViewerResolver viewerResolver;
    private final RequestQueryService requestQueryService;
    private final RequestDecisionService requestDecisionService;
    private final BatchDecisionService batchDecisionService;
    private final AdminOwnershipService adminOwnershipService;
    private final TopicOwnershipHistory ownershipHistory;

    public OwnershipAdminController(ViewerResolver viewerResolver, RequestQueryService requestQueryService, RequestDecisionService requestDecisionService,
                                    BatchDecisionService batchDecisionService, AdminOwnershipService adminOwnershipService, TopicOwnershipHistory ownershipHistory) {
        this.viewerResolver = viewerResolver;
        this.requestQueryService = requestQueryService;
        this.requestDecisionService = requestDecisionService;
        this.batchDecisionService = batchDecisionService;
        this.adminOwnershipService = adminOwnershipService;
        this.ownershipHistory = ownershipHistory;
    }

    @GetMapping("/requests/{requestId}/competitors")
    public List<RequestView> competitors(Authentication authentication, @PathVariable long requestId) {
        return requestQueryService.competitorsOf(viewerResolver.resolve(authentication), requestId);
    }

    @PostMapping("/requests/{requestId}/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApprovalResult decide(Authentication authentication, @PathVariable long requestId, @RequestBody RequestBodies.Decision requestBody) {
        Viewer admin = viewerResolver.resolve(authentication);
        if (requestBody.decision() == DecisionKind.APPROVE) {
            return requestDecisionService.approve(admin, requestId, requestBody.comment());
        }
        requestDecisionService.reject(admin, requestId, requestBody.comment());
        return new ApprovalResult(requestId, List.of());
    }

    @PostMapping("/batches/{batchId}/decisions")
    @ResponseStatus(HttpStatus.CREATED)
    public List<ItemResult> decideBatch(Authentication authentication, @PathVariable String batchId, @RequestBody RequestBodies.Decision requestBody) {
        Viewer admin = viewerResolver.resolve(authentication);
        if (requestBody.decision() == DecisionKind.APPROVE) {
            return batchDecisionService.approveAll(admin, batchId, requestBody.comment());
        }
        return batchDecisionService.rejectAll(admin, batchId, requestBody.comment());
    }

    @GetMapping("/owners")
    public List<AdminOwnerView> owners(@RequestParam String cluster) {
        return adminOwnershipService.ownersIn(cluster);
    }

    @PutMapping("/owners")
    public List<ItemResult> assign(Authentication authentication, @RequestBody RequestBodies.Assign requestBody) {
        return adminOwnershipService.assign(viewerResolver.resolve(authentication), requestBody.topics().toSelection(), requestBody.teamId(), requestBody.comment());
    }

    @DeleteMapping("/owners")
    public List<ItemResult> clear(Authentication authentication, @RequestBody RequestBodies.Clear requestBody) {
        return adminOwnershipService.clear(viewerResolver.resolve(authentication), requestBody.topics().toSelection(), requestBody.comment());
    }

    @DeleteMapping("/clusters/{cluster}/topics/{topic}/owner")
    public void purge(Authentication authentication, @PathVariable String cluster, @PathVariable String topic,
                      @RequestBody(required = false) RequestBodies.Comment requestBody) {
        adminOwnershipService.purge(viewerResolver.resolve(authentication), new TopicKey(cluster, topic), requestBody == null ? null : requestBody.comment());
    }

    @GetMapping("/history")
    public List<HistoryEntryView> history(@RequestParam String cluster, @RequestParam String topic) {
        return ownershipHistory.historyOf(new TopicKey(cluster, topic));
    }
}
