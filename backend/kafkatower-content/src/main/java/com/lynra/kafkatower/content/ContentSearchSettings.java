package com.lynra.kafkatower.content;

import java.time.Duration;

/**
 * Tunables of the content search, editable by an admin. The cache limits bound memory; the size
 * tiers decide how a topic is searched: up to {@code smallMaxRecords} records (and
 * {@code smallMaxMegabytes} when the size on disk is known) the topic is loaded once and searched
 * from memory, above {@code largeMinRecords} the user must narrow the search first.
 */
public record ContentSearchSettings(int cacheMaxMegabytes, int cacheTtlMinutes, long smallMaxRecords,
                                    int smallMaxMegabytes, long largeMinRecords) {

    public static final String SECTION = "content-search";

    public static final ContentSearchSettings DEFAULTS = new ContentSearchSettings(256, 5, 50_000, 64, 5_000_000);

    private static final long BYTES_PER_MEGABYTE = 1024L * 1024L;
    private static final int MAX_CACHE_MEGABYTES = 8192;
    private static final int MAX_CACHE_TTL_MINUTES = 24 * 60;

    public long cacheMaxBytes() {
        return cacheMaxMegabytes * BYTES_PER_MEGABYTE;
    }

    public Duration cacheTtl() {
        return Duration.ofMinutes(cacheTtlMinutes);
    }

    public long smallMaxBytes() {
        return smallMaxMegabytes * BYTES_PER_MEGABYTE;
    }

    /** @throws IllegalArgumentException naming the first setting that is out of range */
    public void validate() {
        require(cacheMaxMegabytes >= 1 && cacheMaxMegabytes <= MAX_CACHE_MEGABYTES,
                "Cache size must be between 1 and " + MAX_CACHE_MEGABYTES + " MB.");
        require(cacheTtlMinutes >= 1 && cacheTtlMinutes <= MAX_CACHE_TTL_MINUTES,
                "Cache lifetime must be between 1 and " + MAX_CACHE_TTL_MINUTES + " minutes.");
        require(smallMaxRecords >= 1, "The small-topic record limit must be at least 1.");
        require(smallMaxMegabytes >= 1 && smallMaxMegabytes <= cacheMaxMegabytes,
                "The small-topic size limit must be between 1 MB and the cache size.");
        require(largeMinRecords > smallMaxRecords, "The large-topic record limit must be above the small-topic limit.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
