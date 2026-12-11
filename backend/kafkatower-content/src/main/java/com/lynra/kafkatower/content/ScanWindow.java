package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.OffsetAndTimestamp;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The offsets {@code [start, end)} of one partition that a scan covers. */
record ScanWindow(TopicPartition partition, long start, long end) {

    private static final Duration LOOKUP_TIMEOUT = Duration.ofSeconds(10);

    boolean isEmpty() {
        return end <= start;
    }

    /** The whole retained log of every partition. */
    static List<ScanWindow> whole(Map<TopicPartition, Long> begin, Map<TopicPartition, Long> end) {
        return begin.keySet().stream().map(tp -> new ScanWindow(tp, begin.get(tp), end.get(tp))).toList();
    }

    /**
     * The retained log narrowed to records timestamped within {@code [from, to]} (either may be
     * null). Timestamps are resolved with the brokers' time index, so this is exact only to the
     * extent record timestamps rise with offsets.
     */
    static List<ScanWindow> between(Consumer<byte[], byte[]> consumer, Map<TopicPartition, Long> begin,
                                    Map<TopicPartition, Long> end, Long from, Long to) {
        Map<TopicPartition, OffsetAndTimestamp> first = from == null ? Map.of() : lookup(consumer, begin, from);
        Map<TopicPartition, OffsetAndTimestamp> after = to == null ? Map.of() : lookup(consumer, begin, to + 1);
        return begin.keySet().stream().map(tp -> {
            long start = from == null ? begin.get(tp) : offsetOr(first.get(tp), end.get(tp));
            long stop = to == null ? end.get(tp) : offsetOr(after.get(tp), end.get(tp));
            return new ScanWindow(tp, Math.max(start, begin.get(tp)), Math.min(stop, end.get(tp)));
        }).toList();
    }

    private static Map<TopicPartition, OffsetAndTimestamp> lookup(Consumer<byte[], byte[]> consumer,
                                                                   Map<TopicPartition, Long> partitions, long timestamp) {
        Map<TopicPartition, Long> query = new HashMap<>();
        partitions.keySet().forEach(tp -> query.put(tp, timestamp));
        Map<TopicPartition, OffsetAndTimestamp> found = consumer.offsetsForTimes(query, LOOKUP_TIMEOUT);
        return found == null ? Map.of() : found;
    }

    /** A partition with no record at or after the timestamp resolves to its end offset. */
    private static long offsetOr(OffsetAndTimestamp found, long fallback) {
        return found == null ? fallback : found.offset();
    }
}
