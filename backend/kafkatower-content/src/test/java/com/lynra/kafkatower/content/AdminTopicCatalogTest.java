package com.lynra.kafkatower.content;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.DescribeLogDirsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.clients.admin.LogDirDescription;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.errors.ClusterAuthorizationException;
import org.apache.kafka.common.internals.KafkaFutureImpl;
import org.apache.kafka.clients.admin.ReplicaInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminTopicCatalogTest {

    private final AdminClient admin = mock(AdminClient.class);
    private final AdminTopicCatalog catalog = new AdminTopicCatalog(Map.of("prod", admin));

    private void topicHasId(Uuid id) {
        DescribeTopicsResult result = mock(DescribeTopicsResult.class);
        when(result.topicNameValues()).thenReturn(Map.of("orders",
                KafkaFuture.completedFuture(new TopicDescription("orders", false, List.of(), Set.of(), id))));
        when(admin.describeTopics(List.of("orders"))).thenReturn(result);
    }

    private void logDirs(Map<Integer, Map<String, LogDirDescription>> perBroker) {
        DescribeClusterResult cluster = mock(DescribeClusterResult.class);
        when(cluster.nodes()).thenReturn(KafkaFuture.completedFuture(
                perBroker.keySet().stream().sorted().map(id -> new Node(id, "b" + id, 9092)).toList()));
        when(admin.describeCluster()).thenReturn(cluster);
        DescribeLogDirsResult result = mock(DescribeLogDirsResult.class);
        when(result.allDescriptions()).thenReturn(KafkaFuture.completedFuture(perBroker));
        when(admin.describeLogDirs(perBroker.keySet().stream().sorted().toList())).thenReturn(result);
    }

    private static LogDirDescription dir(Map<TopicPartition, Long> sizes) {
        Map<TopicPartition, ReplicaInfo> replicas = new java.util.HashMap<>();
        sizes.forEach((tp, size) -> replicas.put(tp, new ReplicaInfo(size, 0, false)));
        return new LogDirDescription(null, replicas);
    }

    @Test
    void topicIdComesFromTheBrokers() {
        Uuid id = Uuid.randomUuid();
        topicHasId(id);

        assertEquals(Optional.of(id), catalog.topicId("prod", "orders"));
    }

    @Test
    void aTopicWithoutARealIdHasNone() {
        topicHasId(Uuid.ZERO_UUID);

        assertTrue(catalog.topicId("prod", "orders").isEmpty());
    }

    @Test
    void anUnknownClusterHasNoTopicIdOrSize() {
        assertTrue(catalog.topicId("elsewhere", "orders").isEmpty());
        assertTrue(catalog.sizeBytes("elsewhere", "orders").isEmpty());
    }

    @Test
    void aFailedLookupHasNoTopicId() {
        KafkaFutureImpl<TopicDescription> failed = new KafkaFutureImpl<>();
        failed.completeExceptionally(new ClusterAuthorizationException("denied"));
        DescribeTopicsResult result = mock(DescribeTopicsResult.class);
        when(result.topicNameValues()).thenReturn(Map.of("orders", failed));
        when(admin.describeTopics(List.of("orders"))).thenReturn(result);

        assertTrue(catalog.topicId("prod", "orders").isEmpty());
    }

    @Test
    void topicNamesListTheTopicsOfTheCluster() {
        ListTopicsResult result = mock(ListTopicsResult.class);
        when(result.names()).thenReturn(KafkaFuture.completedFuture(Set.of("orders", "payments")));
        when(admin.listTopics()).thenReturn(result);

        assertEquals(Optional.of(Set.of("orders", "payments")), catalog.topicNames("prod"));
    }

    @Test
    void topicNamesAreUnknownForAnUnknownClusterOrAFailedListing() {
        KafkaFutureImpl<Set<String>> failed = new KafkaFutureImpl<>();
        failed.completeExceptionally(new ClusterAuthorizationException("denied"));
        ListTopicsResult result = mock(ListTopicsResult.class);
        when(result.names()).thenReturn(failed);
        when(admin.listTopics()).thenReturn(result);

        assertTrue(catalog.topicNames("prod").isEmpty());
        assertTrue(catalog.topicNames("elsewhere").isEmpty());
    }

    @Test
    void sizeCountsTheLargestReplicaOfEachPartitionOnce() {
        TopicPartition p0 = new TopicPartition("orders", 0);
        TopicPartition p1 = new TopicPartition("orders", 1);
        TopicPartition other = new TopicPartition("payments", 0);
        logDirs(Map.of(
                1, Map.of("/data", dir(Map.of(p0, 100L, p1, 40L, other, 9_000L))),
                2, Map.of("/data", dir(Map.of(p0, 90L, p1, 50L)))));

        assertEquals(OptionalLong.of(150), catalog.sizeBytes("prod", "orders"));
    }

    @Test
    void sizeIsUnknownWhenTheTopicHasNoReplicaOnAnyBroker() {
        logDirs(Map.of(1, Map.of("/data", dir(Map.of(new TopicPartition("payments", 0), 5L)))));

        assertTrue(catalog.sizeBytes("prod", "orders").isEmpty());
    }

    @Test
    void sizeIsUnknownWhenTheBrokersDenyReadingLogDirs() {
        DescribeClusterResult cluster = mock(DescribeClusterResult.class);
        when(cluster.nodes()).thenReturn(KafkaFuture.completedFuture(List.of(new Node(1, "b1", 9092))));
        when(admin.describeCluster()).thenReturn(cluster);
        KafkaFutureImpl<Map<Integer, Map<String, LogDirDescription>>> denied = new KafkaFutureImpl<>();
        denied.completeExceptionally(new ClusterAuthorizationException("denied"));
        DescribeLogDirsResult result = mock(DescribeLogDirsResult.class);
        when(result.allDescriptions()).thenReturn(denied);
        when(admin.describeLogDirs(List.of(1))).thenReturn(result);

        assertTrue(catalog.sizeBytes("prod", "orders").isEmpty());
    }
}
