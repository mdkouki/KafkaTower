package com.lynra.kafkatower.content;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import org.apache.kafka.common.Uuid;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * In-memory store of immutable record chunks, bounded by bytes and age. Memory only: nothing is
 * ever written to disk. The age limit exists to bound memory, not to keep data fresh.
 */
@Component
public class ChunkCache {

    /** {@code topicId} keeps a recreated topic, or a cluster name pointing elsewhere, from hitting stale data. */
    public record Key(String cluster, Uuid topicId, int partition, long chunkStart) {
    }

    /** The records at or above offset {@code from} of one chunk, as they were when read. */
    public record Entry(long from, List<RawRecord> records) {
        long weight() {
            return records.stream().mapToLong(RawRecord::weight).sum();
        }
    }

    private final Ticker ticker;
    private volatile Cache<Key, Entry> cache;
    private long maxBytes;
    private Duration ttl;

    public ChunkCache() {
        this(Ticker.systemTicker());
    }

    ChunkCache(Ticker ticker) {
        this.ticker = ticker;
        configure(ContentSearchSettings.DEFAULTS.cacheMaxBytes(), ContentSearchSettings.DEFAULTS.cacheTtl());
    }

    /** Applies new limits; the cached chunks are dropped when a limit actually changes. */
    public synchronized void configure(long maxBytes, Duration ttl) {
        if (cache != null && maxBytes == this.maxBytes && ttl.equals(this.ttl)) {
            return;
        }
        this.maxBytes = maxBytes;
        this.ttl = ttl;
        this.cache = Caffeine.newBuilder()
                .maximumWeight(maxBytes)
                .weigher((Key key, Entry entry) -> (int) Math.min(Integer.MAX_VALUE, entry.weight()))
                .expireAfterWrite(ttl)
                .ticker(ticker)
                .executor(Runnable::run)
                .build();
    }

    public Optional<Entry> get(Key key) {
        return Optional.ofNullable(cache.getIfPresent(key));
    }

    public void put(Key key, Entry entry) {
        cache.put(key, entry);
    }
}
