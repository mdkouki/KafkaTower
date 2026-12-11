package com.lynra.kafkatower.content;

import org.apache.kafka.common.TopicPartition;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Walks each partition backwards from the end of its window in aligned chunks, round-robin across
 * partitions, so the newest records surface first and every chunk's matches are reported at once.
 */
final class ScanEngine {

    private final ChunkReader reader;
    private final RecordMatcher matcher;
    private final SearchBudget budget;
    private final Consumer<SearchEvent> sink;
    private long scanned;
    private int matched;

    ScanEngine(ChunkReader reader, RecordMatcher matcher, SearchBudget budget, Consumer<SearchEvent> sink) {
        this.reader = reader;
        this.matcher = matcher;
        this.budget = budget;
        this.sink = sink;
    }

    /** Reads every chunk that can be cached so that the scan, and later searches, are served from memory. */
    void preload(List<ScanWindow> windows) {
        for (ScanWindow window : windows) {
            long to = window.end();
            while (to > window.start() && !budget.stopped()) {
                ChunkRequest chunk = ChunkRequest.ending(window.partition(), to, window.start());
                if (chunk.cacheable()) {
                    reader.read(chunk);
                }
                to = chunk.from();
            }
        }
    }

    void scan(List<ScanWindow> windows) {
        Map<TopicPartition, Long> cursor = new HashMap<>();
        Map<TopicPartition, Long> windowStart = new HashMap<>();
        Deque<TopicPartition> active = new ArrayDeque<>();
        for (ScanWindow window : windows) {
            if (!window.isEmpty()) {
                cursor.put(window.partition(), window.end());
                windowStart.put(window.partition(), window.start());
                active.add(window.partition());
            }
        }
        while (!active.isEmpty() && matched < budget.maxResults() && scanned < budget.maxScan() && !budget.stopped()) {
            TopicPartition partition = active.poll();
            ChunkRequest chunk = ChunkRequest.ending(partition, cursor.get(partition), windowStart.get(partition));
            List<RawRecord> records = reader.read(chunk).records();
            scanned += records.size();
            List<ContentRecord> found = newestFirstMatches(records);
            cursor.put(partition, chunk.from());
            if (chunk.from() > windowStart.get(partition)) {
                active.add(partition);
            }
            if (!found.isEmpty()) {
                sink.accept(SearchEvent.records(found));
            }
            sink.accept(SearchEvent.progress(scanned, matched));
        }
        sink.accept(SearchEvent.done(scanned, matched, stopReason(!active.isEmpty())));
    }

    private List<ContentRecord> newestFirstMatches(List<RawRecord> records) {
        List<ContentRecord> found = new ArrayList<>();
        for (int i = records.size() - 1; i >= 0 && matched < budget.maxResults(); i--) {
            ContentRecord match = matcher.matchOrNull(records.get(i));
            if (match != null) {
                found.add(match);
                matched++;
            }
        }
        return found;
    }

    private String stopReason(boolean partitionsLeft) {
        if (matched >= budget.maxResults()) return "Result limit (" + budget.maxResults() + ") reached";
        if (scanned >= budget.maxScan()) return "Scan limit (" + budget.maxScan() + " records) reached";
        if (partitionsLeft && !budget.cancelled()) return "Time limit reached";
        return null;
    }
}
