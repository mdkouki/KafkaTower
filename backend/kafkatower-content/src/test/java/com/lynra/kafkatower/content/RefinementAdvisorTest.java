package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.SearchEvent.Refinement;
import com.lynra.kafkatower.content.TopicSizeProbe.PartitionSize;
import com.lynra.kafkatower.content.TopicSizeProbe.Tier;
import com.lynra.kafkatower.content.TopicSizeProbe.TopicSize;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefinementAdvisorTest {

    private static final TopicSize TWO_PARTITIONS = new TopicSize(
            List.of(new PartitionSize(0, 0, 6_000_000), new PartitionSize(1, 100, 1_000_100)), Tier.LARGE);

    @Test
    void reportsTheTopicTotalsAndTheTimeSpanAcrossPartitions() {
        SearchEvent event = RefinementAdvisor.advise("orders", TWO_PARTITIONS, Map.of(
                0, new TimestampSampler.Range(2_000L, 8_000L),
                1, new TimestampSampler.Range(1_000L, 9_000L)));

        Refinement refinement = event.refinement();
        assertEquals("refine", event.type());
        assertEquals(7_000_000, refinement.records());
        assertEquals(1_000L, refinement.oldestTimestamp());
        assertEquals(9_000L, refinement.newestTimestamp());
        assertEquals(List.of(6_000_000L, 1_000_000L), refinement.partitions().stream().map(SearchEvent.PartitionStats::records).toList());
        assertEquals(2_000L, refinement.partitions().get(0).oldestTimestamp());
    }

    @Test
    void suggestsTheLargestPartitionAndTheTimeWindow() {
        SearchEvent event = RefinementAdvisor.advise("orders", TWO_PARTITIONS, Map.of(
                0, new TimestampSampler.Range(1_000L, 9_000L), 1, new TimestampSampler.Range(1_000L, 9_000L)));

        List<String> suggestions = event.refinement().suggestions();
        assertEquals(2, suggestions.size());
        assertTrue(suggestions.get(0).contains("partition 0"), suggestions.get(0));
        assertTrue(suggestions.get(1).contains("1970-01-01T00:00:01Z"), suggestions.get(1));
    }

    @Test
    void skipsWhatItCannotKnow() {
        TopicSize single = new TopicSize(List.of(new PartitionSize(0, 0, 6_000_000)), Tier.LARGE);

        SearchEvent event = RefinementAdvisor.advise("orders", single, Map.of());

        assertNull(event.refinement().oldestTimestamp());
        assertNull(event.refinement().newestTimestamp());
        assertTrue(event.refinement().suggestions().isEmpty());
        assertTrue(event.message().contains("orders"));
    }
}
