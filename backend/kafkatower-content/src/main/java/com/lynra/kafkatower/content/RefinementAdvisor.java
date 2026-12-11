package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.SearchEvent.PartitionStats;
import com.lynra.kafkatower.content.SearchEvent.Refinement;
import com.lynra.kafkatower.content.TopicSizeProbe.PartitionSize;
import com.lynra.kafkatower.content.TopicSizeProbe.TopicSize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Explains why a topic was not searched and what to narrow it by. Text filters do not help: they still read every record. */
final class RefinementAdvisor {

    private static final TimestampSampler.Range UNKNOWN = new TimestampSampler.Range(null, null);

    private RefinementAdvisor() {
    }

    static SearchEvent advise(String topic, TopicSize size, Map<Integer, TimestampSampler.Range> ranges) {
        List<PartitionStats> partitions = size.partitions().stream().map(p -> {
            TimestampSampler.Range range = ranges.getOrDefault(p.partition(), UNKNOWN);
            return new PartitionStats(p.partition(), p.records(), range.oldest(), range.newest());
        }).toList();
        Long oldest = extreme(partitions.stream().map(PartitionStats::oldestTimestamp), Comparator.naturalOrder());
        Long newest = extreme(partitions.stream().map(PartitionStats::newestTimestamp), Comparator.reverseOrder());
        String message = "Topic " + topic + " holds about " + size.records()
                + " records, too many to search at once. Narrow the search by partition or time range.";
        return SearchEvent.refine(message, new Refinement(size.records(), oldest, newest, partitions,
                suggestions(size, oldest, newest)));
    }

    private static List<String> suggestions(TopicSize size, Long oldest, Long newest) {
        List<String> suggestions = new ArrayList<>();
        if (size.partitions().size() > 1) {
            PartitionSize largest = size.partitions().stream().max(Comparator.comparingLong(PartitionSize::records)).orElseThrow();
            suggestions.add("Pick one partition; the largest, partition " + largest.partition() + ", holds about " + largest.records() + " records.");
        }
        if (oldest != null && newest != null) {
            suggestions.add("Pick a time window between " + Instant.ofEpochMilli(oldest) + " and " + Instant.ofEpochMilli(newest) + ".");
        }
        return suggestions;
    }

    /** The first value in {@code order}, ignoring partitions whose timestamp is unknown. */
    private static Long extreme(Stream<Long> values, Comparator<Long> order) {
        return values.filter(v -> v != null).min(order).orElse(null);
    }
}
