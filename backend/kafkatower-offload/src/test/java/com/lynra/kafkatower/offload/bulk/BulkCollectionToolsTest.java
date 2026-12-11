package com.lynra.kafkatower.offload.bulk;

import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.InMemoryCollectionStore;
import com.lynra.kafkatower.offload.bulk.AggregateOperation;
import com.lynra.kafkatower.offload.bulk.AllOperation;
import com.lynra.kafkatower.offload.bulk.BulkOperationRegistry;
import com.lynra.kafkatower.offload.bulk.ChunkOperation;
import com.lynra.kafkatower.offload.bulk.CountOperation;
import com.lynra.kafkatower.offload.bulk.FilterOperation;
import com.lynra.kafkatower.offload.bulk.GroupByOperation;
import com.lynra.kafkatower.offload.bulk.ReadBudget;
import com.lynra.kafkatower.offload.bulk.SliceOperation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class BulkCollectionToolsTest {

    private final CollectionStore store = new InMemoryCollectionStore(600, 100_000);
    private final OffloadRecorder recorder = new OffloadRecorder();
    private final OffloadingListPresenter presenter = new OffloadingListPresenter(store, recorder, 5);
    private final ReadBudget readBudget = new ReadBudget(30);
    private final BulkCollectionTools tools = new BulkCollectionTools(store, presenter,
            new BulkOperationRegistry(List.of(new CountOperation(), new SliceOperation(readBudget), new FilterOperation(),
                    new GroupByOperation(), new ChunkOperation(), new AggregateOperation(), new AllOperation(readBudget))), recorder);

    private String storeTopics(int count) {
        return store.put(IntStream.rangeClosed(1, count)
                .mapToObj(i -> (i % 2 == 0 ? "orders." : "payments.") + i).toList()).value();
    }

    private OffloadRecorder.Captured<String> run(String key, String operation, String expression, String parameter) {
        return recorder.capture(() -> tools.bulkOperation(key, operation, expression, parameter));
    }

    private static String firstOffloadedKey(OffloadRecorder.Captured<String> captured) {
        assertThat(captured.recording().offloaded()).isNotEmpty();
        return captured.recording().offloaded().get(0).key().value();
    }

    @Test
    void countAnswersWithTheNumberOnly() {
        assertThat(tools.bulkOperation(storeTopics(40), "count", "", "")).isEqualTo("40");
    }

    @Test
    void countWithAnExpressionAnswersHowManyItemsMatch() {
        assertThat(tools.bulkOperation(storeTopics(40), "count", "^orders", "")).isEqualTo("20");
    }

    @Test
    void aSmallResultIsReturnedInlineWithoutAKey() {
        String result = tools.bulkOperation(storeTopics(40), "slice", "10", "3");

        assertThat(result).isEqualTo("Result of slice (3):\n  - payments.11"
                + "\n  - orders.12\n  - payments.13\n");
    }

    @Test
    void aLargeResultIsStoredAgainSoItCanBeChained() {
        OffloadRecorder.Captured<String> filtered = run(storeTopics(40), "filter", "^orders", "");

        assertThat(filtered.result()).startsWith("Result of filter (20):").contains("15 more not shown");
        assertThat(tools.bulkOperation(firstOffloadedKey(filtered), "count", "", "")).isEqualTo("20");
    }

    @Test
    void groupByListsEachGroupWithItsOwnKey() {
        OffloadRecorder.Captured<String> groups = run(storeTopics(40), "group_by", "^(\\w+)\\.", "");

        assertThat(groups.result()).startsWith("Result of group_by: groups (2):");
        assertThat(groups.recording().offloaded()).hasSize(2);
        CollectionKey first = groups.recording().offloaded().get(0).key();
        assertThat(first.isMember()).isTrue();
        assertThat(groups.result()).contains(first.value());
        assertThat(tools.bulkOperation(first.value(), "count", "", "")).isEqualTo("20");
    }

    @Test
    void chunkingALongListStoresOneEntryHoweverManyChunksItMakes() {
        CollectionKey key = CollectionKey.parse(storeTopics(36)).orElseThrow();
        long before = store.stats().collections();

        OffloadRecorder.Captured<String> chunks = run(key.value(), "chunk", "6", "");

        assertThat(chunks.result()).startsWith("Result of chunk: groups (6):").contains("1 more not shown");
        assertThat(store.stats().collections() - before).isEqualTo(1);
        CollectionKey table = chunks.recording().offloaded().get(0).key();
        String rows = tools.bulkOperation(table.value(), "all", "", "");
        assertThat(rows).contains("[collection key: " + table.child(4).value() + ",");
        assertThat(tools.bulkOperation(table.child(4).value(), "count", "", "")).isEqualTo("6");
    }

    @Test
    void aGroupWithinTheLimitIsListedInFullInsteadOfStored() {
        String groups = tools.bulkOperation(store.put(List.of("a.1", "a.2", "b.1")).value(), "group_by", "^(\\w+)\\.", "");

        assertThat(groups).contains("a (2): a.1, a.2").contains("b (1): b.1").doesNotContain("collection key");
    }

    @Test
    void chunkGivesEveryChunkItsOwnKey() {
        String chunks = tools.bulkOperation(storeTopics(12), "chunk", "6", "");

        assertThat(chunks).startsWith("Result of chunk: groups (2):").contains("chunk 1 (items 1-6) (6) [collection key:");
    }

    @Test
    void slicePrintsAPageLongerThanTheInlineLimitInFull() {
        String result = tools.bulkOperation(storeTopics(40), "slice", "10", "8");

        assertThat(result).startsWith("Result of slice (8):").contains("  - payments.11\n").contains("  - orders.18\n")
                .doesNotContain("more not shown").doesNotContain("collection key");
    }

    @Test
    void allIsRefusedForARowsTooLongForOneToolResultAndSuggestsSlice() {
        String key = store.put(List.of("a".repeat(3_000), "b".repeat(3_000), "c".repeat(3_000))).value();

        assertThat(tools.bulkOperation(key, "all", "", "")).startsWith("Error:").contains("characters").contains("slice");
    }

    @Test
    void allPrintsTheWholeCollectionWithoutASnippetOrAKey() {
        String result = tools.bulkOperation(storeTopics(12), "all", "", "");

        assertThat(result).startsWith("Result of all (12):").contains("  - payments.1\n").contains("  - orders.12\n")
                .doesNotContain("more not shown").doesNotContain("collection key");
    }

    @Test
    void allIsRefusedForACollectionOverTheMaximum() {
        assertThat(tools.bulkOperation(storeTopics(31), "all", "", "")).startsWith("Error:").contains("31 items");
    }

    @Test
    void anUnknownKeyTellsTheLlmToRerunTheOriginalTool() {
        assertThat(tools.bulkOperation("gone", "count", "", "")).startsWith("Error:").contains("unknown or has expired");
        assertThat(tools.bulkOperation(CollectionKey.random().value(), "count", "", "")).contains("unknown or has expired");
    }

    @Test
    void openingACollectionIsRecordedSoItCountsAsRead() {
        CollectionKey key = CollectionKey.parse(storeTopics(6)).orElseThrow();

        OffloadRecorder.Captured<String> captured = run(key.value(), "count", "", "");

        assertThat(captured.recording().opened()).containsExactly(key);
    }

    @Test
    void aMissingCollectionIsNotRecordedAsOpened() {
        OffloadRecorder.Captured<String> captured = run(CollectionKey.random().value(), "count", "", "");

        assertThat(captured.recording().opened()).isEmpty();
    }

    @Test
    void anUnknownOperationListsTheAvailableOnes() {
        assertThat(tools.bulkOperation(storeTopics(6), "explode", "", ""))
                .startsWith("Error: unknown operation 'explode'").contains("count").contains("filter");
    }

    @Test
    void operationNamesAreMatchedIgnoringCaseAndWhitespace() {
        assertThat(tools.bulkOperation(storeTopics(6), " COUNT ", "", "")).isEqualTo("6");
    }

    @Test
    void anArgumentTheOperationDoesNotUseIsRejectedInsteadOfIgnored() {
        String key = storeTopics(12);

        assertThat(tools.bulkOperation(key, "filter", "^orders", "count"))
                .isEqualTo("Error: 'filter' takes no parameter (got 'count'). Remove it and call again.");
        assertThat(tools.bulkOperation(key, "all", "^orders", "")).startsWith("Error: 'all' takes no expression");
        assertThat(tools.bulkOperation(key, "count", "", "regex_match")).startsWith("Error: 'count' takes no parameter");
    }

    @Test
    void blankArgumentsCountAsNotProvided() {
        assertThat(tools.bulkOperation(storeTopics(12), "all", "  ", null)).startsWith("Result of all (12):");
    }

    @Test
    void badArgumentsAreReportedAsAnErrorNotThrown() {
        assertThat(tools.bulkOperation(storeTopics(6), "filter", "(", "")).startsWith("Error: Invalid regex");
    }
}
