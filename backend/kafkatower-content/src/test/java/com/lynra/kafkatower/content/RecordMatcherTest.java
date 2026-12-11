package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.ContentSearchRequest.HeaderFilter;
import com.lynra.kafkatower.content.ContentSearchRequest.Op;
import com.lynra.kafkatower.content.ContentSearchRequest.TextFilter;
import org.junit.jupiter.api.Test;

import static com.lynra.kafkatower.content.TestRecords.header;
import static com.lynra.kafkatower.content.TestRecords.record;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecordMatcherTest {

    private static final RawRecord ORDER = record(0, 7, "customer-42", "{\"status\":\"PAID\"}",
            header("trace-id", "abc-123"), header("source", "web"));

    private static RecordMatcher matcher(TextFilter text, TextFilter key, HeaderFilter header, TextFilter value) {
        ContentSearchRequest request = new ContentSearchRequest("c", "t", ContentFormat.JSON, null, null, null, null,
                text, key, header, value, null, null);
        return RecordMatcher.create(request, PayloadDecoder.create(ContentFormat.JSON, null));
    }

    private static TextFilter contains(String text) {
        return new TextFilter(Op.CONTAINS, text, null);
    }

    private static boolean matches(RecordMatcher matcher, RawRecord record) {
        return matcher.matchOrNull(record) != null;
    }

    @Test
    void withoutFiltersEveryRecordMatches() {
        assertTrue(matches(matcher(null, null, null, null), ORDER));
    }

    @Test
    void textMatchesTheKey() {
        assertTrue(matches(matcher(contains("CUSTOMER-42"), null, null, null), ORDER));
    }

    @Test
    void textMatchesAHeaderValue() {
        assertTrue(matches(matcher(contains("abc-123"), null, null, null), ORDER));
    }

    @Test
    void textMatchesAHeaderName() {
        assertTrue(matches(matcher(contains("trace-id"), null, null, null), ORDER));
    }

    @Test
    void textMatchesTheDecodedValue() {
        assertTrue(matches(matcher(contains("paid"), null, null, null), ORDER));
    }

    @Test
    void textFoundNowhereDoesNotMatch() {
        assertFalse(matches(matcher(contains("refund"), null, null, null), ORDER));
    }

    @Test
    void textIsCombinedWithTheOtherFiltersByAnd() {
        assertTrue(matches(matcher(contains("web"), contains("customer"), null, contains("paid")), ORDER));
        assertFalse(matches(matcher(contains("web"), contains("someone-else"), null, null), ORDER));
    }

    @Test
    void regexTextSearchesAcrossSources() {
        TextFilter regex = new TextFilter(Op.REGEX, "^abc-\\d+$", null);
        assertTrue(matches(matcher(regex, null, null, null), ORDER));
    }

    @Test
    void headerWithKeyNeedsThatHeader() {
        assertTrue(matches(matcher(null, null, new HeaderFilter("trace-id", null, null, null), null), ORDER));
        assertFalse(matches(matcher(null, null, new HeaderFilter("missing", null, null, null), null), ORDER));
    }

    @Test
    void headerWithKeyAndTextNeedsThatHeaderToHaveThatValue() {
        assertTrue(matches(matcher(null, null, new HeaderFilter("trace-id", Op.EQUALS, "ABC-123", null), null), ORDER));
        assertFalse(matches(matcher(null, null, new HeaderFilter("trace-id", Op.EQUALS, "web", null), null), ORDER));
        assertFalse(matches(matcher(null, null, new HeaderFilter("source", Op.EQUALS, "ABC-123", true), null), ORDER));
    }

    @Test
    void headerWithoutKeyMatchesAnyHeaderValue() {
        assertTrue(matches(matcher(null, null, new HeaderFilter(null, Op.CONTAINS, "web", null), null), ORDER));
    }

    @Test
    void headerWithoutKeyMatchesAnyHeaderName() {
        assertTrue(matches(matcher(null, null, new HeaderFilter("", Op.CONTAINS, "SOURCE", null), null), ORDER));
        assertFalse(matches(matcher(null, null, new HeaderFilter("", Op.CONTAINS, "nothing", null), null), ORDER));
    }

    @Test
    void headerFilterNeverMatchesARecordWithoutHeaders() {
        assertFalse(matches(matcher(null, null, new HeaderFilter(null, Op.CONTAINS, "web", null), null), record(0, 1, "k", "{}")));
    }

    @Test
    void anEmptyHeaderFilterIsIgnored() {
        assertTrue(matches(matcher(null, null, new HeaderFilter("", Op.CONTAINS, "", null), null), record(0, 1, "k", "{}")));
    }

    @Test
    void aTombstoneHasNoValueToMatchButKeepsItsKey() {
        RawRecord tombstone = record(0, 3, "customer-42", null);

        assertFalse(matches(matcher(null, null, null, contains("paid")), tombstone));
        ContentRecord found = matcher(null, new TextFilter(Op.EQUALS, "customer-42", null), null, null).matchOrNull(tombstone);
        assertNotNull(found);
        assertNull(found.value());
    }

    @Test
    void theMatchCarriesTheDecodedValueKeyAndHeaders() {
        ContentRecord found = matcher(null, null, null, contains("paid")).matchOrNull(ORDER);

        assertEquals("{\"status\":\"PAID\"}", found.value());
        assertEquals("customer-42", found.key());
        assertEquals("trace-id", found.headers().get(0).key());
        assertEquals("abc-123", found.headers().get(0).value());
        assertEquals(7, found.offset());
    }

    @Test
    void oversizedValuesAreTruncated() {
        RawRecord big = record(0, 1, "k", "x".repeat(RecordMatcher.MAX_VALUE_CHARS + 10));

        ContentRecord found = matcher(null, null, null, null).matchOrNull(big);

        assertTrue(found.truncated());
        assertEquals(RecordMatcher.MAX_VALUE_CHARS, found.value().length());
    }

    @Test
    void invalidRegexFailsWhenTheMatcherIsCreated() {
        assertThrows(IllegalArgumentException.class, () -> matcher(new TextFilter(Op.REGEX, "[", null), null, null, null));
    }
}
