package com.lynra.kafkatower.offload.collections;

import java.util.List;
import java.util.Optional;

/** Holds the full contents of a list that was kept out of the LLM context, under a key the LLM can quote back. */
public interface CollectionStore {

    CollectionKey put(List<String> items);

    /**
     * Stores a table of group rows together with the members of every group, under one key that the
     * caller picked beforehand because the rows quote the members' keys. Member {@code i} is found
     * under {@code key.child(i)}; the key itself finds the table. A group costs nothing until its key
     * is used, however many groups there are.
     */
    void putGrouped(CollectionKey key, List<String> table, List<List<String>> groups);

    Optional<List<String>> find(CollectionKey key);

    StoreStats stats();
}
