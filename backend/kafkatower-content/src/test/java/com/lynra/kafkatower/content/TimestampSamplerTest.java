package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.record.TimestampType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TimestampSamplerTest {

    private final TopicPartition p0 = new TopicPartition("t", 0);
    private final TopicPartition p1 = new TopicPartition("t", 1);
    private final TopicPartition empty = new TopicPartition("t", 2);

    @SuppressWarnings("unchecked")
    private final Consumer<byte[], byte[]> consumer = mock(Consumer.class);
    private final TimestampSampler sampler = new TimestampSampler(Duration.ofMillis(30));

    /** A consumer whose log is {@code timestampsByOffset}: after a seek, the next poll returns the record at that offset, once. */
    private void consumerReading(Map<TopicPartition, Map<Long, Long>> timestampsByOffset) {
        Map<TopicPartition, Long> seekedTo = new HashMap<>();
        doAnswer(call -> seekedTo.put(call.getArgument(0), call.getArgument(1)))
                .when(consumer).seek(any(TopicPartition.class), anyLong());
        when(consumer.poll(any(Duration.class))).thenAnswer(call -> {
            Map<TopicPartition, List<ConsumerRecord<byte[], byte[]>>> byPartition = new HashMap<>();
            seekedTo.entrySet().removeIf(seek -> {
                Long timestamp = timestampsByOffset.getOrDefault(seek.getKey(), Map.of()).get(seek.getValue());
                if (timestamp != null) {
                    TopicPartition tp = seek.getKey();
                    byPartition.put(tp, List.of(new ConsumerRecord<>(tp.topic(), tp.partition(), seek.getValue(), timestamp,
                            TimestampType.CREATE_TIME, 0, 0, null, null, new RecordHeaders(), Optional.empty())));
                }
                return timestamp != null;
            });
            return new ConsumerRecords<>(byPartition, Map.of());
        });
    }

    @Test
    void readsTheFirstAndTheLastRecordOfEveryNonEmptyPartition() {
        consumerReading(Map.of(p0, Map.of(0L, 100L, 49L, 900L), p1, Map.of(10L, 150L, 59L, 950L)));

        Map<Integer, TimestampSampler.Range> ranges = sampler.sample(consumer,
                Map.of(p0, 0L, p1, 10L, empty, 5L), Map.of(p0, 50L, p1, 60L, empty, 5L));

        assertEquals(new TimestampSampler.Range(100L, 900L), ranges.get(0));
        assertEquals(new TimestampSampler.Range(150L, 950L), ranges.get(1));
        assertFalse(ranges.containsKey(2));
    }

    @Test
    void aPartitionThatDoesNotAnswerInTimeHasUnknownTimestamps() {
        consumerReading(Map.of(p0, Map.of(0L, 100L, 49L, 900L)));

        Map<Integer, TimestampSampler.Range> ranges = sampler.sample(consumer,
                Map.of(p0, 0L, p1, 10L), Map.of(p0, 50L, p1, 60L));

        assertEquals(new TimestampSampler.Range(100L, 900L), ranges.get(0));
        assertNull(ranges.get(1).oldest());
        assertNull(ranges.get(1).newest());
    }

    @Test
    void anAllEmptyTopicIsNotReadAtAll() {
        assertTrue(sampler.sample(consumer, Map.of(empty, 5L), Map.of(empty, 5L)).isEmpty());
        verifyNoInteractions(consumer);
    }
}
