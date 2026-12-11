package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.ContentSearchRequest.HeaderFilter;
import com.lynra.kafkatower.content.ContentSearchRequest.Op;
import com.lynra.kafkatower.content.ContentSearchRequest.TextFilter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Applies a search's filters to raw records and turns the ones that match into displayable
 * {@link ContentRecord}s. Every filter that is set must match (AND); the value is decoded at most once.
 */
public final class RecordMatcher {

    static final int MAX_VALUE_CHARS = 64 * 1024;

    private final PayloadDecoder decoder;
    private final TextMatcher anywhere;
    private final TextMatcher key;
    private final TextMatcher value;
    private final HeaderMatcher header;

    private RecordMatcher(PayloadDecoder decoder, ContentSearchRequest request) {
        this.decoder = decoder;
        this.anywhere = TextMatcher.of(request.text());
        this.key = TextMatcher.of(request.key());
        this.value = TextMatcher.of(request.value());
        this.header = request.header() != null && request.header().active() ? new HeaderMatcher(request.header()) : null;
    }

    /** @throws IllegalArgumentException if a regex filter is too long or invalid */
    public static RecordMatcher create(ContentSearchRequest request, PayloadDecoder decoder) {
        return new RecordMatcher(decoder, request);
    }

    /** The displayable record, or null when {@code record} does not satisfy every filter. */
    ContentRecord matchOrNull(RawRecord record) {
        String keyText = utf8(record.key());
        if (!key.accepts(keyText) || (header != null && !header.matchesAny(record))) {
            return null;
        }
        boolean needsValue = value.active() || anywhere.active();
        PayloadDecoder.Decoded decoded = needsValue ? decode(record) : null;
        String valueText = decoded == null ? null : decoded.text();
        if (!value.accepts(valueText) || (anywhere.active() && !anywhereMatches(record, keyText, valueText))) {
            return null;
        }
        return toContent(record, needsValue ? decoded : decode(record));
    }

    /** The displayable form of {@code record} regardless of any filter. */
    ContentRecord toContent(RawRecord record) {
        return toContent(record, decode(record));
    }

    private boolean anywhereMatches(RawRecord record, String keyText, String valueText) {
        if (anywhere.matches(keyText) || anywhere.matches(valueText)) {
            return true;
        }
        return record.headers().stream()
                .anyMatch(h -> anywhere.matches(h.key()) || anywhere.matches(utf8(h.value())));
    }

    private PayloadDecoder.Decoded decode(RawRecord record) {
        return record.value() == null ? null : decoder.decode(record.value());
    }

    private static ContentRecord toContent(RawRecord record, PayloadDecoder.Decoded decoded) {
        String text = decoded == null ? null : decoded.text();
        boolean truncated = text != null && text.length() > MAX_VALUE_CHARS;
        if (truncated) {
            text = text.substring(0, MAX_VALUE_CHARS);
        }
        List<ContentRecord.Header> headers = new ArrayList<>();
        record.headers().forEach(h -> headers.add(new ContentRecord.Header(h.key(), utf8(h.value()))));
        return new ContentRecord(record.partition(), record.offset(), record.timestamp(), utf8(record.key()), headers,
                text, decoded == null || decoded.decoded(), truncated);
    }

    private static String utf8(byte[] bytes) {
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    private static final class HeaderMatcher {
        private final TextMatcher name;
        private final TextMatcher text;
        private final boolean named;

        HeaderMatcher(HeaderFilter filter) {
            this.named = filter.hasKey();
            this.name = TextMatcher.of(new TextFilter(Op.EQUALS, filter.key(), filter.caseSensitive()));
            this.text = TextMatcher.of(new TextFilter(filter.op(), filter.text(), filter.caseSensitive()));
        }

        boolean matchesAny(RawRecord record) {
            return record.headers().stream().anyMatch(this::matches);
        }

        private boolean matches(RawRecord.Header h) {
            String headerValue = utf8(h.value());
            if (named) {
                return name.matches(h.key()) && text.accepts(headerValue);
            }
            return text.matches(h.key()) || text.matches(headerValue);
        }
    }
}
