package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.service.BatchDecisionService;
import com.lynra.kafkatower.ownership.service.CreateRequestCommand;
import com.lynra.kafkatower.ownership.service.RequestCreationService;
import com.lynra.kafkatower.ownership.service.RequestDecisionService;
import com.lynra.kafkatower.ownership.service.RequestQueryService;
import com.lynra.kafkatower.ownership.service.TeamService;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import com.lynra.kafkatower.ownership.view.ItemResult;
import com.lynra.kafkatower.ownership.view.OwnerView;
import com.lynra.kafkatower.ownership.view.RequestCounters;
import com.lynra.kafkatower.ownership.view.RequestDetail;
import com.lynra.kafkatower.ownership.view.RequestView;
import com.lynra.kafkatower.ownership.view.TeamOption;
import com.lynra.kafkatower.ownership.view.TeamView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** What every signed-in user does with ownership: see owners, file requests, state their team's position. */
@RestController
@ConditionalOnTopicOwnershipEnabled
@RequestMapping("/api/ownership")
public class OwnershipController {

    private final ViewerResolver viewerResolver;
    private final TeamService teamService;
    private final RequestQueryService requestQueryService;
    private final RequestCreationService requestCreationService;
    private final RequestDecisionService requestDecisionService;
    private final BatchDecisionService batchDecisionService;

    public OwnershipController(ViewerResolver viewerResolver, TeamService teamService, RequestQueryService requestQueryService,
                               RequestCreationService requestCreationService, RequestDecisionService requestDecisionService,
                               BatchDecisionService batchDecisionService) {
        this.viewerResolver = viewerResolver;
        this.teamService = teamService;
        this.requestQueryService = requestQueryService;
        this.requestCreationService = requestCreationService;
        this.requestDecisionService = requestDecisionService;
        this.batchDecisionService = batchDecisionService;
    }

    @GetMapping("/teams")
    public List<TeamView> myTeams(Authentication authentication) {
        return teamService.of(viewerResolver.resolve(authentication));
    }

    @GetMapping("/team-options")
    public List<TeamOption> teamOptions(@RequestParam(defaultValue = "false") boolean includeDeleted) {
        return teamService.options(includeDeleted);
    }

    @GetMapping("/owners")
    public List<OwnerView> owners(Authentication authentication, @RequestParam String cluster,
                                  @RequestParam(required = false) Long teamId,
                                  @RequestParam(name = "mine", defaultValue = "false") boolean onlyMyTeams) {
        return requestQueryService.owners(viewerResolver.resolve(authentication), cluster, teamId, onlyMyTeams);
    }

    @GetMapping("/owners/topic")
    public OwnerView ownerOfTopic(@RequestParam String cluster, @RequestParam String topic) {
        return requestQueryService.ownerOf(new TopicKey(cluster, topic))
                .orElseThrow(() -> Refusal.notFound("The topic has no owner."));
    }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public List<Long> create(Authentication authentication, @RequestBody RequestBodies.CreateRequest requestBody) {
        Viewer viewer = viewerResolver.resolve(authentication);
        CreateRequestCommand command = new CreateRequestCommand(requestBody.type(), requestBody.teamId(), requestBody.receivingTeamId(),
                requestBody.topics().toSelection(), requestBody.reason());
        return requestCreationService.create(viewer, command).stream().map(OwnershipRequest::getId).toList();
    }

    @GetMapping("/requests")
    public List<RequestView> pending(Authentication authentication,
                                     @RequestParam(defaultValue = "false") boolean waitingForMe) {
        return requestQueryService.pending(viewerResolver.resolve(authentication), waitingForMe);
    }

    @GetMapping("/requests/counters")
    public RequestCounters counters(Authentication authentication) {
        return requestQueryService.counters(viewerResolver.resolve(authentication));
    }

    @GetMapping("/requests/{requestId}")
    public RequestDetail detail(Authentication authentication, @PathVariable long requestId) {
        return requestQueryService.detail(viewerResolver.resolve(authentication), requestId);
    }

    @PostMapping("/requests/{requestId}/decisions")
    public void decide(Authentication authentication, @PathVariable long requestId, @RequestBody RequestBodies.Decision requestBody) {
        requestDecisionService.decideAsCounterparty(viewerResolver.resolve(authentication), requestId, requestBody.decision(), requestBody.comment());
    }

    @PostMapping("/requests/{requestId}/withdrawals")
    public void withdraw(Authentication authentication, @PathVariable long requestId,
                         @RequestBody(required = false) RequestBodies.Comment requestBody) {
        requestDecisionService.withdraw(viewerResolver.resolve(authentication), requestId, requestBody == null ? null : requestBody.comment());
    }

    @PostMapping("/batches/{batchId}/decisions")
    public List<ItemResult> decideBatch(Authentication authentication, @PathVariable String batchId,
                                        @RequestBody RequestBodies.Decision requestBody) {
        return batchDecisionService.decideAllAsCounterparty(viewerResolver.resolve(authentication), batchId, requestBody.decision(), requestBody.comment());
    }
}
