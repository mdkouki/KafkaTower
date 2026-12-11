package com.lynra.kafkatower.offload.collections;

/** A list kept out of the LLM context: where to find it, what it is and how many items it holds. */
public record OffloadedCollection(CollectionKey key, String title, int size) {
}
