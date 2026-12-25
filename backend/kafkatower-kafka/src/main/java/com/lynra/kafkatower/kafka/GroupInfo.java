package com.lynra.kafkatower.kafka;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

public record GroupInfo(
        String groupId,
        String state,
        String coordinator,
        String assignor,
        List<MemberInfo> members,
        List<PartitionLag> partitionLags,
        List<String> neverCommittedPartitions,
        long totalLag
) {
    private static final char PARTITION_SEPARATOR = '-';

    /** Every distinct topic the group names, in its lags, assignments and never-committed partitions. */
    public Set<String> topicNames() {
        Set<String> topics = new TreeSet<>();
        partitionLags.forEach(lag -> topics.add(lag.topic()));
        members.forEach(member -> member.assignedPartitions().forEach(label -> topics.add(topicOf(label))));
        neverCommittedPartitions.forEach(label -> topics.add(topicOf(label)));
        return topics;
    }

    /** The group as it is, minus everything that names a topic the predicate rejects; the total lag is recounted. */
    public GroupInfo restrictedTo(Predicate<String> topicAllowed) {
        List<PartitionLag> allowedLags = partitionLags.stream().filter(lag -> topicAllowed.test(lag.topic())).toList();
        List<MemberInfo> allowedMembers = members.stream()
                .map(member -> new MemberInfo(member.memberId(), member.clientId(), member.host(),
                        allowedLabels(member.assignedPartitions(), topicAllowed)))
                .toList();
        long allowedTotalLag = allowedLags.stream().mapToLong(lag -> Math.max(0, lag.lag())).sum();
        return new GroupInfo(groupId, state, coordinator, assignor, allowedMembers, allowedLags,
                allowedLabels(neverCommittedPartitions, topicAllowed), allowedTotalLag);
    }

    private static List<String> allowedLabels(List<String> partitionLabels, Predicate<String> topicAllowed) {
        return partitionLabels.stream().filter(label -> topicAllowed.test(topicOf(label))).toList();
    }

    /** Partition labels are {@code topic-partition}; topic names may contain dashes themselves. A label without a dash is taken as a bare topic. */
    private static String topicOf(String partitionLabel) {
        int separator = partitionLabel.lastIndexOf(PARTITION_SEPARATOR);
        return separator < 0 ? partitionLabel : partitionLabel.substring(0, separator);
    }

    public record MemberInfo(
            String memberId,
            String clientId,
            String host,
            List<String> assignedPartitions
    ) {
    }

    public record PartitionLag(
            String topic,
            int partition,
            long committedOffset,
            long endOffset,
            long lag
    ) {
        /** Committed offset is ahead of log end — sign of a truncated or recreated topic. */
        public boolean negativeLag() {
            return lag < 0;
        }
    }
}
