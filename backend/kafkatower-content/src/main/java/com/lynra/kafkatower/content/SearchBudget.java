package com.lynra.kafkatower.content;

import java.time.Duration;
import java.time.Instant;
import java.util.function.BooleanSupplier;

/** The limits of one search: results, scanned records, wall-clock time, and the client going away. */
final class SearchBudget {

    private static final int DEFAULT_MAX_RESULTS = 200;
    private static final int HARD_MAX_RESULTS = 1_000;
    private static final long DEFAULT_MAX_SCAN = 100_000;
    private static final long HARD_MAX_SCAN = 5_000_000;
    private static final Duration TIME_LIMIT = Duration.ofSeconds(60);

    private final BooleanSupplier cancelled;
    private final Instant deadline = Instant.now().plus(TIME_LIMIT);
    private final int maxResults;
    private final long maxScan;

    SearchBudget(ContentSearchRequest request, BooleanSupplier cancelled) {
        this.cancelled = cancelled;
        this.maxResults = (int) clamp(request.maxResults(), DEFAULT_MAX_RESULTS, HARD_MAX_RESULTS);
        this.maxScan = clamp(request.maxScan(), DEFAULT_MAX_SCAN, HARD_MAX_SCAN);
    }

    int maxResults() {
        return maxResults;
    }

    long maxScan() {
        return maxScan;
    }

    boolean cancelled() {
        return cancelled.getAsBoolean();
    }

    boolean stopped() {
        return cancelled() || Instant.now().isAfter(deadline);
    }

    private static long clamp(Integer requested, long defaultValue, long max) {
        return requested == null || requested < 1 ? defaultValue : Math.min(requested, max);
    }
}
