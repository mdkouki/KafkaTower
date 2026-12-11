package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.ContentSearchRequest.Op;
import com.lynra.kafkatower.content.ContentSearchRequest.TextFilter;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextMatcherTest {

    private static TextMatcher matcher(Op op, String text, Boolean caseSensitive) {
        return TextMatcher.of(new TextFilter(op, text, caseSensitive));
    }

    @Test
    void equalsIsCaseInsensitiveByDefault() {
        assertTrue(matcher(Op.EQUALS, "Order-1", null).matches("order-1"));
        assertFalse(matcher(Op.EQUALS, "Order-1", null).matches("order-10"));
    }

    @Test
    void equalsCanBeCaseSensitive() {
        assertTrue(matcher(Op.EQUALS, "Order-1", true).matches("Order-1"));
        assertFalse(matcher(Op.EQUALS, "Order-1", true).matches("order-1"));
    }

    @Test
    void containsIsCaseInsensitiveByDefault() {
        assertTrue(matcher(Op.CONTAINS, "PAID", null).matches("{\"status\":\"paid\"}"));
        assertFalse(matcher(Op.CONTAINS, "refund", null).matches("{\"status\":\"paid\"}"));
    }

    @Test
    void containsCanBeCaseSensitive() {
        assertTrue(matcher(Op.CONTAINS, "paid", true).matches("{\"status\":\"paid\"}"));
        assertFalse(matcher(Op.CONTAINS, "PAID", true).matches("{\"status\":\"paid\"}"));
    }

    @Test
    void anUnsetOperatorMeansContains() {
        assertTrue(matcher(null, "id", null).matches("order-id-1"));
    }

    @Test
    void regexFindsThePatternAnywhereInTheText() {
        assertTrue(matcher(Op.REGEX, "order-\\d{3}", null).matches("new ORDER-123 placed"));
        assertFalse(matcher(Op.REGEX, "^order-\\d{3}$", null).matches("new ORDER-123 placed"));
    }

    @Test
    void regexCanBeCaseSensitive() {
        assertFalse(matcher(Op.REGEX, "order", true).matches("ORDER"));
        assertTrue(matcher(Op.REGEX, "order", false).matches("ORDER"));
    }

    @Test
    void invalidRegexIsRejectedWithItsReason() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> matcher(Op.REGEX, "(unclosed", null));
        assertTrue(e.getMessage().startsWith("Invalid regular expression"), e.getMessage());
    }

    @Test
    void overlongRegexIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> matcher(Op.REGEX, "a".repeat(TextMatcher.MAX_PATTERN_LENGTH + 1), null));
        matcher(Op.REGEX, "a".repeat(TextMatcher.MAX_PATTERN_LENGTH), null);
    }

    @Test
    void catastrophicBacktrackingIsCutOffAndCountsAsNoMatch() {
        TextMatcher pathological = matcher(Op.REGEX, "(a+)+$", null);
        String input = "a".repeat(5_000) + "!";

        boolean matched = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> pathological.matches(input));

        assertFalse(matched);
    }

    @Test
    void anInactiveFilterAcceptsEverythingButMatchesNothing() {
        TextMatcher inactive = TextMatcher.of(new TextFilter(Op.CONTAINS, "", null));

        assertFalse(inactive.active());
        assertTrue(inactive.accepts("anything"));
        assertTrue(inactive.accepts(null));
        assertFalse(inactive.matches("anything"));
        assertEquals(inactive.active(), TextMatcher.of(null).active());
    }

    @Test
    void anActiveFilterNeverMatchesAMissingText() {
        assertFalse(matcher(Op.CONTAINS, "x", null).matches(null));
        assertFalse(matcher(Op.CONTAINS, "x", null).accepts(null));
    }
}
