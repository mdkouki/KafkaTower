package com.lynra.kafkatower.content;

import org.apache.kafka.common.Uuid;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkCacheTest {

    private static final long MEGABYTE = 1024 * 1024;
    private final Uuid topicId = Uuid.randomUuid();
    private final AtomicLong nanos = new AtomicLong();
    private final ChunkCache cache = new ChunkCache(nanos::get);

    private ChunkCache.Key key(long chunkStart) {
        return new ChunkCache.Key("c", topicId, 0, chunkStart);
    }

    private static ChunkCache.Entry entryOfBytes(int valueBytes) {
        return new ChunkCache.Entry(0, List.of(TestRecords.record(0, 0, "k", "x".repeat(valueBytes))));
    }

    @Test
    void storedEntryIsReturned() {
        ChunkCache.Entry entry = entryOfBytes(10);
        cache.put(key(0), entry);

        assertEquals(entry, cache.get(key(0)).orElseThrow());
        assertTrue(cache.get(key(500)).isEmpty());
    }

    @Test
    void entriesAreEvictedOnceTheByteBudgetIsExceeded() {
        cache.configure(MEGABYTE, Duration.ofMinutes(5));

        for (int i = 0; i < 10; i++) {
            cache.put(key(i * 500L), entryOfBytes(300 * 1024));
        }

        long stillCached = java.util.stream.IntStream.range(0, 10).filter(i -> cache.get(key(i * 500L)).isPresent()).count();
        assertTrue(stillCached > 0 && stillCached <= 3, "kept " + stillCached);
    }

    @Test
    void entriesExpireAfterTheTtl() {
        cache.configure(MEGABYTE, Duration.ofMinutes(5));
        cache.put(key(0), entryOfBytes(10));

        nanos.addAndGet(TimeUnit.MINUTES.toNanos(4));
        assertTrue(cache.get(key(0)).isPresent());

        nanos.addAndGet(TimeUnit.MINUTES.toNanos(2));
        assertTrue(cache.get(key(0)).isEmpty());
    }

    @Test
    void reconfiguringWithTheSameLimitsKeepsTheEntries() {
        cache.configure(MEGABYTE, Duration.ofMinutes(5));
        cache.put(key(0), entryOfBytes(10));

        cache.configure(MEGABYTE, Duration.ofMinutes(5));

        assertTrue(cache.get(key(0)).isPresent());
    }

    @Test
    void reconfiguringWithNewLimitsAppliesThemAndDropsTheEntries() {
        cache.configure(MEGABYTE, Duration.ofMinutes(5));
        cache.put(key(0), entryOfBytes(10));

        cache.configure(MEGABYTE, Duration.ofMinutes(1));
        assertTrue(cache.get(key(0)).isEmpty());

        cache.put(key(0), entryOfBytes(10));
        nanos.addAndGet(TimeUnit.MINUTES.toNanos(2));
        assertTrue(cache.get(key(0)).isEmpty());
    }
}
