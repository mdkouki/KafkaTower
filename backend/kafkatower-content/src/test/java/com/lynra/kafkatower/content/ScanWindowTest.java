package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.OffsetAndTimestamp;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScanWindowTest {

    private final TopicPartition p0 = new TopicPartition("t", 0);
    private final Map<TopicPartition, Long> begin = Map.of(p0, 100L);
    private final Map<TopicPartition, Long> end = Map.of(p0, 900L);

    @SuppressWarnings("unchecked")
    private final Consumer<byte[], byte[]> consumer = mock(Consumer.class);

    private void timeIndex(long timestamp, Long offset) {
        Map<TopicPartition, OffsetAndTimestamp> answer = new HashMap<>();
        answer.put(p0, offset == null ? null : new OffsetAndTimestamp(offset, timestamp));
        when(consumer.offsetsForTimes(Map.of(p0, timestamp), Duration.ofSeconds(10))).thenReturn(answer);
    }

    @Test
    void theWholeWindowIsTheRetainedLog() {
        assertEquals(List.of(new ScanWindow(p0, 100, 900)), ScanWindow.whole(begin, end));
    }

    @Test
    void fromStartsAtTheFirstOffsetAtOrAfterThatTime() {
        timeIndex(5_000, 400L);

        assertEquals(List.of(new ScanWindow(p0, 400, 900)), ScanWindow.between(consumer, begin, end, 5_000L, null));
    }

    @Test
    void toIsInclusiveSoItEndsAtTheFirstOffsetAfterThatTime() {
        timeIndex(7_001, 650L);

        assertEquals(List.of(new ScanWindow(p0, 100, 650)), ScanWindow.between(consumer, begin, end, null, 7_000L));
    }

    @Test
    void aTimeBeforeTheLogStartDoesNotReachBelowRetention() {
        timeIndex(10, 20L);

        assertEquals(100, ScanWindow.between(consumer, begin, end, 10L, null).get(0).start());
    }

    @Test
    void fromAfterTheNewestRecordLeavesAnEmptyWindow() {
        timeIndex(9_999, null);

        assertTrue(ScanWindow.between(consumer, begin, end, 9_999L, null).get(0).isEmpty());
    }

    @Test
    void toAfterTheNewestRecordKeepsTheEnd() {
        timeIndex(9_999, null);

        assertEquals(900, ScanWindow.between(consumer, begin, end, null, 9_998L).get(0).end());
    }

    @Test
    void fromAndToTogetherSelectTheTimeWindow() {
        timeIndex(5_000, 400L);
        timeIndex(7_001, 650L);

        assertEquals(List.of(new ScanWindow(p0, 400, 650)), ScanWindow.between(consumer, begin, end, 5_000L, 7_000L));
    }

    @Test
    void aMissingAnswerFromTheBrokerMeansNoRecordsFound() {
        when(consumer.offsetsForTimes(anyMap(), any(Duration.class))).thenReturn(null);

        assertTrue(ScanWindow.between(consumer, begin, end, 5_000L, null).get(0).isEmpty());
    }
}
