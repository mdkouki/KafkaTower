package com.lynra.kafkatower.content;

import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkRequestTest {

    private final TopicPartition tp = new TopicPartition("t", 0);

    @Test
    void chunkEndingMidChunkIsTheLiveTopChunkAndNeverCacheable() {
        ChunkRequest top = ChunkRequest.ending(tp, 1_200, 0);

        assertEquals(1_000, top.chunkStart());
        assertEquals(1_000, top.from());
        assertFalse(top.cacheable());
    }

    @Test
    void chunkEndingOnABoundaryIsTheFullChunkBelowIt() {
        ChunkRequest full = ChunkRequest.ending(tp, 1_000, 0);

        assertEquals(500, full.chunkStart());
        assertEquals(500, full.from());
        assertTrue(full.cacheable());
    }

    @Test
    void boundariesStayPutWhileTheEndOffsetMoves() {
        assertEquals(ChunkRequest.ending(tp, 1_100, 0).chunkStart() - 500, ChunkRequest.ending(tp, 1_000, 0).chunkStart());
        assertEquals(ChunkRequest.ending(tp, 1_000, 0), ChunkRequest.ending(tp, 1_000, 0));
    }

    @Test
    void windowStartClipsTheChunkButKeepsItAlignedAndCacheable() {
        ChunkRequest clipped = ChunkRequest.ending(tp, 1_000, 730);

        assertEquals(500, clipped.chunkStart());
        assertEquals(730, clipped.from());
        assertTrue(clipped.cacheable());
    }
}
