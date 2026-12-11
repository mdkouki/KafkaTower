package com.lynra.kafkatower.content;

import org.apache.kafka.common.Uuid;

import java.util.List;
import java.util.Optional;

/** Serves complete, immutable chunks from the {@link ChunkCache} and fills it from the wrapped reader. */
final class CachingChunkReader implements ChunkReader {

    private final ChunkReader delegate;
    private final ChunkCache cache;
    private final String cluster;
    private final Uuid topicId;

    CachingChunkReader(ChunkReader delegate, ChunkCache cache, String cluster, Uuid topicId) {
        this.delegate = delegate;
        this.cache = cache;
        this.cluster = cluster;
        this.topicId = topicId;
    }

    @Override
    public ChunkRead read(ChunkRequest request) {
        if (!request.cacheable()) {
            return delegate.read(request);
        }
        ChunkCache.Key key = new ChunkCache.Key(cluster, topicId, request.partition().partition(), request.chunkStart());
        Optional<ChunkCache.Entry> hit = cache.get(key).filter(entry -> entry.from() <= request.from());
        if (hit.isPresent()) {
            return new ChunkRead(clipBelow(hit.get().records(), request.from()), true);
        }
        ChunkRead read = delegate.read(request);
        if (read.complete()) {
            cache.put(key, new ChunkCache.Entry(request.from(), read.records()));
        }
        return read;
    }

    private static List<RawRecord> clipBelow(List<RawRecord> records, long from) {
        return records.stream().filter(record -> record.offset() >= from).toList();
    }
}
