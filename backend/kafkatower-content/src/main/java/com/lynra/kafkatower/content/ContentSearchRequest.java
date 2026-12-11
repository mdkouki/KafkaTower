package com.lynra.kafkatower.content;

/**
 * One content search. With {@code offset} set it's a direct read of {@code maxResults} records from
 * that partition+offset; otherwise it's a newest-first scan applying every non-blank filter (AND).
 * {@code from} and {@code to} (epoch milliseconds, both inclusive) narrow a scan to a time window.
 * {@code text} is matched against the key, every header name and value, and the decoded value;
 * any of them matching is enough.
 */
public record ContentSearchRequest(
        String clusterName,
        String topic,
        ContentFormat format,
        Integer partition,
        Long offset,
        Long from,
        Long to,
        TextFilter text,
        TextFilter key,
        HeaderFilter header,
        TextFilter value,
        Integer maxResults,
        Integer maxScan) {

    /** {@code REGEX} matches when the pattern is found anywhere in the text. */
    public enum Op {EQUALS, CONTAINS, REGEX}

    /** Matching ignores case unless {@code caseSensitive} is true. */
    public record TextFilter(Op op, String text, Boolean caseSensitive) {
        public boolean active() {
            return text != null && !text.isEmpty();
        }
    }

    /**
     * Matches a record having a header named {@code key}; if {@code text} is set its value must match
     * too. Without a {@code key}, {@code text} may match any header's name or value.
     */
    public record HeaderFilter(String key, Op op, String text, Boolean caseSensitive) {
        public boolean active() {
            return hasKey() || text != null && !text.isEmpty();
        }

        boolean hasKey() {
            return key != null && !key.isEmpty();
        }
    }

    public boolean hasTimeRange() {
        return from != null || to != null;
    }
}
