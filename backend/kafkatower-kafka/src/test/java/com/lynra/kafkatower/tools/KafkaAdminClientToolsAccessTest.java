package com.lynra.kafkatower.tools;

import com.lynra.kafkatower.access.AssistantCaller;
import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.kafka.GroupInfo;
import com.lynra.kafkatower.kafka.GroupService;
import com.lynra.kafkatower.offload.collections.InMemoryCollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DescribeAclsResult;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.common.acl.AccessControlEntry;
import org.apache.kafka.common.acl.AclBinding;
import org.apache.kafka.common.acl.AclOperation;
import org.apache.kafka.common.acl.AclPermissionType;
import org.apache.kafka.common.resource.PatternType;
import org.apache.kafka.common.resource.ResourcePattern;
import org.apache.kafka.common.resource.ResourceType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.lynra.kafkatower.testsupport.AdminClientTestSupport.completed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class KafkaAdminClientToolsAccessTest {

    private static final String CLUSTER = "test-cluster";

    private final AdminClient adminClient = mock(AdminClient.class);
    private final GroupService groupService = mock(GroupService.class);
    private final Authentication alice = new TestingAuthenticationToken("alice", "n");
    private KafkaAdminClientTools tools;

    @BeforeEach
    void setUp() {
        TopicAccess onlyOrders = new TopicAccess() {
            @Override
            public boolean canAccess(Authentication user, String cluster, String topic) {
                return user == alice && topic.equals("orders");
            }

            @Override
            public boolean isUnrestricted(Authentication user) {
                return false;
            }
        };
        tools = new KafkaAdminClientTools(Map.of(CLUSTER, adminClient), groupService,
                new OffloadingListPresenter(new InMemoryCollectionStore(600, 200_000), new OffloadRecorder(), 5), onlyOrders);
        AssistantCaller.register(alice);
    }

    @AfterEach
    void clearCaller() {
        AssistantCaller.clear();
    }

    @Test
    void listTopicsLeavesOutTopicsTheCallerCannotAccess() {
        ListTopicsResult result = mock(ListTopicsResult.class);
        when(result.names()).thenReturn(completed(Set.of("orders", "secret")));
        when(adminClient.listTopics()).thenReturn(result);

        String output = tools.listTopics(CLUSTER, ".*");

        assertThat(output).contains("orders").doesNotContain("secret");
    }

    @Test
    void anInaccessibleTopicIsAnsweredLikeAMissingOneWithoutAskingTheCluster() {
        assertThat(tools.describeTopic(CLUSTER, "secret")).isEqualTo("Topic 'secret' not found in cluster '" + CLUSTER + "'.");
        assertThat(tools.describeTopicConfigs(CLUSTER, "secret")).contains("not found");
        assertThat(tools.listTopicPartitions(CLUSTER, "secret")).contains("not found");
        assertThat(tools.listAclsForTopic(CLUSTER, "secret")).contains("No ACLs found for topic 'secret'");
        verifyNoInteractions(adminClient);
    }

    @Test
    void aCallerWithoutIdentityGetsNothing() {
        AssistantCaller.clear();

        assertThat(tools.describeTopic(CLUSTER, "orders")).contains("not found");
    }

    @Test
    void consumerGroupToolsHideInaccessibleTopics() {
        GroupInfo group = new GroupInfo("g", "Stable", "b1", "range",
                List.of(new GroupInfo.MemberInfo("m", "client", "host", List.of("orders-0", "secret-0"))),
                List.of(new GroupInfo.PartitionLag("orders", 0, 1, 3, 2), new GroupInfo.PartitionLag("secret", 0, 1, 99, 98)),
                List.of("secret-1"), 100);
        when(groupService.getGroupState("g", CLUSTER)).thenReturn(group);

        String described = tools.describeConsumerGroup(CLUSTER, "g");
        String offsets = tools.listConsumerGroupOffsets(CLUSTER, "g");

        assertThat(described).contains("orders-0").doesNotContain("secret");
        assertThat(offsets).contains("orders").contains("total lag (sum across committed partitions): 2").doesNotContain("secret");
    }

    @Test
    void aclsOfAPrincipalKeepOnlyBindingsOfAccessibleTopics() throws Exception {
        ListTopicsResult topics = mock(ListTopicsResult.class);
        when(topics.names()).thenReturn(completed(Set.of("orders", "secret")));
        when(adminClient.listTopics()).thenReturn(topics);
        DescribeAclsResult acls = mock(DescribeAclsResult.class);
        when(acls.values()).thenReturn(completed(List.of(
                binding(ResourceType.TOPIC, "orders", PatternType.LITERAL),
                binding(ResourceType.TOPIC, "secret", PatternType.LITERAL),
                binding(ResourceType.TOPIC, "sec", PatternType.PREFIXED),
                binding(ResourceType.TOPIC, "ord", PatternType.PREFIXED),
                binding(ResourceType.GROUP, "g1", PatternType.LITERAL))));
        when(adminClient.describeAcls(any())).thenReturn(acls);

        String output = tools.listAclsForPrincipal(CLUSTER, "User:bob");

        assertThat(output).contains("TOPIC:orders", "TOPIC:ord", "GROUP:g1")
                .doesNotContain("secret").doesNotContain("TOPIC:sec ");
    }

    private static AclBinding binding(ResourceType type, String name, PatternType patternType) {
        return new AclBinding(new ResourcePattern(type, name, patternType),
                new AccessControlEntry("User:bob", "*", AclOperation.READ, AclPermissionType.ALLOW));
    }
}
