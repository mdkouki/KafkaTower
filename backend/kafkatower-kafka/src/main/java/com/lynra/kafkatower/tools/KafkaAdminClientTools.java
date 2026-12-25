package com.lynra.kafkatower.tools;

import com.embabel.agent.api.annotation.LlmTool;
import com.embabel.agent.api.annotation.EmbabelComponent;
import com.lynra.kafkatower.access.AclTopicNames;
import com.lynra.kafkatower.access.AssistantCaller;
import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.offload.ListPresenter;
import com.lynra.kafkatower.kafka.AdminClientErrors;
import com.lynra.kafkatower.kafka.GroupInfo;
import com.lynra.kafkatower.kafka.GroupLookupException;
import com.lynra.kafkatower.kafka.GroupService;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.acl.*;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.quota.ClientQuotaEntity;
import org.apache.kafka.common.quota.ClientQuotaFilter;
import org.apache.kafka.common.quota.ClientQuotaFilterComponent;
import org.apache.kafka.common.resource.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.lynra.kafkatower.utils.CachedTool;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Service
@EmbabelComponent
public class KafkaAdminClientTools {

    private static final Logger log = LoggerFactory.getLogger(KafkaAdminClientTools.class);
    private static final int TIMEOUT_SEC = 10;

    private static final String TOPIC_REGEX_REQUIRED_MESSAGE = """
            Rejected: no regex given. Call listTopics again with a non-empty Java regex.
            Derive it from the question, e.g. "^orders\\." for a prefix or "\\.dlq$" for a suffix.
            To list or count every topic, pass ".*".""";
    private static final String GROUP_REGEX_REQUIRED_MESSAGE = """
            Rejected: no regex given. Call listConsumerGroups again with a non-empty Java regex.
            Derive it from the question, e.g. "^orders-" for a prefix or "-dlq$" for a suffix.
            To list or count every group, pass ".*".""";

    private static final String UNDER_REPLICATED_MARKER = "[UNDER-REPLICATED]";
    private static final String CONTROLLER_MARKER = "[controller]";

    private final Map<String, AdminClient> kafkaAdminMap;
    private final GroupService groupService;
    private final ListPresenter presenter;
    private final TopicAccess topicAccess;

    public KafkaAdminClientTools(Map<String, AdminClient> kafkaAdminMap, GroupService groupService, ListPresenter presenter,
                                 TopicAccess topicAccess) {
        this.kafkaAdminMap = kafkaAdminMap;
        this.groupService = groupService;
        this.presenter = presenter;
        this.topicAccess = topicAccess;
    }

    private boolean mayAccess(String cluster, String topic) {
        return topicAccess.canAccess(AssistantCaller.current(), cluster, topic);
    }

    private Set<String> accessibleAmong(String cluster, Set<String> topics) {
        if (topicAccess.isUnrestricted(AssistantCaller.current())) return topics;
        return Set.copyOf(topicAccess.filter(AssistantCaller.current(), cluster, topics));
    }

    private static String topicNotFound(String cluster, String topic) {
        return "Topic '" + topic + "' not found in cluster '" + cluster + "'.";
    }

    private Collection<AclBinding> visibleBindings(String cluster, Collection<AclBinding> bindings) throws Exception {
        if (topicAccess.isUnrestricted(AssistantCaller.current())) return bindings;
        Predicate<String> visibleName = AclTopicNames.visibleFor(accessibleTopicNames(cluster));
        return bindings.stream()
                .filter(binding -> binding.pattern().resourceType() != ResourceType.TOPIC || visibleName.test(aclName(binding)))
                .toList();
    }

    private static String aclName(AclBinding binding) {
        boolean prefixed = binding.pattern().patternType() == PatternType.PREFIXED;
        return prefixed ? binding.pattern().name() + "*" : binding.pattern().name();
    }

    private Set<String> accessibleTopicNames(String cluster) throws Exception {
        return accessibleAmong(cluster, admin(cluster).listTopics().names().get(TIMEOUT_SEC, TimeUnit.SECONDS));
    }

    private GroupInfo visibleTo(String cluster, GroupInfo info) {
        if (info == null || topicAccess.isUnrestricted(AssistantCaller.current())) return info;
        Set<String> accessible = accessibleAmong(cluster, info.topicNames());
        return info.restrictedTo(accessible::contains);
    }

    private AdminClient admin(String cluster) {
        AdminClient client = kafkaAdminMap.get(cluster);
        if (client == null) throw new IllegalArgumentException("Unknown cluster: " + cluster);
        return client;
    }

    // -----------------------------------------------------------------------
    // Cluster & Brokers
    // -----------------------------------------------------------------------

