package com.lynra.kafkatower.content;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.LogDirDescription;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.Uuid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** {@link TopicCatalog} backed by the per-cluster AdminClients the application already holds. */
@Component
public class AdminTopicCatalog implements TopicCatalog {

    private static final Logger log = LoggerFactory.getLogger(AdminTopicCatalog.class);
    private static final long TIMEOUT_SECONDS = 5;

    private final Map<String, AdminClient> adminClients;

    public AdminTopicCatalog(Map<String, AdminClient> kafkaAdminMap) {
        this.adminClients = kafkaAdminMap;
    }

    @Override
    public Optional<Uuid> topicId(String cluster, String topic) {
        AdminClient admin = adminClients.get(cluster);
        if (admin == null) {
            return Optional.empty();
        }
        try {
            Uuid id = admin.describeTopics(List.of(topic)).topicNameValues().get(topic)
                    .get(TIMEOUT_SECONDS, TimeUnit.SECONDS).topicId();
            return Uuid.ZERO_UUID.equals(id) ? Optional.empty() : Optional.ofNullable(id);
        } catch (Exception e) {
            return unavailable("topic id", cluster, topic, e, Optional.empty());
        }
    }

    @Override
    public Optional<Set<String>> topicNames(String cluster) {
        AdminClient admin = adminClients.get(cluster);
        if (admin == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(admin.listTopics().names().get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } catch (Exception e) {
            return unavailable("topic names", cluster, "*", e, Optional.empty());
        }
    }

    @Override
    public OptionalLong sizeBytes(String cluster, String topic) {
        AdminClient admin = adminClients.get(cluster);
        if (admin == null) {
            return OptionalLong.empty();
        }
        try {
            List<Integer> brokerIds = admin.describeCluster().nodes().get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .stream().map(Node::id).toList();
            Collection<Map<String, LogDirDescription>> logDirs = admin.describeLogDirs(brokerIds).allDescriptions()
                    .get(TIMEOUT_SECONDS, TimeUnit.SECONDS).values();
            return logicalSize(logDirs, topic);
        } catch (Exception e) {
            return unavailable("topic size", cluster, topic, e, OptionalLong.empty());
        }
    }

    private static OptionalLong logicalSize(Collection<Map<String, LogDirDescription>> logDirs, String topic) {
        Map<Integer, Long> largestReplica = new HashMap<>();
        logDirs.stream().flatMap(dirs -> dirs.values().stream())
                .forEach(dir -> dir.replicaInfos().forEach((partition, replica) -> {
                    if (partition.topic().equals(topic)) {
                        largestReplica.merge(partition.partition(), replica.size(), Math::max);
                    }
                }));
        return largestReplica.isEmpty()
                ? OptionalLong.empty()
                : OptionalLong.of(largestReplica.values().stream().mapToLong(Long::longValue).sum());
    }

    private static <T> T unavailable(String what, String cluster, String topic, Exception e, T fallback) {
        if (e instanceof InterruptedException) {
            Thread.currentThread().interrupt();
        }
        log.debug("Could not read the {} of {}/{}: {}", what, cluster, topic, e.toString());
        return fallback;
    }
}
