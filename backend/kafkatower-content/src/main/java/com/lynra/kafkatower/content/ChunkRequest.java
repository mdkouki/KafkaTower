package com.lynra.kafkatower.content;

import org.apache.kafka.common.TopicPartition;

/**
 * One slice {@code [from, to)} of a partition lying inside the aligned chunk that starts at
 * {@code chunkStart}. {@code from} is above {@code chunkStart} when the chunk is clipped by
 * retention or by the search window; {@code to} is below the chunk end for the live top chunk.
 */
public record ChunkRequest(TopicPartition partition, long chunkStart, long from, long to) {

    public static final int CHUNK_SIZE = 500;

    /** The chunk holding offset {@code to - 1}, ending at {@code to} and starting no lower than {@code windowStart}. */
    public static ChunkRequest ending(TopicPartition partition, long to, long windowStart) {
        long chunkStart = (to - 1) / CHUNK_SIZE * CHUNK_SIZE;
        return new ChunkRequest(partition, chunkStart, Math.max(windowStart, chunkStart), to);
    }

    /** Only a chunk that is complete up to its aligned end can never change again; the live top chunk can. */
    public boolean cacheable() {
        return to - chunkStart == CHUNK_SIZE;
    }
}