    @LlmTool(description = "List all brokers in the cluster with their IDs, hosts, ports, and which is the controller. Always safe to call. Parameter clusterName: name of the Kafka cluster.")
    @CachedTool(ttlSeconds = 30)
    public String listBrokers(String clusterName) {
        try {
            DescribeClusterResult result = admin(clusterName).describeCluster();
            Collection<Node> nodes = result.nodes().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            Node controller = result.controller().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            List<String> rows = nodes.stream()
                    .map(node -> brokerRow(node, controller))
                    .toList();
            return presenter.block("Brokers in cluster '" + clusterName + "'", rows);
        } catch (Exception e) {
            log.error("listBrokers failed for cluster: {}", clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = "Describe the cluster: cluster ID, controller broker, and total broker count. Always safe to call. Parameter clusterName: name of the Kafka cluster.")
    @CachedTool(ttlSeconds = 30)
    public String describeCluster(String clusterName) {
        try {
            DescribeClusterResult result = admin(clusterName).describeCluster();
            String clusterId = result.clusterId().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            Node controller = result.controller().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            int brokerCount = result.nodes().get(TIMEOUT_SEC, TimeUnit.SECONDS).size();
            return "Cluster: " + clusterName +
                    "\n  cluster-id: " + clusterId +
                    "\n  controller: broker " + (controller != null ? controller.id() + " (" + controller.host() + ":" + controller.port() + ")" : "unknown") +
                    "\n  broker count: " + brokerCount + "\n";
        } catch (Exception e) {
            log.error("describeCluster failed for cluster: {}", clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = "Describe dynamic and non-default static configs for a specific broker (listeners, log dirs, thread counts, etc.). Parameter clusterName: name of the Kafka cluster. Parameter brokerId: broker ID (integer).")
    @CachedTool(ttlSeconds = 30)
    public String describeBrokerConfigs(String clusterName, int brokerId) {
        try {
            ConfigResource resource = new ConfigResource(ConfigResource.Type.BROKER, String.valueOf(brokerId));
            Map<ConfigResource, Config> configs = admin(clusterName)
                    .describeConfigs(List.of(resource))
                    .all().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            Config config = configs.get(resource);
            if (config == null) return "Broker " + brokerId + " not found in cluster '" + clusterName + "'.";
            List<String> rows = config.entries().stream()
                    .filter(e -> !e.isDefault() || e.source() == ConfigEntry.ConfigSource.DYNAMIC_BROKER_CONFIG)
                    .filter(e -> !isSensitiveConfig(e))
                    .sorted(Comparator.comparing(ConfigEntry::name))
                    .map(KafkaAdminClientTools::configRow)
                    .toList();
            return presenter.block("Broker " + brokerId + " configs", rows);
        } catch (Exception e) {
            log.error("describeBrokerConfigs failed for broker {} in cluster: {}", brokerId, clusterName, e);
            return errorMessage(e);
        }
    }

    // -----------------------------------------------------------------------
    // Topics
    // -----------------------------------------------------------------------

    @LlmTool(description = """
            List topic names in the cluster whose name matches a regex. A non-empty regex is
            REQUIRED — an empty regex is rejected with instructions to retry. Narrow the regex based
            on what the question is actually about; use ".*" only when the question asks for every
            topic or a total count.
            The regex is a Java regular expression applied unanchored (it matches anywhere in the
            name); anchor it yourself when needed, e.g. "^orders\\." for a prefix, "\\.dlq$" for a
            suffix, "^(orders|payments)\\..*" for several prefixes.
            Parameter clusterName: name of the Kafka cluster.
            Parameter regex: required, non-empty Java regex matched against topic names.
            """)
    @CachedTool(ttlSeconds = 30)
    public String listTopics(String clusterName, String regex) {
        if (regex == null || regex.isBlank()) {
            log.warn("listTopics rejected for cluster {}: no regex given", clusterName);
            return TOPIC_REGEX_REQUIRED_MESSAGE;
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            return "Invalid regex '" + regex + "': " + e.getDescription();
        }
        try {
            Set<String> allTopics = accessibleTopicNames(clusterName);
            List<String> filtered = allTopics.stream()
                    .filter(t -> pattern.matcher(t).find())
                    .sorted()
                    .collect(Collectors.toList());
            if (filtered.isEmpty())
                return "No topics found matching regex '" + regex + "' in cluster '" + clusterName + "'.";
            return presenter.block("Topics in '" + clusterName + "' matching regex '" + regex + "'", filtered);
        } catch (Exception e) {
            log.error("listTopics failed for cluster: {}", clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = """
            Describe a topic: partition count, leaders, replicas, and ISR per partition.
            Parameter clusterName: name of the Kafka cluster.
            Parameter topicName: topic name.
            """)
    @CachedTool(ttlSeconds = 30)
    public String describeTopic(String clusterName, String topicName) {
        if (!mayAccess(clusterName, topicName)) return topicNotFound(clusterName, topicName);
        try {
            Map<String, TopicDescription> desc = admin(clusterName)
                    .describeTopics(List.of(topicName))
                    .allTopicNames().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            TopicDescription topic = desc.get(topicName);
            if (topic == null) return topicNotFound(clusterName, topicName);

            List<TopicPartitionInfo> partitions = topic.partitions();
            long underReplicated = partitions.stream().filter(KafkaAdminClientTools::isUnderReplicated).count();
            List<String> rows = partitions.stream()
                    .map(KafkaAdminClientTools::partitionReplicationRow)
                    .toList();
            return "Topic: " + topicName
                    + "  partitions: " + partitions.size()
                    + "  internal: " + topic.isInternal()
                    + "  under-replicated: " + underReplicated
                    + "\n" + presenter.block("Partitions", rows);
        } catch (Exception e) {
            log.error("describeTopic failed for topic {} in cluster: {}", topicName, clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = "Describe topic-level config overrides: retention.ms, cleanup.policy, min.insync.replicas, etc. Parameter clusterName: name of the Kafka cluster. Parameter topicName: topic name.")
    @CachedTool(ttlSeconds = 30)
    public String describeTopicConfigs(String clusterName, String topicName) {
        if (!mayAccess(clusterName, topicName)) return topicNotFound(clusterName, topicName);
        try {
            ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topicName);
            Map<ConfigResource, Config> configs = admin(clusterName)
                    .describeConfigs(List.of(resource))
                    .all().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            Config config = configs.get(resource);
            if (config == null) return topicNotFound(clusterName, topicName);
            List<String> rows = config.entries().stream()
                    .filter(e -> e.source() == ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG || !e.isDefault())
                    .filter(e -> !isSensitiveConfig(e))
                    .sorted(Comparator.comparing(ConfigEntry::name))
                    .map(KafkaAdminClientTools::configRow)
                    .toList();
            return presenter.block("Configs for topic '" + topicName + "'", rows);
        } catch (Exception e) {
            log.error("describeTopicConfigs failed for topic {} in cluster: {}", topicName, clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = """
            Bulk config audit across many topics at once — use this instead of describeTopicConfigs
            when the question is about a global config check (e.g. "which topics have retention.ms
            under 1 day", "list topics with cleanup.policy=compact", "show min.insync.replicas for
            all topics starting with orders.").
            Matches topics whose name satisfies topicNamePattern: exact name, prefix, or regex
            (containing any of .* .+ [ ( ? + ^ $ is treated as a regex, matched fully against the
            topic name); pass "" or "*" to match every topic in the cluster.
            For each matching topic, only configs whose name satisfies configNamePattern are
            returned, using the same exact/prefix/regex rule; pass "" or "*" to return all
            non-default configs.
            At most maxTopics matching topics are described to bound broker load; the result says
            so when it was truncated — narrow topicNamePattern and re-run.
            Parameter clusterName: name of the Kafka cluster.
            Parameter topicNamePattern: topic name filter — exact name, prefix, or regex; "" or "*" for all topics.
            Parameter configNamePattern: config key filter — exact name, prefix, or regex; "" or "*" for all non-default configs.
            Parameter maxTopics: safety cap on number of matching topics to describe, e.g. 50.
            """)
    @CachedTool(ttlSeconds = 30)
    public String describeTopicConfigsBulk(String clusterName, String topicNamePattern, String configNamePattern, int maxTopics) {
        try {
            Set<String> allTopics = accessibleTopicNames(clusterName);
            List<String> matchingTopics = allTopics.stream()
                    .filter(t -> matchesPattern(t, topicNamePattern))
                    .sorted()
                    .collect(Collectors.toList());

            if (matchingTopics.isEmpty())
                return "No topics found matching '" + topicNamePattern + "' in cluster '" + clusterName + "'.";

            boolean truncated = matchingTopics.size() > maxTopics;
            List<String> toDescribe = truncated ? matchingTopics.subList(0, maxTopics) : matchingTopics;

            List<ConfigResource> resources = toDescribe.stream()
                    .map(t -> new ConfigResource(ConfigResource.Type.TOPIC, t))
                    .collect(Collectors.toList());
            Map<ConfigResource, Config> configs = admin(clusterName)
                    .describeConfigs(resources)
                    .all().get(TIMEOUT_SEC, TimeUnit.SECONDS);

            StringBuilder sb = new StringBuilder("Configs for ").append(toDescribe.size())
                    .append(" topic(s) matching '").append(topicNamePattern).append("'");
            if (truncated)
                sb.append(" (truncated — ").append(matchingTopics.size())
                        .append(" total matched, showing first ").append(maxTopics).append(")");
            sb.append(":\n");

            List<String> rows = new ArrayList<>();
            for (String topicName : toDescribe) {
                Config config = configs.get(new ConfigResource(ConfigResource.Type.TOPIC, topicName));
                if (config == null) continue;
                config.entries().stream()
                        .filter(e -> e.source() == ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG || !e.isDefault())
                        .filter(e -> !isSensitiveConfig(e))
                        .filter(e -> matchesPattern(e.name(), configNamePattern))
                        .sorted(Comparator.comparing(ConfigEntry::name))
                        .forEach(e -> rows.add(topicName + ": " + configRow(e)));
            }
            if (rows.isEmpty())
                return sb.append("  (none of the matched topics have a config matching '").append(configNamePattern).append("')\n").toString();
            return sb.append(presenter.block("Topic configs", rows)).toString();
        } catch (Exception e) {
            log.error("describeTopicConfigsBulk failed for pattern {} in cluster: {}", topicNamePattern, clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = """
            Find topics matching a value criterion — for global audits driven by the config or
            structure itself, not the topic name (e.g. "topics with more than 50 partitions",
            "topics with replication factor under 3", "topics with retention.ms below 1 day",
            "topics with retention.bytes = -1 (unlimited)", "topics with cleanup.policy=compact").
            Optionally narrow the candidate set first with topicNamePattern (exact name, prefix, or
            regex — containing any of .* .+ [ ( ? + ^ $ is treated as regex; "" or "*" for all topics).
            Then evaluates one criterion against every candidate topic:
              - field "partitions": partition count, from live topic metadata.
              - field "replicationFactor": replication factor (from partition 0's replica count),
                from live topic metadata.
              - any other field name (e.g. "retention.ms", "retention.bytes", "cleanup.policy",
                "min.insync.replicas", "segment.bytes", ...): the topic's EFFECTIVE config value —
                an explicit override if set, otherwise the broker/cluster default — same as Kafka
                itself would apply, not just topic-level overrides.
            operator: "eq" | "ne" | "gt" | "gte" | "lt" | "lte" | "contains".
            gt/gte/lt/lte compare both sides as numbers — only use them for numeric fields
            (partitions, replicationFactor, retention.ms, retention.bytes, min.insync.replicas,
            segment.bytes, ...). eq/ne/contains compare as strings and also work for fields like
            cleanup.policy. A topic whose field can't be read (unknown config name, or a non-numeric
            value compared with a numeric operator) is silently excluded, not reported as a match.
            Parameter clusterName: name of the Kafka cluster.
            Parameter topicNamePattern: optional topic name pre-filter; "" or "*" for all topics.
            Parameter field: "partitions", "replicationFactor", or a topic config name.
            Parameter operator: "eq" | "ne" | "gt" | "gte" | "lt" | "lte" | "contains".
            Parameter value: the value to compare against, e.g. "50", "3", "86400000", "compact".
            """)
    @CachedTool(ttlSeconds = 30)
    public String findTopicsByCriteria(String clusterName, String topicNamePattern, String field, String operator, String value) {
        try {
            Set<String> allTopics = accessibleTopicNames(clusterName);
            List<String> candidates = allTopics.stream()
                    .filter(t -> matchesPattern(t, topicNamePattern))
                    .sorted()
                    .collect(Collectors.toList());
            if (candidates.isEmpty())
                return "No topics found matching '" + topicNamePattern + "' in cluster '" + clusterName + "'.";

            String op = operator == null ? "" : operator.trim().toLowerCase(Locale.ROOT);
            if (!Set.of("eq", "ne", "gt", "gte", "lt", "lte", "contains").contains(op))
                return "Error: unknown operator '" + operator + "'. Use one of eq, ne, gt, gte, lt, lte, contains.";
            boolean numericOp = Set.of("gt", "gte", "lt", "lte").contains(op);
            if (numericOp && tryParseLong(value) == null)
                return "Error: operator '" + op + "' requires a numeric value, got '" + value + "'.";

            Map<String, String> actualValues = new LinkedHashMap<>();
            boolean structural = field.equalsIgnoreCase("partitions")
                    || field.equalsIgnoreCase("replicationFactor") || field.equalsIgnoreCase("replication.factor");

            if (structural) {
                Map<String, TopicDescription> descs = admin(clusterName)
                        .describeTopics(candidates)
                        .allTopicNames().get(TIMEOUT_SEC, TimeUnit.SECONDS);
                for (String t : candidates) {
                    TopicDescription d = descs.get(t);
                    if (d == null || d.partitions().isEmpty()) continue;
                    long actual = field.equalsIgnoreCase("partitions")
                            ? d.partitions().size()
                            : d.partitions().get(0).replicas().size();
                    actualValues.put(t, String.valueOf(actual));
                }
            } else {
                List<ConfigResource> resources = candidates.stream()
                        .map(t -> new ConfigResource(ConfigResource.Type.TOPIC, t))
                        .collect(Collectors.toList());
                Map<ConfigResource, Config> configs = admin(clusterName)
                        .describeConfigs(resources)
                        .all().get(TIMEOUT_SEC, TimeUnit.SECONDS);
                for (String t : candidates) {
                    Config config = configs.get(new ConfigResource(ConfigResource.Type.TOPIC, t));
                    if (config == null) continue;
                    ConfigEntry entry = config.get(field);
                    if (entry == null || isSensitiveConfig(entry)) continue;
                    actualValues.put(t, entry.value());
                }
            }

            String target = value == null ? "" : value.trim();
            Long targetNumeric = numericOp ? tryParseLong(target) : null;
            List<String> matched = new ArrayList<>();
            int unreadable = candidates.size() - actualValues.size();
            for (Map.Entry<String, String> e : actualValues.entrySet()) {
                boolean isMatch;
                if (numericOp) {
                    Long actualNumeric = tryParseLong(e.getValue());
                    if (actualNumeric == null) continue;
                    isMatch = switch (op) {
                        case "gt" -> actualNumeric > targetNumeric;
                        case "gte" -> actualNumeric >= targetNumeric;
                        case "lt" -> actualNumeric < targetNumeric;
                        default -> actualNumeric <= targetNumeric;
                    };
                } else {
                    isMatch = switch (op) {
                        case "eq" -> e.getValue().equals(target);
                        case "ne" -> !e.getValue().equals(target);
                        default -> e.getValue().contains(target);
                    };
                }
                if (isMatch) matched.add(e.getKey() + " = " + e.getValue());
            }

            StringBuilder sb = new StringBuilder("Topics in '").append(clusterName).append("' where ")
                    .append(field).append(" ").append(op).append(" '").append(target).append("'");
            if (!topicNamePattern.isBlank() && !topicNamePattern.equals("*"))
                sb.append(" (name matching '").append(topicNamePattern).append("')");
            sb.append(": ").append(matched.size()).append(" of ").append(candidates.size()).append(" candidate(s)");
            if (unreadable > 0) sb.append(", ").append(unreadable).append(" excluded (field not found or not numeric)");
            sb.append("\n");

            return sb.append(presenter.block("Matching topics", matched)).toString();
        } catch (Exception e) {
            log.error("findTopicsByCriteria failed for field {} in cluster: {}", field, clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = "List each partition's earliest and latest offsets for a topic, showing the current message count per partition. Parameter clusterName: name of the Kafka cluster. Parameter topicName: topic name.")
    @CachedTool(ttlSeconds = 15)
    public String listTopicPartitions(String clusterName, String topicName) {
        if (!mayAccess(clusterName, topicName)) return topicNotFound(clusterName, topicName);
        try {
            Map<String, TopicDescription> desc = admin(clusterName)
                    .describeTopics(List.of(topicName))
                    .allTopicNames().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            TopicDescription topic = desc.get(topicName);
            if (topic == null) return topicNotFound(clusterName, topicName);

            List<TopicPartitionInfo> partitions = topic.partitions();
            Map<TopicPartition, OffsetSpec> earliestSpecs = new LinkedHashMap<>();
            Map<TopicPartition, OffsetSpec> latestSpecs = new LinkedHashMap<>();
            for (TopicPartitionInfo p : partitions) {
                TopicPartition tp = new TopicPartition(topicName, p.partition());
                earliestSpecs.put(tp, OffsetSpec.earliest());
                latestSpecs.put(tp, OffsetSpec.latest());
            }

            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> earliest = admin(clusterName)
                    .listOffsets(earliestSpecs).all().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> latest = admin(clusterName)
                    .listOffsets(latestSpecs).all().get(TIMEOUT_SEC, TimeUnit.SECONDS);

            List<String> rows = partitions.stream()
                    .map(p -> partitionOffsetsRow(topicName, p, earliest, latest))
                    .toList();
            return presenter.block("Partitions for topic '" + topicName + "'", rows);
        } catch (Exception e) {
            log.error("listTopicPartitions failed for topic {} in cluster: {}", topicName, clusterName, e);
            return errorMessage(e);
        }
    }

    // -----------------------------------------------------------------------
    // Consumer Groups
    // -----------------------------------------------------------------------

    @LlmTool(description = """
            List consumer group IDs in the cluster whose ID matches a regex. A non-empty regex is
            REQUIRED — an empty regex is rejected with instructions to retry. Narrow the regex based
            on what the question is actually about (a service/team name, a known naming convention);
            use ".*" only when the question asks for every group or a total count.
            The regex is a Java regular expression applied unanchored (it matches anywhere in the
            ID); anchor it yourself when needed, e.g. "^orders-" for a prefix, "-dlq$" for a suffix.
            Parameter clusterName: name of the Kafka cluster.
            Parameter regex: required, non-empty Java regex matched against group IDs.
            """)
    @CachedTool(ttlSeconds = 15)
    public String listConsumerGroups(String clusterName, String regex) {
        if (regex == null || regex.isBlank()) {
            log.warn("listConsumerGroups rejected for cluster {}: no regex given", clusterName);
            return GROUP_REGEX_REQUIRED_MESSAGE;
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            return "Invalid regex '" + regex + "': " + e.getDescription();
        }
        try {
            List<String> groups = admin(clusterName).listConsumerGroups().all()
                    .get(TIMEOUT_SEC, TimeUnit.SECONDS).stream()
                    .map(ConsumerGroupListing::groupId)
                    .filter(id -> pattern.matcher(id).find())
                    .sorted()
                    .collect(Collectors.toList());
            if (groups.isEmpty())
                return "No consumer groups found matching regex '" + regex + "' in cluster '" + clusterName + "'.";
            return presenter.block("Consumer groups in '" + clusterName + "' matching regex '" + regex + "'", groups);
        } catch (Exception e) {
            log.error("listConsumerGroups failed for cluster: {}", clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = """
            Describe a consumer group: state, coordinator broker, member count, and per-member partition assignments.
            State values: Stable (healthy), PreparingRebalance/CompletingRebalance (transitioning), Empty (no members), Dead (lost coordinator).
            Parameter clusterName: name of the Kafka cluster.
            Parameter groupId: consumer group ID.
            """)
    @CachedTool(ttlSeconds = 15)
    public String describeConsumerGroup(String clusterName, String groupId) {
        try {
            GroupInfo info = visibleTo(clusterName, groupService.getGroupState(groupId, clusterName));
            if (info == null) return "Consumer group '" + groupId + "' not found in cluster '" + clusterName + "'.";

            List<String> memberRows = info.members().stream()
                    .map(m -> m.clientId() + " @ " + m.host() + "  assignments: " + String.join(", ", m.assignedPartitions()))
                    .toList();
            return "Consumer group: " + groupId
                    + "\n  state: " + info.state()
                    + "\n  coordinator: " + (info.coordinator() != null ? info.coordinator() : "unknown")
                    + "\n  assignor: " + info.assignor()
                    + "\n" + presenter.block("Members", memberRows);
        } catch (GroupLookupException e) {
            log.error("describeConsumerGroup failed for group {} in cluster: {}", groupId, clusterName, e);
            return e.getMessage();
        }
    }

    @LlmTool(description = """
            Summarise committed offsets for a consumer group.
            Emits: total lag across all committed partitions, lag by topic, partitions the group
            is assigned but has never committed an offset for, and the single worst-lag partition.
            A partition reported as [NEGATIVE LAG] means the committed offset is ahead of the log
            end — a sign of unclean leader election, topic recreation, or a forward offset reset,
            not a caught-up consumer.
            Parameter clusterName: name of the Kafka cluster.
            Parameter groupId: consumer group ID.
            """)
    @CachedTool(ttlSeconds = 15)
    public String listConsumerGroupOffsets(String clusterName, String groupId) {
        try {
            GroupInfo info = visibleTo(clusterName, groupService.getGroupState(groupId, clusterName));
            if (info == null)
                return "Consumer group '" + groupId + "' has no committed offsets and no live assignment in cluster '" + clusterName + "'.";

            Map<String, Long> lagByTopic = new TreeMap<>();
            GroupInfo.PartitionLag worst = null;
            for (GroupInfo.PartitionLag pl : info.partitionLags()) {
                lagByTopic.merge(pl.topic(), Math.max(0, pl.lag()), Long::sum);
                if (worst == null || pl.lag() > worst.lag()) worst = pl;
            }

            List<String> lagRows = lagByTopic.entrySet().stream()
                    .map(e -> e.getKey() + " = " + e.getValue())
                    .toList();
            StringBuilder sb = new StringBuilder("Consumer group '").append(groupId).append("' offsets summary:\n")
                    .append("  total partitions committed: ").append(info.partitionLags().size()).append("\n")
                    .append("  total lag (sum across committed partitions): ").append(info.totalLag()).append("\n")
                    .append(presenter.block("Lag by topic", lagRows))
                    .append(presenter.inline("assigned but never committed", info.neverCommittedPartitions())).append("\n");
            if (worst != null) {
                sb.append("  worst-lag partition: ").append(worst.topic()).append("-").append(worst.partition())
                        .append("  committed=").append(worst.committedOffset())
                        .append("  end=").append(worst.endOffset())
                        .append("  lag=").append(worst.lag());
                if (worst.negativeLag()) {
                    sb.append("  [NEGATIVE LAG — committed offset is ahead of log end; partition may have been truncated or the topic recreated]");
                }
                sb.append("\n");
            }
            return sb.toString();
        } catch (GroupLookupException e) {
            log.error("listConsumerGroupOffsets failed for group {} in cluster: {}", groupId, clusterName, e);
            return e.getMessage();
        }
    }

    // -----------------------------------------------------------------------
    // ACLs
    // -----------------------------------------------------------------------

    @LlmTool(description = """
            List all ACLs for a specific principal (e.g. 'User:alice').
            Output is bounded to one principal — always safe to call.
            Parameter clusterName: name of the Kafka cluster.
            Parameter principal: principal in 'User:<name>' format, e.g. 'User:alice'.
            """)
    @CachedTool(ttlSeconds = 30)
    public String listAclsForPrincipal(String clusterName, String principal) {
        try {
            AclBindingFilter filter = new AclBindingFilter(
                    ResourcePatternFilter.ANY,
                    new AccessControlEntryFilter(principal, null, AclOperation.ANY, AclPermissionType.ANY));
            Collection<AclBinding> acls = visibleBindings(clusterName, admin(clusterName)
                    .describeAcls(filter).values().get(TIMEOUT_SEC, TimeUnit.SECONDS));
            if (acls.isEmpty()) return "No ACLs found for principal '" + principal + "' in cluster '" + clusterName + "'.";
            List<String> rows = acls.stream()
                    .sorted(Comparator.comparing(a -> a.pattern().name()))
                    .map(a -> a.pattern().resourceType() + ":" + a.pattern().name()
                            + "  pattern:" + a.pattern().patternType()
                            + "  op:" + a.entry().operation()
                            + "  permission:" + a.entry().permissionType()
                            + "  host:" + a.entry().host())
                    .toList();
            return presenter.block("ACLs for principal '" + principal + "'", rows);
        } catch (Exception e) {
            log.error("listAclsForPrincipal failed for principal {} in cluster: {}", principal, clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = "List all ACLs that grant access to a specific topic — including PREFIXED and wildcard ('*') bindings that cover it, not just an exact-name literal match. Output is bounded to one resource. Parameter clusterName: name of the Kafka cluster. Parameter topicName: topic name.")
    @CachedTool(ttlSeconds = 30)
    public String listAclsForTopic(String clusterName, String topicName) {
        if (!mayAccess(clusterName, topicName)) return "No ACLs found for topic '" + topicName + "' in cluster '" + clusterName + "'.";
        try {
            // PatternType.MATCH resolves PREFIXED and wildcard bindings that actually grant
            // access to topicName; PatternType.ANY only matches an exact-name LITERAL binding
            // and silently misses e.g. a PREFIXED "orders." ACL granting access to "orders.events".
            AclBindingFilter filter = new AclBindingFilter(
                    new ResourcePatternFilter(ResourceType.TOPIC, topicName, PatternType.MATCH),
                    AccessControlEntryFilter.ANY);
            Collection<AclBinding> acls = admin(clusterName)
                    .describeAcls(filter).values().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            if (acls.isEmpty()) return "No ACLs found for topic '" + topicName + "' in cluster '" + clusterName + "'.";
            List<String> rows = acls.stream()
                    .sorted(Comparator.comparing(a -> a.entry().principal()))
                    .map(a -> "principal:" + a.entry().principal()
                            + "  pattern:" + a.pattern().patternType()
                            + "  op:" + a.entry().operation()
                            + "  permission:" + a.entry().permissionType()
                            + "  host:" + a.entry().host())
                    .toList();
            return presenter.block("ACLs for topic '" + topicName + "'", rows);
        } catch (Exception e) {
            log.error("listAclsForTopic failed for topic {} in cluster: {}", topicName, clusterName, e);
            return errorMessage(e);
        }
    }

    // -----------------------------------------------------------------------
    // Client Quotas
    // -----------------------------------------------------------------------

    @LlmTool(description = "Describe produce/fetch byte-rate quotas configured for a specific user principal. Parameter clusterName: name of the Kafka cluster. Parameter userName: user name (without 'User:' prefix).")
    @CachedTool(ttlSeconds = 30)
    public String describeClientQuotaByUser(String clusterName, String userName) {
        try {
            ClientQuotaFilter filter = ClientQuotaFilter.containsOnly(
                    List.of(ClientQuotaFilterComponent.ofEntity("user", userName)));
            Map<ClientQuotaEntity, Map<String, Double>> quotas = admin(clusterName)
                    .describeClientQuotas(filter).entities().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            if (quotas.isEmpty()) return "No quotas found for user '" + userName + "' in cluster '" + clusterName + "'.";
            return describeQuotas("Quotas for user '" + userName + "'", quotas);
        } catch (Exception e) {
            log.error("describeClientQuotaByUser failed for user {} in cluster: {}", userName, clusterName, e);
            return errorMessage(e);
        }
    }

    @LlmTool(description = "Describe produce/fetch byte-rate quotas configured for a specific client ID. Parameter clusterName: name of the Kafka cluster. Parameter clientId: client ID.")
    @CachedTool(ttlSeconds = 30)
    public String describeClientQuotaByClientId(String clusterName, String clientId) {
        try {
            ClientQuotaFilter filter = ClientQuotaFilter.containsOnly(
                    List.of(ClientQuotaFilterComponent.ofEntity("client-id", clientId)));
            Map<ClientQuotaEntity, Map<String, Double>> quotas = admin(clusterName)
                    .describeClientQuotas(filter).entities().get(TIMEOUT_SEC, TimeUnit.SECONDS);
            if (quotas.isEmpty()) return "No quotas found for client-id '" + clientId + "' in cluster '" + clusterName + "'.";
            return describeQuotas("Quotas for client-id '" + clientId + "'", quotas);
        } catch (Exception e) {
            log.error("describeClientQuotaByClientId failed for clientId {} in cluster: {}", clientId, clusterName, e);
            return errorMessage(e);
        }
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static String errorMessage(Exception e) {
        return AdminClientErrors.describe(e, TIMEOUT_SEC);
    }

    private static final java.util.regex.Pattern SENSITIVE_CONFIG_NAME =
            java.util.regex.Pattern.compile(".*(password|jaas|credential|secret|\\btoken\\b).*", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** Drops config entries Kafka itself flags as sensitive, plus common credential-bearing names the broker doesn't always mark (e.g. embedded JAAS config). */
    private static boolean isSensitiveConfig(ConfigEntry e) {
        return e.isSensitive() || SENSITIVE_CONFIG_NAME.matcher(e.name()).matches();
    }

    /** Same regex heuristic used by GraphService for topic/config matching: exact, prefix, or regex. */
    private static boolean matchesPattern(String value, String pattern) {
        if (pattern == null || pattern.isBlank() || pattern.equals("*")) return true;
        if (looksLikeRegex(pattern)) {
            try {
                return java.util.regex.Pattern.compile(pattern).matcher(value).matches();
            } catch (java.util.regex.PatternSyntaxException e) {
                return false;
            }
        }
        return value.equals(pattern) || value.startsWith(pattern);
    }

    private static boolean looksLikeRegex(String s) {
        return s.contains(".*") || s.contains(".+") || s.contains("[")
                || s.contains("(") || s.contains("?") || s.contains("+")
                || s.contains("^") || s.contains("$");
    }

    private static Long tryParseLong(String s) {
        try {
            return s == null ? null : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String nodeIds(List<Node> nodes) {
        return nodes.stream().map(n -> String.valueOf(n.id())).collect(Collectors.joining(",", "[", "]"));
    }

    private String describeQuotas(String title, Map<ClientQuotaEntity, Map<String, Double>> quotas) {
        List<String> rows = quotas.entrySet().stream()
                .map(e -> quotaRow(e.getKey(), e.getValue()))
                .toList();
        return presenter.block(title, rows);
    }

    private static String quotaRow(ClientQuotaEntity entity, Map<String, Double> values) {
        String quotaValues = values.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + " = " + e.getValue())
                .collect(Collectors.joining(", "));
        return entity.entries() + ": " + quotaValues;
    }

    private static String configRow(ConfigEntry entry) {
        return entry.name() + " = " + entry.value();
    }

    private static String partitionReplicationRow(TopicPartitionInfo p) {
        String row = "partition " + p.partition()
                + "  leader: " + (p.leader() != null ? p.leader().id() : "none")
                + "  replicas: " + nodeIds(p.replicas())
                + "  isr: " + nodeIds(p.isr());
        return isUnderReplicated(p) ? row + "  " + UNDER_REPLICATED_MARKER : row;
    }

    private static boolean isUnderReplicated(TopicPartitionInfo p) {
        return p.isr().size() < p.replicas().size();
    }

    private static String brokerRow(Node node, Node controller) {
        String row = "broker " + node.id() + "  " + node.host() + ":" + node.port();
        return controller != null && node.id() == controller.id() ? row + "  " + CONTROLLER_MARKER : row;
    }

    private static String partitionOffsetsRow(String topicName, TopicPartitionInfo p,
                                              Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> earliest,
                                              Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> latest) {
        TopicPartition tp = new TopicPartition(topicName, p.partition());
        long start = earliest.containsKey(tp) ? earliest.get(tp).offset() : -1;
        long end = latest.containsKey(tp) ? latest.get(tp).offset() : -1;
        return "partition " + p.partition()
                + "  earliest=" + start
                + "  latest=" + end
                + "  size=" + (start >= 0 && end >= 0 ? end - start : "?");
    }
}
