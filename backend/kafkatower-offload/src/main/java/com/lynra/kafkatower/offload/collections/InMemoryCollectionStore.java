package com.lynra.kafkatower.offload.collections;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * In-memory {@link CollectionStore} with a time to live. Memory is bounded by an estimate of the bytes
 * held, not by the number of collections or items, since a single item can be a whole document.
 * <p>
 * When the bound is hit the collection used longest ago is dropped first, so a key the LLM was just given
 * is never the victim. A frequency-based cache (Caffeine) was tried first and lost about 7% of the
 * collections right after they were stored once it was full, because new entries compete with older,
 * more popular ones. A dropped collection is counted and logged, since the LLM then holds a key that no
 * longer resolves. Keys are random UUIDs ({@link CollectionKey}), so they never collide and cannot be
 * guessed. Keys do not survive a restart and are not shared between instances.
 */
@Component
public class InMemoryCollectionStore implements CollectionStore {

    private static final Logger log = LoggerFactory.getLogger(InMemoryCollectionStore.class);
    private static final long EVICTION_WARNING_INTERVAL_NANOS = Duration.ofSeconds(30).toNanos();
    private static final long MIN_PURGE_INTERVAL_NANOS = Duration.ofSeconds(1).toNanos();
    private static final int PURGES_PER_TTL = 10;

    private record Entry(StoredCollection collection, long bytes, long writtenAtNanos) {
    }

    private final Object lock = new Object();
    // access order: the first entry is the one used longest ago
    private final Map<String, Entry> entries = new LinkedHashMap<>(256, 0.75f, true);
    private final long ttlNanos;
    private final long maxBytes;
    private final LongSupplier nanoClock;
    private final long purgeIntervalNanos;
    private long usedBytes;
    private long evictedForSize;
    private long expired;
    private long evictedSinceLastWarning;
    private long lastWarningNanos;
    private long lastPurgeNanos;

    @Autowired
    public InMemoryCollectionStore(@Value("${agent.collections.ttl-seconds:600}") long ttlSeconds,
                                   @Value("${agent.collections.max-bytes:128000000}") long maxBytes) {
        this(Duration.ofSeconds(ttlSeconds), maxBytes, System::nanoTime);
    }

    InMemoryCollectionStore(Duration ttl, long maxBytes, LongSupplier nanoClock) {
        this.ttlNanos = ttl.toNanos();
        this.maxBytes = maxBytes;
        this.nanoClock = nanoClock;
        this.purgeIntervalNanos = Math.max(MIN_PURGE_INTERVAL_NANOS, ttlNanos / PURGES_PER_TTL);
        this.lastWarningNanos = nanoClock.getAsLong() - EVICTION_WARNING_INTERVAL_NANOS;
        this.lastPurgeNanos = nanoClock.getAsLong();
    }

    @Override
    public CollectionKey put(List<String> items) {
        CollectionKey key = CollectionKey.random();
        store(key, new StoredCollection.Items(List.copyOf(items)));
        return key;
    }

    @Override
    public void putGrouped(CollectionKey key, List<String> table, List<List<String>> groups) {
        store(key, new StoredCollection.Grouped(List.copyOf(table), groups.stream().map(List::copyOf).toList()));
    }

    @Override
    public Optional<List<String>> find(CollectionKey key) {
        if (key == null) {
            return Optional.empty();
        }
        long now = nanoClock.getAsLong();
        synchronized (lock) {
            String wholeKey = key.whole().value();
            Entry entry = entries.get(wholeKey);
            if (entry == null) {
                return Optional.empty();
            }
            if (isExpired(entry, now)) {
                remove(wholeKey, entry);
                expired++;
                return Optional.empty();
            }
            return entry.collection().resolve(key);
        }
    }

    @Override
    public StoreStats stats() {
        synchronized (lock) {
            return new StoreStats(entries.size(), usedBytes, evictedForSize, expired);
        }
    }

    private void store(CollectionKey key, StoredCollection collection) {
        long bytes = collection.estimatedBytes();
        long now = nanoClock.getAsLong();
        synchronized (lock) {
            if (bytes > maxBytes) {
                evictedForSize++;
                log.warn("A collection of an estimated {} bytes is larger than the whole store ({} bytes) and was not kept.",
                        bytes, maxBytes);
                return;
            }
            purgeExpired(now);
            entries.put(key.value(), new Entry(collection, bytes, now));
            usedBytes += bytes;
            dropLeastRecentlyUsedWhileOverBudget();
        }
    }

    private void dropLeastRecentlyUsedWhileOverBudget() {
        Iterator<Map.Entry<String, Entry>> oldestFirst = entries.entrySet().iterator();
        while (usedBytes > maxBytes && oldestFirst.hasNext()) {
            usedBytes -= oldestFirst.next().getValue().bytes();
            oldestFirst.remove();
            evictedForSize++;
            evictedSinceLastWarning++;
        }
        warnAboutEvictions();
    }

    private void purgeExpired(long now) {
        if (now - lastPurgeNanos < purgeIntervalNanos) {
            return;
        }
        lastPurgeNanos = now;
        Iterator<Map.Entry<String, Entry>> iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next().getValue();
            if (isExpired(entry, now)) {
                usedBytes -= entry.bytes();
                iterator.remove();
                expired++;
            }
        }
    }

    private boolean isExpired(Entry entry, long now) {
        return now - entry.writtenAtNanos() >= ttlNanos;
    }

    private void remove(String key, Entry entry) {
        entries.remove(key);
        usedBytes -= entry.bytes();
    }

    private void warnAboutEvictions() {
        long now = nanoClock.getAsLong();
        if (evictedSinceLastWarning > 0 && now - lastWarningNanos >= EVICTION_WARNING_INTERVAL_NANOS) {
            lastWarningNanos = now;
            log.warn("Collection store is full ({} bytes estimated): {} collection(s) dropped to make room since the last "
                            + "warning, {} in total; a key the LLM already holds may no longer resolve. "
                            + "Raise agent.collections.max-bytes if this repeats.",
                    maxBytes, evictedSinceLastWarning, evictedForSize);
            evictedSinceLastWarning = 0;
        }
    }
}
