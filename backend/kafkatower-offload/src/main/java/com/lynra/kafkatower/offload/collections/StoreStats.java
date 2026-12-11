package com.lynra.kafkatower.offload.collections;

/** What a {@link CollectionStore} holds and how many collections it had to drop. */
public record StoreStats(long collections, long estimatedBytes, long evictedForSize, long expired) {
}
