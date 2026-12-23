package com.lynra.kafkatower.ownership;

/** Limits and defaults of the ownership feature; the configurable ones are read by {@link OwnershipSettings}. */
public final class OwnershipLimits {

    public static final int MAX_REASON_LENGTH = 1000;
    public static final int MAX_COMMENT_LENGTH = 1000;
    public static final int DEFAULT_CSV_MAX_ROWS = 10_000;
    public static final int DEFAULT_AGING_THRESHOLD_DAYS = 14;
    public static final int MAX_PAGE_SIZE = 200;
    public static final int MAX_PICKER_RESULTS = 50;
    /** The most topics one bulk request or bulk admin action may name or select. */
    public static final int MAX_TOPICS_PER_BULK = 100;

    private OwnershipLimits() {
    }
}
