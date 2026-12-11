package com.lynra.kafkatower.offload.collections;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryCollectionStoreTest {

    private static final long MAX_BYTES = 10_000;

    private final AtomicLong nowNanos = new AtomicLong();
    private final CollectionStore store = new InMemoryCollectionStore(Duration.ofMinutes(10), MAX_BYTES, nowNanos::get);

    @Test
    void storedItemsAreRetrievableByTheirKey() {
        CollectionKey key = store.put(List.of("a", "b"));

        assertThat(store.find(key)).contains(List.of("a", "b"));
    }

    @Test
    void keysAreDistinctPerCollection() {
        assertThat(store.put(List.of("a"))).isNotEqualTo(store.put(List.of("a")));
    }

    @Test
    void unknownOrMissingKeyIsEmpty() {
        assertThat(store.find(CollectionKey.random())).isEmpty();
        assertThat(store.find(null)).isEmpty();
    }

    @Test
    void collectionExpiresAfterTheTtl() {
        CollectionKey key = store.put(List.of("a"));

        nowNanos.addAndGet(Duration.ofMinutes(9).toNanos());
        assertThat(store.find(key)).isPresent();

        nowNanos.addAndGet(Duration.ofMinutes(2).toNanos());
        assertThat(store.find(key)).isEmpty();
        assertThat(store.stats().expired()).isEqualTo(1);
    }

    @Test
    void laterChangesToTheSourceListDoNotAffectTheStoredCollection() {
        List<String> source = new ArrayList<>(List.of("a"));
        CollectionKey key = store.put(source);

        source.add("b");

        assertThat(store.find(key)).contains(List.of("a"));
    }

    @Test
    void aCollectionWithManyCharactersCountsAgainstTheBudgetEvenWhenItHasFewItems() {
        CollectionKey key = store.put(List.of("x".repeat((int) MAX_BYTES)));

        assertThat(store.find(key)).isEmpty();
    }

    @Test
    void manySmallItemsCountAgainstTheBudgetThroughTheirObjectOverhead() {
        List<String> tinyItems = java.util.stream.IntStream.range(0, 1_000).mapToObj(i -> "a").toList();

        CollectionKey key = store.put(tinyItems);

        assertThat(store.find(key)).isEmpty();
    }

    @Test
    void groupedCollectionResolvesTheTableUnderItsKeyAndEveryMemberUnderItsOwn() {
        CollectionKey key = CollectionKey.random();

        store.putGrouped(key, List.of("row 0", "row 1"), List.of(List.of("a", "b"), List.of("c")));

        assertThat(store.find(key)).contains(List.of("row 0", "row 1"));
        assertThat(store.find(key.child(0))).contains(List.of("a", "b"));
        assertThat(store.find(key.child(1))).contains(List.of("c"));
    }

    @Test
    void aMemberThatDoesNotExistOrBelongsToAPlainCollectionIsEmpty() {
        CollectionKey grouped = CollectionKey.random();
        store.putGrouped(grouped, List.of("row"), List.of(List.of("a")));
        CollectionKey plain = store.put(List.of("a"));

        assertThat(store.find(grouped.child(1))).isEmpty();
        assertThat(store.find(plain.child(0))).isEmpty();
    }

    @Test
    void aGroupedCollectionIsOneEntryHoweverManyGroupsItHolds() {
        List<List<String>> groups = java.util.stream.IntStream.range(0, 100).mapToObj(i -> List.of("g" + i)).toList();

        store.putGrouped(CollectionKey.random(), List.of("table"), groups);

        assertThat(store.stats().collections()).isEqualTo(1);
    }

    @Test
    void collectionsDroppedForSpaceAreCountedAndTheBytesHeldStayWithinTheBudget() {
        for (int i = 0; i < 50; i++) {
            store.put(List.of("x".repeat(400)));
        }

        StoreStats stats = store.stats();

        assertThat(stats.evictedForSize()).isPositive();
        assertThat(stats.estimatedBytes()).isLessThanOrEqualTo(MAX_BYTES);
        assertThat(stats.collections()).isLessThan(50);
    }

    @Test
    void theCollectionUsedLongestAgoIsTheOneDroppedNotTheNewestOne() {
        CollectionKey oldest = store.put(List.of("x".repeat(1_000)));
        CollectionKey middle = store.put(List.of("x".repeat(1_000)));
        CollectionKey newest = store.put(List.of("x".repeat(1_000)));
        store.find(oldest);

        store.put(List.of("x".repeat(1_000)));
        store.put(List.of("x".repeat(1_000)));

        assertThat(store.find(middle)).isEmpty();
        assertThat(store.find(oldest)).isPresent();
        assertThat(store.find(newest)).isPresent();
    }

    @Test
    void aCollectionJustStoredIsNeverDroppedByTheStoreFillingUp() {
        CollectionKey last = null;
        for (int i = 0; i < 500; i++) {
            last = store.put(java.util.stream.IntStream.range(0, 1 + i % 40).mapToObj(n -> "row-" + n + "x".repeat(50)).toList());

            assertThat(store.find(last)).as("collection %d right after it was stored", i).isPresent();
        }

        assertThat(store.stats().evictedForSize()).isPositive();
    }

    @Test
    void aCollectionLargerThanTheWholeStoreIsNotKeptAndTheRestIsLeftAlone() {
        CollectionKey small = store.put(List.of("a"));

        store.put(List.of("x".repeat((int) MAX_BYTES)));

        assertThat(store.find(small)).isPresent();
    }

    @Test
    void expiredCollectionsAreReleasedEvenIfNobodyAsksForThem() {
        store.put(List.of("a"));
        nowNanos.addAndGet(Duration.ofMinutes(11).toNanos());

        store.put(List.of("b"));

        assertThat(store.stats().collections()).isEqualTo(1);
        assertThat(store.stats().expired()).isEqualTo(1);
    }
}
