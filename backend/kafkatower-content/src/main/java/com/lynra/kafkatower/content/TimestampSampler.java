package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

/** Reads the oldest and the newest record of every non-empty partition to tell how far back a topic reaches. */
@Component
public final class TimestampSampler {

    public record Range(Long oldest, Long newest) {
    }

    private static final Duration POLL = Duration.ofMillis(300);
    private static final Duration DEFAULT_TIME_LIMIT_PER_PASS = Duration.ofSeconds(5);

    private final Duration timeLimitPerPass;

    public TimestampSampler() {
        this(DEFAULT_TIME_LIMIT_PER_PASS);
    }

    TimestampSampler(Duration timeLimitPerPass) {
        this.timeLimitPerPass = timeLimitPerPass;
    }

    /** Partitions whose records could not be read in time are left out. */
    public Map<Integer, Range> sample(Consumer<byte[], byte[]> consumer, Map<TopicPartition, Long> begin, Map<TopicPartition, Long> end) {
        List<TopicPartition> partitions = begin.keySet().stream().filter(tp -> end.get(tp) > begin.get(tp)).toList();
        if (partitions.isEmpty()) {
            return Map.of();
        }
        consumer.assign(partitions);
        Map<TopicPartition, Long> oldest = timestampsAt(consumer, partitions, begin::get);
        Map<TopicPartition, Long> newest = timestampsAt(consumer, partitions, tp -> end.get(tp) - 1);
        Map<Integer, Range> ranges = new HashMap<>();
        for (TopicPartition tp : partitions) {
            ranges.put(tp.partition(), new Range(oldest.get(tp), newest.get(tp)));
        }
        return ranges;
    }

    private Map<TopicPartition, Long> timestampsAt(Consumer<byte[], byte[]> consumer, List<TopicPartition> partitions,
                                                          ToLongFunction<TopicPartition> offsetOf) {
        partitions.forEach(tp -> consumer.seek(tp, offsetOf.applyAsLong(tp)));
        Map<TopicPartition, Long> timestamps = new HashMap<>();
        Instant deadline = Instant.now().plus(timeLimitPerPass);
        while (timestamps.size() < partitions.size() && Instant.now().isBefore(deadline)) {
            for (ConsumerRecord<byte[], byte[]> record : consumer.poll(POLL)) {
                timestamps.putIfAbsent(new TopicPartition(record.topic(), record.partition()), record.timestamp());
            }
        }
        return timestamps;
    }
}
