package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Reads chunks from Kafka with a manually assigned, group-less consumer. */
final class KafkaChunkReader implements ChunkReader {

    private static final Duration POLL = Duration.ofMillis(300);
    private static final int MAX_EMPTY_POLLS = 3;

    private final Consumer<byte[], byte[]> consumer;
    private final BooleanSupplier stopped;

    KafkaChunkReader(Consumer<byte[], byte[]> consumer, BooleanSupplier stopped) {
        this.consumer = consumer;
        this.stopped = stopped;
    }

    @Override
    public ChunkRead read(ChunkRequest request) {
        TopicPartition partition = request.partition();
        consumer.assign(List.of(partition));
        consumer.seek(partition, request.from());
        List<RawRecord> records = new ArrayList<>();
        int emptyPolls = 0;
        while (consumer.position(partition) < request.to() && !stopped.getAsBoolean() && emptyPolls < MAX_EMPTY_POLLS) {
            ConsumerRecords<byte[], byte[]> polled = consumer.poll(POLL);
            emptyPolls = polled.isEmpty() ? emptyPolls + 1 : 0;
            for (ConsumerRecord<byte[], byte[]> record : polled.records(partition)) {
                if (record.offset() < request.to()) {
                    records.add(RawRecord.from(record));
                }
            }
        }
        return new ChunkRead(records, consumer.position(partition) >= request.to());
    }
}
