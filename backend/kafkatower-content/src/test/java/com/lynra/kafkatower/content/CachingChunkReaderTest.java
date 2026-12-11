package com.lynra.kafkatower.content;

import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.Uuid;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CachingChunkReaderTest {

    private static final String CLUSTER = "prod";
    private final TopicPartition tp = new TopicPartition("orders", 0);
    private final ChunkCache cache = new ChunkCache();
    private final List<ChunkRequest> delegateCalls = new ArrayList<>();
    private boolean delegateComplete = true;

    private final ChunkReader delegate = request -> {
        delegateCalls.add(request);
        List<RawRecord> records = new ArrayList<>();
        for (long offset = request.from(); offset < request.to(); offset++) {
            records.add(TestRecords.record(0, offset, "k", "v"));
        }
        return new ChunkRead(records, delegateComplete);
    };

    private ChunkReader reader(Uuid topicId) {
        return new CachingChunkReader(delegate, cache, CLUSTER, topicId);
    }

    private static List<Long> offsets(ChunkRead read) {
        return read.records().stream().map(RawRecord::offset).toList();
    }

    @Test
    void aCompleteFullChunkIsReadOnceAndThenServedFromCache() {
        ChunkReader reader = reader(Uuid.randomUuid());
        ChunkRequest chunk = ChunkRequest.ending(tp, 1_000, 0);

        ChunkRead first = reader.read(chunk);
        ChunkRead second = reader.read(chunk);

        assertEquals(1, delegateCalls.size());
        assertEquals(offsets(first), offsets(second));
        assertTrue(second.complete());
    }

    @Test
    void anIncompleteReadIsNeverCached() {
        ChunkReader reader = reader(Uuid.randomUuid());
        delegateComplete = false;

        reader.read(ChunkRequest.ending(tp, 1_000, 0));
        reader.read(ChunkRequest.ending(tp, 1_000, 0));

        assertEquals(2, delegateCalls.size());
    }

    @Test
    void theLiveTopChunkIsAlwaysReadFresh() {
        ChunkReader reader = reader(Uuid.randomUuid());

        reader.read(ChunkRequest.ending(tp, 1_200, 0));
        reader.read(ChunkRequest.ending(tp, 1_200, 0));

        assertEquals(2, delegateCalls.size());
    }

    @Test
    void aRecreatedTopicHasANewIdAndMissesTheOldChunks() {
        ChunkRequest chunk = ChunkRequest.ending(tp, 1_000, 0);

        reader(Uuid.randomUuid()).read(chunk);
        reader(Uuid.randomUuid()).read(chunk);

        assertEquals(2, delegateCalls.size());
    }

    @Test
    void chunksOfDifferentClustersDoNotShareEntries() {
        Uuid topicId = Uuid.randomUuid();
        ChunkRequest chunk = ChunkRequest.ending(tp, 1_000, 0);

        reader(topicId).read(chunk);
        new CachingChunkReader(delegate, cache, "staging", topicId).read(chunk);

        assertEquals(2, delegateCalls.size());
    }

    @Test
    void recordsBelowTheCurrentLogStartAreClippedFromACachedChunk() {
        ChunkReader reader = reader(Uuid.randomUuid());
        reader.read(ChunkRequest.ending(tp, 1_000, 0));

        ChunkRead afterRetention = reader.read(ChunkRequest.ending(tp, 1_000, 730));

        assertEquals(1, delegateCalls.size());
        assertEquals(730L, offsets(afterRetention).get(0));
        assertEquals(999L, offsets(afterRetention).get(offsets(afterRetention).size() - 1));
    }

    @Test
    void aChunkCachedFromAHigherStartDoesNotServeARequestReachingFurtherDown() {
        ChunkReader reader = reader(Uuid.randomUuid());
        reader.read(ChunkRequest.ending(tp, 1_000, 730));

        ChunkRead deeper = reader.read(ChunkRequest.ending(tp, 1_000, 0));

        assertEquals(2, delegateCalls.size());
        assertEquals(500L, offsets(deeper).get(0));
    }
}
