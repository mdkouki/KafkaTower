package com.lynra.kafkatower;

import com.lynra.kafkatower.access.AssistantCaller;
import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.controller.AclRegistryController;
import com.lynra.kafkatower.controller.TopicController;
import com.lynra.kafkatower.kafka.GroupInfo;
import com.lynra.kafkatower.kafka.GroupService;
import com.lynra.kafkatower.model.AclGroupGrant;
import com.lynra.kafkatower.model.AclUserSummaryLite;
import com.lynra.kafkatower.model.ClusterAclGraph;
import com.lynra.kafkatower.model.ClusterTopicGraph;
import com.lynra.kafkatower.model.PrincipalDependencies;
import com.lynra.kafkatower.model.TopicDetail;
import com.lynra.kafkatower.model.TopicGroupLag;
import com.lynra.kafkatower.model.TopicSummaryLite;
import com.lynra.kafkatower.model.UserAclSummary;
import com.lynra.kafkatower.offload.collections.InMemoryCollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import com.lynra.kafkatower.service.AclGraphStore;
import com.lynra.kafkatower.service.AclTopicFilter;
import com.lynra.kafkatower.service.TopicGraphStore;
import com.lynra.kafkatower.service.TopicGroupLagService;
import com.lynra.kafkatower.tools.RegistryQueryTools;
import org.apache.kafka.clients.admin.AdminClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** A user whose teams own only {@code orders.events} on cluster {@code prod}; an admin is unrestricted. */
class RestrictedTopicAccessTest {

    private static final String CLUSTER = "prod";

    private final Authentication alice = new TestingAuthenticationToken("alice", "n");
    private final Authentication admin = new TestingAuthenticationToken("root", "n");
    private final TopicAccess access = new TopicAccess() {
        @Override
        public boolean canAccess(Authentication user, String cluster, String topic) {
            return user == admin || (user == alice && topic.equals("orders.events"));
        }

        @Override
        public boolean isUnrestricted(Authentication user) {
            return user == admin;
        }
    };

    private final TopicGraphStore topicStore = new TopicGraphStore();
    private final AclGraphStore aclStore = new AclGraphStore();
    private final GroupService groupService = mock(GroupService.class);
    private final AclTopicFilter aclFilter = new AclTopicFilter(access, topicStore);
    private TopicController topics;
    private AclRegistryController acls;
    private RegistryQueryTools tools;

    @BeforeEach
    void setUp() {
        topicStore.put(new ClusterTopicGraph(CLUSTER, Map.of(
                "orders.events", topic("orders.events"),
                "orders.dlq", topic("orders.dlq"),
                "hr.payroll", topic("hr.payroll")), Instant.now(), null));
        aclStore.put(new ClusterAclGraph(CLUSTER, Map.of(
                "User:alice", user("User:alice", List.of("orders.events", "hr.payroll"), List.of("orders.*", "hr.*")),
                "User:bob", user("User:bob", List.of("hr.payroll"), List.of("orders.events")),
                "User:carol", user("User:carol", List.of("orders.events"), List.of("hr.payroll"))), Instant.now(), null));
        topics = new TopicController(topicStore, new TopicGroupLagService(groupService), access);
        acls = new AclRegistryController(aclStore, Map.of(CLUSTER, mock(AdminClient.class)), groupService, aclFilter);
        tools = new RegistryQueryTools(topicStore, aclStore, new TopicGroupLagService(groupService),
                new OffloadingListPresenter(new InMemoryCollectionStore(600, 200_000), new OffloadRecorder(), 5), access, aclFilter);
    }

    @AfterEach
    void clearCaller() {
        AssistantCaller.clear();
    }

    private static TopicDetail topic(String name) {
        return new TopicDetail(name, 1, 1, false, Map.of(), List.of(), List.of());
    }

    private static UserAclSummary user(String principal, List<String> consume, List<String> produce) {
        return new UserAclSummary(principal, consume, produce, List.of(new AclGroupGrant("grp", false)), List.of());
    }

    @Test
    void listingHoldsOnlyAccessibleTopicsAndAnAdminSeesAll() {
        assertThat(topics.listTopics(CLUSTER, alice).getBody()).extracting(TopicSummaryLite::name).containsExactly("orders.events");
        assertThat(topics.listTopics(CLUSTER, admin).getBody()).hasSize(3);
    }

