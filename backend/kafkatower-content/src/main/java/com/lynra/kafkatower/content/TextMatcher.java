package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.ContentSearchRequest.TextFilter;

import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** A {@link TextFilter} prepared for repeated use: a regex is compiled once, and an inactive filter matches nothing. */
final class TextMatcher {

    static final int MAX_PATTERN_LENGTH = 256;
    private static final long REGEX_BUDGET_NANOS = TimeUnit.MILLISECONDS.toNanos(50);
    private static final TextMatcher INACTIVE = new TextMatcher(null);

    private final Predicate<String> test;

    private TextMatcher(Predicate<String> test) {
        this.test = test;
    }

    /** @throws IllegalArgumentException if the filter is a regex that is too long or does not compile */
    static TextMatcher of(TextFilter filter) {
        if (filter == null || !filter.active()) {
            return INACTIVE;
        }
        boolean caseSensitive = Boolean.TRUE.equals(filter.caseSensitive());
        String text = filter.text();
        ContentSearchRequest.Op op = filter.op() == null ? ContentSearchRequest.Op.CONTAINS : filter.op();
        return new TextMatcher(switch (op) {
            case EQUALS -> caseSensitive ? text::equals : text::equalsIgnoreCase;
            case CONTAINS -> caseSensitive ? actual -> actual.contains(text) : actual -> containsIgnoreCase(actual, text);
            case REGEX -> regex(text, caseSensitive);
        });
    }

    boolean active() {
        return test != null;
    }

    /** True only for an active filter that the text satisfies; a missing text never matches. */
    boolean matches(String actual) {
        return test != null && actual != null && test.test(actual);
    }

    /** True for an inactive filter, so callers can chain filters without checking which are set. */
    boolean accepts(String actual) {
        return test == null || matches(actual);
    }

    private static boolean containsIgnoreCase(String actual, String text) {
        for (int i = 0, last = actual.length() - text.length(); i <= last; i++) {
            if (actual.regionMatches(true, i, text, 0, text.length())) {
                return true;
            }
        }
        return false;
    }

    private static Predicate<String> regex(String text, boolean caseSensitive) {
        if (text.length() > MAX_PATTERN_LENGTH) {
            throw new IllegalArgumentException("A regular expression can be at most " + MAX_PATTERN_LENGTH + " characters long");
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(text, caseSensitive ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("Invalid regular expression: " + e.getDescription(), e);
        }
        return actual -> findWithinBudget(pattern, actual);
    }

    private static boolean findWithinBudget(Pattern pattern, String actual) {
        try {
            return pattern.matcher(new DeadlineCharSequence(actual, System.nanoTime() + REGEX_BUDGET_NANOS)).find();
        } catch (RegexTimeoutException e) {
            return false;
        }
    }
}
