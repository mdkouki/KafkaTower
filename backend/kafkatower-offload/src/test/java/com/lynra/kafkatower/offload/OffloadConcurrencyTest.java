package com.lynra.kafkatower.offload;

import com.lynra.kafkatower.offload.bulk.AggregateOperation;
import com.lynra.kafkatower.offload.bulk.AllOperation;
import com.lynra.kafkatower.offload.bulk.BulkCollectionTools;
import com.lynra.kafkatower.offload.bulk.BulkOperationRegistry;
import com.lynra.kafkatower.offload.bulk.ChunkOperation;
import com.lynra.kafkatower.offload.bulk.CountOperation;
import com.lynra.kafkatower.offload.bulk.DistinctOperation;
import com.lynra.kafkatower.offload.bulk.ExcludeOperation;
import com.lynra.kafkatower.offload.bulk.FilterNumberOperation;
import com.lynra.kafkatower.offload.bulk.FilterOperation;
import com.lynra.kafkatower.offload.bulk.FlatMapOperation;
import com.lynra.kafkatower.offload.bulk.GroupByOperation;
import com.lynra.kafkatower.offload.bulk.MapOperation;
import com.lynra.kafkatower.offload.bulk.ReadBudget;
import com.lynra.kafkatower.offload.bulk.SliceOperation;
import com.lynra.kafkatower.offload.bulk.SortOperation;
import com.lynra.kafkatower.offload.collections.InMemoryCollectionStore;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Many threads offload lists and chain bulk operations on them at once. Every row carries the token of
 * the worker that created it, so a collection that holds a foreign row, or a call that records a
 * foreign collection, shows up as a leak between concurrent tool calls.
 */
class OffloadConcurrencyTest {

    private static final int WORKERS = 16;
    private static final int ROUNDS_PER_WORKER = 60;
    private static final int OPERATION_STEPS = 6;
    private static final long TIGHT_BUDGET_BYTES = 300_000;
    private static final String[] OPERATIONS = {"count", "slice", "filter", "exclude", "group_by", "sort", "distinct",
            "chunk", "map"};

    private final OffloadRecorder recorder = new OffloadRecorder();
    private final CollectionStore store = new InMemoryCollectionStore(600, TIGHT_BUDGET_BYTES);
    private final OffloadingListPresenter presenter = new OffloadingListPresenter(store, recorder, 5);
    private final ReadBudget readBudget = new ReadBudget(200);
    private final BulkCollectionTools bulk = new BulkCollectionTools(store, presenter,
            new BulkOperationRegistry(List.of(new CountOperation(), new SliceOperation(readBudget), new AllOperation(readBudget),
                    new FilterOperation(), new ExcludeOperation(), new FilterNumberOperation(), new GroupByOperation(),
                    new SortOperation(), new DistinctOperation(), new ChunkOperation(), new MapOperation(),
                    new FlatMapOperation(), new AggregateOperation())), recorder);
    private final ConcurrentLinkedQueue<String> problems = new ConcurrentLinkedQueue<>();

    private static List<String> rowsOf(String token, int count) {
        return IntStream.range(0, count).mapToObj(i -> token + "-topic-" + (i % 17) + "." + i + " lag=" + (i * 7 % 1000)).toList();
    }

    private static String argumentFor(String operation) {
        return switch (operation) {
            case "filter", "exclude" -> "topic-1";
            case "group_by" -> "(topic-[0-9]+)";
            case "chunk" -> "9";
            case "slice" -> "0";
            case "map" -> "^(\\S+).*$";
            default -> "";
        };
    }

    private void worker(int worker) {
        String token = "w" + worker;
        for (int round = 0; round < ROUNDS_PER_WORKER; round++) {
            int rows = 40 + round;
            OffloadRecorder.Captured<String> listing = recorder.capture(
                    () -> presenter.block("Rows of " + token, rowsOf(token, rows)));
            for (OffloadedCollection offloaded : listing.recording().offloaded()) {
                if (!listing.result().contains(offloaded.key().value()) || !offloaded.title().contains(token)) {
                    problems.add("listing recorded a foreign or hidden collection: " + offloaded);
                }
                chain(token, offloaded);
            }
        }
    }

    private void chain(String token, OffloadedCollection start) {
        String key = start.key().value();
        for (int step = 0; step < OPERATION_STEPS; step++) {
            String operation = OPERATIONS[(step * 7 + token.length() + key.length()) % OPERATIONS.length];
            String currentKey = key;
            OffloadRecorder.Captured<String> result = recorder.capture(
                    () -> bulk.bulkOperation(currentKey, operation, argumentFor(operation), operation.equals("map") ? "$1" : ""));
            if (result.result().startsWith("Error") && !result.result().contains("unknown or has expired")) {
                problems.add(operation + " failed: " + result.result());
            }
            if (result.result().length() > ToolResultLimiter.MAX_CHARS) {
                problems.add(operation + " returned " + result.result().length() + " characters");
            }
            if (result.recording().offloaded().isEmpty()) {
                return;
            }
            key = result.recording().offloaded().get(0).key().value();
            checkOnlyOwnRows(token, result.recording().offloaded().get(0));
        }
    }

    private void checkOnlyOwnRows(String token, OffloadedCollection collection) {
        store.find(collection.key()).ifPresent(rows -> {
            if (rows.stream().anyMatch(row -> !row.contains(token) && !row.contains("("))) {
                problems.add("collection " + collection.key() + " holds a row of another worker");
            }
        });
    }

    @Test
    void concurrentToolCallsNeverSeeEachOthersCollectionsAndFailOnlyByExpiry() throws Exception {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> workers = new ArrayList<>();
            for (int worker = 0; worker < WORKERS; worker++) {
                int id = worker;
                workers.add(pool.submit(() -> worker(id)));
            }
            for (Future<?> worker : workers) {
                worker.get();
            }
        }

        assertThat(problems).isEmpty();
        assertThat(recorder.finishCall().offloaded()).isEmpty();
        assertThat(store.stats().estimatedBytes()).isLessThanOrEqualTo(TIGHT_BUDGET_BYTES);
        assertThat(store.stats().evictedForSize()).as("the budget is tight on purpose").isPositive();
    }
}