    @Test
    void anUnknownClusterIsStill404() {
        assertThat(topics.listTopics("nowhere", alice).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void detailOfAnInaccessibleTopicIs404LikeAMissingOne() {
        assertThat(topics.getTopic(CLUSTER, "orders.events", alice).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(topics.getTopic(CLUSTER, "hr.payroll", alice).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(topics.getTopic(CLUSTER, "ghost", alice).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void statusCountsOnlyAccessibleTopics() {
        assertThat(topics.status(CLUSTER, alice).getBody().topicCount()).isEqualTo(1);
        assertThat(topics.status(CLUSTER, admin).getBody().topicCount()).isEqualTo(3);
    }

    @Test
    void groupsOfAnInaccessibleTopicAre404WithoutAskingTheBrokers() {
        ResponseEntity<List<TopicGroupLag>> response = topics.groupsForTopic(CLUSTER, "hr.payroll", alice);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(groupService);
    }

    @Test
    void groupsOfAnAccessibleTopicAreListed() {
        when(groupService.getAllGroupIds(CLUSTER)).thenReturn(List.of("g"));
        when(groupService.getGroupState("g", CLUSTER)).thenReturn(new GroupInfo("g", "Stable", null, null, List.of(),
                List.of(new GroupInfo.PartitionLag("orders.events", 0, 1, 4, 3)), List.of(), 3));

        assertThat(topics.groupsForTopic(CLUSTER, "orders.events", alice).getBody()).extracting(TopicGroupLag::groupId).containsExactly("g");
    }

    @Test
    void aclUserListCountsMatchTheFilteredLists() {
        List<AclUserSummaryLite> rows = acls.listUsers(CLUSTER, alice).getBody();

        assertThat(rows).extracting(AclUserSummaryLite::principal).containsExactly("User:alice", "User:bob", "User:carol");
        AclUserSummaryLite aliceRow = rows.get(0);
        assertThat(aliceRow.consumeTopicCount()).isEqualTo(1);
        assertThat(aliceRow.produceTopicCount()).isEqualTo(1);
        assertThat(aliceRow.consumerGroupCount()).isEqualTo(1);
        assertThat(rows.get(1).consumeTopicCount()).isZero();
    }

    @Test
    void aclDetailKeepsLiteralsOfAccessibleTopicsAndPatternsCoveringOne() {
        UserAclSummary detail = acls.getUser(CLUSTER, "User:alice", alice).getBody();

        assertThat(detail.consumeTopics()).containsExactly("orders.events");
        assertThat(detail.produceTopics()).containsExactly("orders.*");
        assertThat(detail.consumerGroups()).hasSize(1);
    }

    @Test
    void anAdminSeesTheAclDataUnchanged() {
        UserAclSummary detail = acls.getUser(CLUSTER, "User:alice", admin).getBody();

        assertThat(detail.consumeTopics()).containsExactly("orders.events", "hr.payroll");
        assertThat(detail.produceTopics()).containsExactly("orders.*", "hr.*");
    }

    @Test
    void dependenciesDropRelatedPrincipalsWhoseLinkingTopicsAreAllHidden() {
        PrincipalDependencies deps = acls.dependencies(CLUSTER, "User:alice", alice).getBody();

        assertThat(deps.upstream()).extracting(PrincipalDependencies.Related::principal).containsExactly("User:bob");
        assertThat(deps.upstream().get(0).topics()).containsExactly("orders.events");
        assertThat(deps.downstream()).extracting(PrincipalDependencies.Related::principal).containsExactly("User:carol");
        assertThat(deps.downstream().get(0).topics()).containsExactly("orders.events");
    }

    @Test
    void dependenciesWithOnlyHiddenLinksHaveNoRelatedPrincipals() {
        aclStore.put(new ClusterAclGraph(CLUSTER, Map.of(
                "User:dave", user("User:dave", List.of("hr.payroll"), List.of()),
                "User:erin", user("User:erin", List.of(), List.of("hr.payroll"))), Instant.now(), null));

        PrincipalDependencies deps = acls.dependencies(CLUSTER, "User:dave", alice).getBody();

        assertThat(deps.upstream()).isEmpty();
        assertThat(deps.downstream()).isEmpty();
    }

    @Test
    void assistantToolsHideInaccessibleTopics() {
        AssistantCaller.register(alice);

        assertThat(tools.findTopics(CLUSTER, ".*")).contains("orders.events").doesNotContain("hr.payroll").doesNotContain("orders.dlq");
        assertThat(tools.whoUsesTopic(CLUSTER, "hr.payroll")).isEqualTo(tools.whoUsesTopic(CLUSTER, "ghost").replace("ghost", "hr.payroll"));
        assertThat(tools.describePrincipal(CLUSTER, "User:alice")).doesNotContain("hr.");
        assertThat(tools.principalDependencies(CLUSTER, "User:dave")).doesNotContain("hr.payroll");
    }

    @Test
    void consumerGroupToolForAnInaccessibleTopicDoesNotAskTheBrokers() {
        AssistantCaller.register(alice);

        assertThat(tools.topicConsumerGroups(CLUSTER, "hr.payroll")).contains("No consumer group has offsets");
        verifyNoInteractions(groupService);
    }

    @Test
    void assistantToolsAnswerAnAdminInFull() {
        AssistantCaller.register(admin);

        assertThat(tools.findTopics(CLUSTER, ".*")).contains("hr.payroll").contains("orders.dlq");
        assertThat(tools.describePrincipal(CLUSTER, "User:alice")).contains("hr.payroll");
    }

    @Test
    void aToolCallWithoutAnIdentityRevealsNoTopic() {
        assertThat(tools.findTopics(CLUSTER, ".*")).doesNotContain("orders.events");
        assertThat(Set.of(tools.whoUsesTopic(CLUSTER, "orders.events"))).allMatch(text -> text.contains("not in the registry"));
    }
}
