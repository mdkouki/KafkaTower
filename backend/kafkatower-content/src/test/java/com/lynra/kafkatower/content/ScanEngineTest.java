package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.ContentSearchRequest.Op;
import com.lynra.kafkatower.content.ContentSearchRequest.TextFilter;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScanEngineTest {

    private final TopicPartition p0 = new TopicPartition("t", 0);
    private final TopicPartition p1 = new TopicPartition("t", 1);
    private final List<ChunkRequest> requests = new ArrayList<>();
    private final List<SearchEvent> events = new ArrayList<>();

    private final ChunkReader reader = request -> {
        requests.add(request);
        List<RawRecord> records = new ArrayList<>();
        for (long offset = request.from(); offset < request.to(); offset++) {
            records.add(TestRecords.record(request.partition().partition(), offset, "k" + offset, "v"));
        }
        return new ChunkRead(records, true);
    };

    private ScanEngine engine(ContentSearchRequest request) {
        return new ScanEngine(reader, RecordMatcher.create(request, PayloadDecoder.plain()),
                new SearchBudget(request, () -> false), events::add);
    }

    private static ContentSearchRequest nothingMatches() {
        return request(new TextFilter(Op.EQUALS, "no-such-key", null), null, null);
    }

    private static ContentSearchRequest request(TextFilter key, Integer maxResults, Integer maxScan) {
        return new ContentSearchRequest("c", "t", ContentFormat.STRING, null, null, null, null, null, key, null, null, maxResults, maxScan);
    }

    private List<Long> matchedOffsets() {
        return events.stream().filter(e -> e.type().equals("records")).flatMap(e -> e.records().stream())
                .map(ContentRecord::offset).toList();
    }

    private SearchEvent done() {
        return events.get(events.size() - 1);
    }

    @Test
    void chunksAreAlignedToMultiplesOfTheChunkSizeFromTheTopDown() {
        engine(nothingMatches()).scan(List.of(new ScanWindow(p0, 0, 1_200)));

        assertEquals(List.of(1_000L, 500L, 0L), requests.stream().map(ChunkRequest::chunkStart).toList());
        assertEquals(List.of(1_200L, 1_000L, 500L), requests.stream().map(ChunkRequest::to).toList());
    }

    @Test
    void partitionsAreWalkedRoundRobinNewestFirst() {
        ScanEngine engine = engine(request(new TextFilter(Op.EQUALS, "k499", null), null, null));

        engine.scan(List.of(new ScanWindow(p0, 0, 600), new ScanWindow(p1, 0, 600)));

        assertEquals(List.of(p0, p1, p0, p1), requests.stream().map(ChunkRequest::partition).toList());
        assertEquals(List.of(499L, 499L), matchedOffsets());
    }

    @Test
    void theWindowStartBoundsTheReadAndStopsTheWalk() {
        engine(nothingMatches()).scan(List.of(new ScanWindow(p0, 730, 1_000)));

        assertEquals(1, requests.size());
        assertEquals(730, requests.get(0).from());
        assertEquals(270, done().scanned());
    }

    @Test
    void emptyWindowsAreNotRead() {
        engine(nothingMatches()).scan(List.of(new ScanWindow(p0, 5, 5)));

        assertTrue(requests.isEmpty());
        assertEquals("done", done().type());
    }

    @Test
    void stopsAtTheResultLimitWithNewestRecordsFirst() {
        engine(request(new TextFilter(Op.CONTAINS, "k", null), 3, null)).scan(List.of(new ScanWindow(p0, 0, 1_200)));

        assertEquals(List.of(1_199L, 1_198L, 1_197L), matchedOffsets());
        assertEquals("Result limit (3) reached", done().message());
    }

    @Test
    void everyRecordReadCountsTowardsTheScanLimitWhereverItCameFrom() {
        engine(request(new TextFilter(Op.EQUALS, "nothing", null), null, 600)).scan(List.of(new ScanWindow(p0, 0, 1_500)));

        assertEquals("Scan limit (600 records) reached", done().message());
        assertEquals(1_000, done().scanned());
    }

    @Test
    void preloadReadsOnlyTheChunksThatCanBeCached() {
        engine(request(null, null, null)).preload(List.of(new ScanWindow(p0, 0, 1_200)));

        assertEquals(List.of(500L, 0L), requests.stream().map(ChunkRequest::chunkStart).toList());
        assertTrue(events.isEmpty());
    }
}
