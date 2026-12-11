package com.lynra.kafkatower.content;

import org.apache.kafka.common.TopicPartition;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

/**
 * Sizes a topic from its offsets and picks the search tier. The record count is an upper bound:
 * compaction and transaction markers leave offsets that hold no record.
 */
@Component
public class TopicSizeProbe {

    public enum Tier {SMALL, MEDIUM, LARGE}

    public record PartitionSize(int partition, long begin, long end) {
        public long records() {
            return end - begin;
        }
    }

    public record TopicSize(List<PartitionSize> partitions, Tier tier) {
        public long records() {
            return partitions.stream().mapToLong(PartitionSize::records).sum();
        }
    }

    private final TopicCatalog catalog;

    public TopicSizeProbe(TopicCatalog catalog) {
        this.catalog = catalog;
    }

    public TopicSize probe(String cluster, String topic, Map<TopicPartition, Long> begin,
                           Map<TopicPartition, Long> end, ContentSearchSettings settings) {
        List<PartitionSize> partitions = begin.keySet().stream()
                .sorted(Comparator.comparingInt(TopicPartition::partition))
                .map(tp -> new PartitionSize(tp.partition(), begin.get(tp), end.get(tp)))
                .toList();
        long records = partitions.stream().mapToLong(PartitionSize::records).sum();
        return new TopicSize(partitions, tierOf(records, cluster, topic, settings));
    }

    private Tier tierOf(long records, String cluster, String topic, ContentSearchSettings settings) {
        if (records > settings.largeMinRecords()) {
            return Tier.LARGE;
        }
        if (records <= settings.smallMaxRecords() && fitsInMemory(cluster, topic, settings)) {
            return Tier.SMALL;
        }
        return Tier.MEDIUM;
    }

    private boolean fitsInMemory(String cluster, String topic, ContentSearchSettings settings) {
        OptionalLong bytes = catalog.sizeBytes(cluster, topic);
        return bytes.isEmpty() || bytes.getAsLong() <= settings.smallMaxBytes();
    }
}
