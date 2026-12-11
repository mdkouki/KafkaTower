package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.ConsumerRecord;

import java.util.ArrayList;
import java.util.List;

/** A Kafka record exactly as read: undecoded bytes, so one cached copy serves every filter and format. */
public record RawRecord(int partition, long offset, long timestamp, byte[] key, byte[] value, List<Header> headers) {

    private static final long OBJECT_OVERHEAD_BYTES = 128;
    private static final long HEADER_OVERHEAD_BYTES = 48;

    public record Header(String key, byte[] value) {
    }

    public static RawRecord from(ConsumerRecord<byte[], byte[]> record) {
        List<Header> headers = new ArrayList<>();
        record.headers().forEach(h -> headers.add(new Header(h.key(), h.value())));
        return new RawRecord(record.partition(), record.offset(), record.timestamp(), record.key(), record.value(), headers);
    }

    /** Approximate heap footprint, used to bound the chunk cache by bytes. */
    public long weight() {
        long weight = OBJECT_OVERHEAD_BYTES + length(key) + length(value);
        for (Header h : headers) {
            weight += HEADER_OVERHEAD_BYTES + h.key().length() + length(h.value());
        }
        return weight;
    }

    private static int length(byte[] bytes) {
        return bytes == null ? 0 : bytes.length;
    }
}
