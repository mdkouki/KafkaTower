package com.lynra.kafkatower.offload.presentation;

import com.lynra.kafkatower.offload.ToolResultLimiter;
import com.lynra.kafkatower.offload.collections.InMemoryCollectionStore;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class OffloadingListPresenterTest {

    private final CollectionStore store = new InMemoryCollectionStore(600, 1_000_000);
    private final OffloadRecorder recorder = new OffloadRecorder();
    private final OffloadingListPresenter presenter = new OffloadingListPresenter(store, recorder, 5);

    private static List<String> items(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "item-" + i).toList();
    }

    private static List<String> hugeRows(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "row-" + i + " " + "x".repeat(5_000)).toList();
    }

    private static CollectionKey onlyKeyOf(OffloadRecorder.Captured<String> captured) {
        assertThat(captured.recording().offloaded()).hasSize(1);
        CollectionKey key = captured.recording().offloaded().get(0).key();
        assertThat(captured.result()).contains(key.value());
        return key;
    }

    @Test
    void blockWithinTheLimitListsEveryItemAndStoresNothing() {
        String text = presenter.block("Topics", items(5));

        assertThat(text).isEqualTo("Topics (5):\n  - item-1\n  - item-2\n  - item-3\n  - item-4\n  - item-5\n");
    }

    @Test
    void blockOverTheLimitGivesTheCountAndKeyBeforeASnippetOfTheFirstItems() {
        OffloadRecorder.Captured<String> captured = recorder.capture(() -> presenter.block("Topics", items(6)));
        String text = captured.result();

        assertThat(text).startsWith("Topics (6): Collection key: ").contains("Snippet:\n  - item-1\n").contains("  - item-5\n")
                .doesNotContain("item-6").contains("1 more not shown").contains("bulkOperation");
        assertThat(store.find(onlyKeyOf(captured))).contains(items(6));
        assertThat(captured.recording().offloaded().get(0).title()).isEqualTo("Topics");
        assertThat(captured.recording().offloaded().get(0).size()).isEqualTo(6);
    }

    @Test
    void fewRowsThatTogetherAreTooLongAreStoredInsteadOfPrintedInFull() {
        List<String> rows = hugeRows(3);

        OffloadRecorder.Captured<String> captured = recorder.capture(() -> presenter.block("Documents", rows));

        assertThat(captured.result()).startsWith("Documents (3): Collection key: ");
        assertThat(store.find(onlyKeyOf(captured))).contains(rows);
    }

    @Test
    void theKeyAndASnippetStayWellWithinOneToolResultEvenWhenEveryRowIsHuge() {
        String text = presenter.block("Documents", hugeRows(40));

        assertThat(text.length()).isLessThan(ToolResultLimiter.MAX_CHARS / 4);
        assertThat(text.indexOf("Collection key:")).isLessThan(200);
        assertThat(text).contains("row-1 ").contains("...").doesNotContain("x".repeat(OffloadingListPresenter.SNIPPET_ROW_MAX_CHARS + 1));
    }

    @Test
    void completeBlockListsEveryItemWithoutStoringAnything() {
        String text = presenter.completeBlock("Everything", items(7));

        assertThat(text).startsWith("Everything (7):\n  - item-1\n").endsWith("  - item-7\n")
                .doesNotContain("more not shown");
    }

    @Test
    void renderedLengthCountsTheCharactersCompleteBlockPrintsForTheItems() {
        assertThat(OffloadingListPresenter.renderedLength(List.of("ab", "c"))).isEqualTo(("  - ab\n" + "  - c\n").length());
    }

    private static java.util.Map<String, List<String>> groupsOfSizes(int... sizes) {
        java.util.Map<String, List<String>> groups = new java.util.LinkedHashMap<>();
        for (int i = 0; i < sizes.length; i++) {
            int group = i;
            groups.put("group-" + i, IntStream.range(0, sizes[i]).mapToObj(n -> "g" + group + "-item-" + n).toList());
        }
        return groups;
    }

    @Test
    void groupsThatAllFitInlineAreListedInFullAndNothingIsStored() {
        OffloadRecorder.Captured<String> captured = recorder.capture(() -> presenter.groups("Groups", groupsOfSizes(2, 3)));

        assertThat(captured.result()).isEqualTo("Groups (2):\n  - group-0 (2): g0-item-0, g0-item-1\n"
                + "  - group-1 (3): g1-item-0, g1-item-1, g1-item-2\n");
        assertThat(captured.recording().offloaded()).isEmpty();
        assertThat(store.stats().collections()).isZero();
    }

    @Test
    void aGroupOverTheLimitGetsAMemberKeyOfOneStoredCollectionInsteadOfAStoredCollectionOfItsOwn() {
        OffloadRecorder.Captured<String> captured = recorder.capture(() -> presenter.groups("Groups", groupsOfSizes(2, 8)));

        CollectionKey member = onlyKeyOf(captured);
        assertThat(member.isMember()).isTrue();
        assertThat(captured.result()).contains("group-0 (2): g0-item-0, g0-item-1")
                .contains("group-1 (8) [collection key: " + member.value() + ", use bulkOperation");
        assertThat(store.find(member)).contains(groupsOfSizes(2, 8).get("group-1"));
        assertThat(store.stats().collections()).isEqualTo(1);
    }

    @Test
    void manyGroupsComeBackAsASnippetWithOneKeyForTheTableAndStillOneStoredEntry() {
        OffloadRecorder.Captured<String> captured = recorder.capture(
                () -> presenter.groups("Groups", groupsOfSizes(6, 6, 6, 6, 6, 6, 6)));

        CollectionKey table = onlyKeyOf(captured);
        assertThat(table.isMember()).isFalse();
        assertThat(captured.result()).startsWith("Groups (7): Collection key: " + table.value()).contains("2 more not shown");
        List<String> rows = store.find(table).orElseThrow();
        assertThat(rows).hasSize(7);
        for (int group = 0; group < 7; group++) {
            assertThat(rows.get(group)).contains("[collection key: " + table.child(group).value() + ",");
            assertThat(store.find(table.child(group))).contains(groupsOfSizes(6, 6, 6, 6, 6, 6, 6).get("group-" + group));
        }
        assertThat(store.stats().collections()).isEqualTo(1);
    }

    @Test
    void nothingIsRecordedForAListShownInFull() {
        OffloadRecorder.Captured<String> captured = recorder.capture(() -> presenter.block("Topics", items(5)));

        assertThat(captured.recording().offloaded()).isEmpty();
    }

    @Test
    void emptyBlockSaysNone() {
        assertThat(presenter.block("Topics", List.of())).isEqualTo("Topics (0): (none)\n");
    }

    @Test
    void inlineWithinTheLimitJoinsEveryItem() {
        assertThat(presenter.inline("producers", List.of("a", "b"))).isEqualTo("producers (2): a, b");
    }

    @Test
    void inlineOverTheLimitPutsTheKeyBeforeASnippetOfTheFirstItems() {
        OffloadRecorder.Captured<String> captured = recorder.capture(() -> presenter.inline("producers", items(8)));

        assertThat(captured.result()).startsWith("producers (8) [collection key: ")
                .endsWith("]: item-1, item-2, item-3, item-4, item-5, ... +3 more");
        assertThat(store.find(onlyKeyOf(captured))).contains(items(8));
    }

    @Test
    void emptyInlineSaysNone() {
        assertThat(presenter.inline("producers", List.of())).isEqualTo("producers (0): (none)");
    }
}
