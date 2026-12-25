package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.kafka.GroupService;
import com.lynra.kafkatower.service.AclTopicFilter;
import com.lynra.kafkatower.model.AclClusterStatus;
import com.lynra.kafkatower.model.AclUserSummaryLite;
import com.lynra.kafkatower.model.PrincipalDependencies;
import com.lynra.kafkatower.service.PrincipalDependencyBuilder;
import com.lynra.kafkatower.model.UserAclSummary;
import com.lynra.kafkatower.service.AclGraphStore;
import org.apache.kafka.clients.admin.AdminClient;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** Serves the in-memory ACL graph built by {@code AclGraphRefreshJob} — read-only, no live Kafka calls. */
@RestController
@RequestMapping("/api/registry")
public class AclRegistryController {

    private final AclGraphStore store;
    private final Map<String, AdminClient> kafkaAdminMap;
    private final GroupService groupService;
    private final AclTopicFilter topicFilter;

    public AclRegistryController(AclGraphStore store, Map<String, AdminClient> kafkaAdminMap, GroupService groupService,
                                 AclTopicFilter topicFilter) {
        this.store = store;
        this.kafkaAdminMap = kafkaAdminMap;
        this.groupService = groupService;
        this.topicFilter = topicFilter;
    }

    /** Every live, configured Kafka cluster ({@code kafka.clusters.*}) — the sole cluster source now that KADYC import is gone. */
    @GetMapping("/clusters")
    public List<String> listClusters() {
        return kafkaAdminMap.keySet().stream().sorted().toList();
    }

    @GetMapping("/acl-users")
    public ResponseEntity<List<AclUserSummaryLite>> listUsers(@RequestParam String clusterName, Authentication user) {
        Predicate<String> visible = topicFilter.visibleNames(user, clusterName);
        return store.get(clusterName)
                .map(g -> ResponseEntity.ok(
                        g.usersByPrincipal().values().stream()
                                .map(summary -> topicFilter.apply(visible, summary))
                                .map(AclUserSummaryLite::from)
                                .sorted(Comparator.comparing(AclUserSummaryLite::principal))
                                .toList()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/acl-users/detail")
    public ResponseEntity<UserAclSummary> getUser(@RequestParam String clusterName, @RequestParam String principal,
                                            Authentication user) {
        Predicate<String> visible = topicFilter.visibleNames(user, clusterName);
        return store.get(clusterName)
                .flatMap(g -> Optional.ofNullable(g.usersByPrincipal().get(principal)))
                .map(summary -> topicFilter.apply(visible, summary))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Principals linked to {@code principal} through shared topics — see {@link PrincipalDependencyBuilder}. */
    @GetMapping("/acl-users/dependencies")
    public ResponseEntity<PrincipalDependencies> dependencies(@RequestParam String clusterName, @RequestParam String principal,
                                                        Authentication user) {
        Predicate<String> visible = topicFilter.visibleNames(user, clusterName);
        return store.get(clusterName)
                .map(g -> PrincipalDependencyBuilder.build(g, principal))
                .map(dependencies -> topicFilter.apply(visible, dependencies))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/acl-users/status")
    public ResponseEntity<AclClusterStatus> status(@RequestParam String clusterName) {
        return store.get(clusterName)
                .map(g -> ResponseEntity.ok(new AclClusterStatus(g.clusterName(), g.builtAt(), g.usersByPrincipal().size(), g.error())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * The real, currently-existing consumer groups covered by one ACL group grant — LITERAL
     * matches the exact group ID, PREFIXED matches every group ID starting with it. Live, not
     * served from the cached ACL graph: an ACL grant can exist long before any group using it
     * does, or the group can come and go, so this always reflects what's on the broker right now.
     */
    @GetMapping("/acl-users/detail/groups")
    public List<GroupService.GroupSummary> groupsForGrant(
            @RequestParam String clusterName,
            @RequestParam String pattern,
            @RequestParam(defaultValue = "false") boolean prefixed) {
        return groupService.listGroupsWithState(clusterName).stream()
                .filter(g -> prefixed ? g.groupId().startsWith(pattern) : g.groupId().equals(pattern))
                .sorted(Comparator.comparing(GroupService.GroupSummary::groupId))
                .toList();
    }
}
