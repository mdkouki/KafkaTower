package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KafkaChunkReaderTest {

    private final TopicPartition tp = new TopicPartition("orders", 0);
    private MockConsumer<byte[], byte[]> consumer;

    @BeforeEach
    void setUp() {
        consumer = new MockConsumer<>("earliest");
        consumer.assign(List.of(tp));
        consumer.updateBeginningOffsets(Map.of(tp, 0L));
        consumer.updateEndOffsets(Map.of(tp, 10L));
        for (int i = 0; i < 10; i++) {
            consumer.addRecord(new ConsumerRecord<>("orders", 0, i, TestRecords.bytes("k" + i), TestRecords.bytes("v" + i)));
        }
    }

    @Test
    void readsOnlyTheRequestedSliceAndReportsItComplete() {
        ChunkRead read = new KafkaChunkReader(consumer, () -> false).read(new ChunkRequest(tp, 0, 2, 6));

        assertEquals(List.of(2L, 3L, 4L, 5L), read.records().stream().map(RawRecord::offset).toList());
        assertTrue(read.complete());
    }

    @Test
    void aReadStoppedBeforeTheSliceEndIsIncomplete() {
        ChunkRead read = new KafkaChunkReader(consumer, () -> true).read(new ChunkRequest(tp, 0, 2, 6));

        assertTrue(read.records().isEmpty());
        assertFalse(read.complete());
    }

    @Test
    void aSliceWithNothingToReadGivesUpAfterEmptyPollsAndIsIncomplete() {
        consumer.updateEndOffsets(Map.of(tp, 20L));

        ChunkRead read = new KafkaChunkReader(consumer, () -> false).read(new ChunkRequest(tp, 0, 10, 20));

        assertTrue(read.records().isEmpty());
        assertFalse(read.complete());
    }
}
