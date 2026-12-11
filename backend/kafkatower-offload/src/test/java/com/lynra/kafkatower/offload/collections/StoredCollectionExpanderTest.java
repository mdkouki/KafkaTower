package com.lynra.kafkatower.offload.collections;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StoredCollectionExpanderTest {

    private final CollectionStore store = new InMemoryCollectionStore(Duration.ofMinutes(10), 1_000_000, () -> 0L);
    private final StoredCollectionExpander expander = new StoredCollectionExpander(store);

    @Test
    void aMarkerIsReplacedByEveryItemOfTheStoredList() {
        CollectionKey key = store.put(List.of("orders.a", "orders.b", "orders.c", "orders.d", "orders.e", "orders.f", "orders.g"));

        String answer = expander.expand("7 topics match:\n" + CollectionReference.markerFor(key) + "\nDone.");

        assertThat(answer).isEqualTo("7 topics match:\n- orders.a\n- orders.b\n- orders.c\n- orders.d\n- orders.e\n- orders.f\n- orders.g\nDone.");
    }

    @Test
    void severalMarkersAreEachExpanded() {
        CollectionKey first = store.put(List.of("a"));
        CollectionKey second = store.put(List.of("b"));

        assertThat(expander.expand(CollectionReference.markerFor(first) + " / " + CollectionReference.markerFor(second)))
                .isEqualTo("- a / - b");
    }

    @Test
    void anUnknownOrExpiredKeySaysTheListIsGoneInsteadOfInventingOne() {
        assertThat(expander.expand(CollectionReference.markerFor(CollectionKey.random())))
                .isEqualTo(StoredCollectionExpander.EXPIRED_LIST);
        assertThat(expander.expand("[[collection:deadbeef]]")).isEqualTo(StoredCollectionExpander.EXPIRED_LIST);
    }

    @Test
    void itemsWithRegexReplacementCharactersAreKeptLiteral() {
        CollectionKey key = store.put(List.of("cost $1 \\n"));

        assertThat(expander.expand(CollectionReference.markerFor(key))).isEqualTo("- cost $1 \\n");
    }

    @Test
    void textWithoutMarkersAndNullPassThroughUnchanged() {
        assertThat(expander.expand("plain answer")).isEqualTo("plain answer");
        assertThat(expander.expand(null)).isNull();
    }
}
