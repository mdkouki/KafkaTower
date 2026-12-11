package com.lynra.kafkatower.content;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * One streamed message: {@code records} (matches so far), {@code progress}, {@code done},
 * {@code error}, or {@code refine} (the search was not run because the topic is too large; narrow
 * it using the {@link Refinement}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SearchEvent(String type, List<ContentRecord> records, Long scanned, Integer matched, String message,
                          Refinement refinement) {

    /** What the user can narrow a search by, with the numbers to decide on. */
    public record Refinement(long records, Long oldestTimestamp, Long newestTimestamp,
                             List<PartitionStats> partitions, List<String> suggestions) {
    }

    public record PartitionStats(int partition, long records, Long oldestTimestamp, Long newestTimestamp) {
    }

    public static SearchEvent records(List<ContentRecord> records) {
        return new SearchEvent("records", records, null, null, null, null);
    }

    public static SearchEvent progress(long scanned, int matched) {
        return new SearchEvent("progress", null, scanned, matched, null, null);
    }

    public static SearchEvent done(long scanned, int matched, String message) {
        return new SearchEvent("done", null, scanned, matched, message, null);
    }

    public static SearchEvent error(String message) {
        return new SearchEvent("error", null, null, null, message, null);
    }

    public static SearchEvent refine(String message, Refinement refinement) {
        return new SearchEvent("refine", null, null, null, message, refinement);
    }
}
