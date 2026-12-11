package com.lynra.kafkatower.content;

/**
 * Wraps the text a regex runs on and aborts the match once its deadline passes. Java's regex
 * engine offers no timeout of its own, and a backtracking pattern can otherwise run for hours.
 */
final class DeadlineCharSequence implements CharSequence {

    private static final int ACCESSES_PER_CLOCK_CHECK = 1024;

    private final CharSequence text;
    private final long deadlineNanos;
    private int accesses;

    DeadlineCharSequence(CharSequence text, long deadlineNanos) {
        this.text = text;
        this.deadlineNanos = deadlineNanos;
    }

    @Override
    public char charAt(int index) {
        if (++accesses % ACCESSES_PER_CLOCK_CHECK == 0 && System.nanoTime() - deadlineNanos > 0) {
            throw new RegexTimeoutException();
        }
        return text.charAt(index);
    }

    @Override
    public int length() {
        return text.length();
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return new DeadlineCharSequence(text.subSequence(start, end), deadlineNanos);
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
