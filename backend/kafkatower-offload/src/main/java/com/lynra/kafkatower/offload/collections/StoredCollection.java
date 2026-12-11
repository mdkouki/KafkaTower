package com.lynra.kafkatower.offload.collections;

import java.util.List;
import java.util.Optional;

/** What one key of a {@link CollectionStore} stands for. */
sealed interface StoredCollection {

    /** Weight in bytes, deliberately an upper bound: UTF-16 text plus the object overhead of every item. */
    long estimatedBytes();

    Optional<List<String>> resolve(CollectionKey key);

    record Items(List<String> items) implements StoredCollection {

        @Override
        public long estimatedBytes() {
            return StoredCollection.bytesOf(items);
        }

        @Override
        public Optional<List<String>> resolve(CollectionKey key) {
            return key.isMember() ? Optional.empty() : Optional.of(items);
        }
    }

    record Grouped(List<String> table, List<List<String>> groups) implements StoredCollection {

        @Override
        public long estimatedBytes() {
            return StoredCollection.bytesOf(table) + groups.stream().mapToLong(StoredCollection::bytesOf).sum();
        }

        @Override
        public Optional<List<String>> resolve(CollectionKey key) {
            if (!key.isMember()) {
                return Optional.of(table);
            }
            return key.slot() < groups.size() ? Optional.of(groups.get(key.slot())) : Optional.empty();
        }
    }

    int BYTES_PER_CHAR = 2;
    int BYTES_PER_ITEM_OVERHEAD = 48;

    private static long bytesOf(List<String> items) {
        return items.stream().mapToLong(item -> BYTES_PER_ITEM_OVERHEAD + (long) BYTES_PER_CHAR * item.length()).sum();
    }
}
