package com.lynra.kafkatower.content;

import java.nio.charset.StandardCharsets;
import java.util.List;

final class TestRecords {

    private TestRecords() {
    }

    static byte[] bytes(String text) {
        return text == null ? null : text.getBytes(StandardCharsets.UTF_8);
    }

    static RawRecord record(int partition, long offset, String key, String value, RawRecord.Header... headers) {
        return new RawRecord(partition, offset, 1_000L + offset, bytes(key), bytes(value), List.of(headers));
    }

    static RawRecord.Header header(String key, String value) {
        return new RawRecord.Header(key, bytes(value));
    }
}
