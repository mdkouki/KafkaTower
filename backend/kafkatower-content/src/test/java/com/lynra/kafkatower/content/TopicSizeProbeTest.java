package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.TopicSizeProbe.Tier;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.Uuid;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TopicSizeProbeTest {

    private static final ContentSearchSettings SETTINGS = new ContentSearchSettings(256, 5, 1_000, 1, 10_000);
    private static final long MEGABYTE = 1024 * 1024;
    private final TopicPartition p0 = new TopicPartition("t", 0);
    private final TopicPartition p1 = new TopicPartition("t", 1);

    private static TopicCatalog catalogWithBytes(OptionalLong bytes) {
        return new TopicCatalog() {
            @Override
            public Optional<Uuid> topicId(String cluster, String topic) {
                return Optional.empty();
            }

            @Override
            public Optional<Set<String>> topicNames(String cluster) {
                return Optional.empty();
            }

            @Override
            public OptionalLong sizeBytes(String cluster, String topic) {
                return bytes;
            }
        };
    }

    private Tier tierOf(long records, OptionalLong bytes) {
        return new TopicSizeProbe(catalogWithBytes(bytes))
                .probe("c", "t", Map.of(p0, 0L), Map.of(p0, records), SETTINGS).tier();
    }

    @Test
    void upToTheSmallLimitIsSmall() {
        assertEquals(Tier.SMALL, tierOf(1_000, OptionalLong.empty()));
    }

    @Test
    void aboveTheSmallLimitIsMedium() {
        assertEquals(Tier.MEDIUM, tierOf(1_001, OptionalLong.empty()));
    }

    @Test
    void upToTheLargeLimitIsStillMedium() {
        assertEquals(Tier.MEDIUM, tierOf(10_000, OptionalLong.empty()));
    }

    @Test
    void aboveTheLargeLimitIsLarge() {
        assertEquals(Tier.LARGE, tierOf(10_001, OptionalLong.empty()));
    }

    @Test
    void fewButHugeRecordsAreMediumWhenTheSizeIsKnown() {
        assertEquals(Tier.MEDIUM, tierOf(10, OptionalLong.of(MEGABYTE + 1)));
        assertEquals(Tier.SMALL, tierOf(10, OptionalLong.of(MEGABYTE)));
    }

    @Test
    void anUnreadableSizeFallsBackToTheRecordCount() {
        assertEquals(Tier.SMALL, tierOf(10, OptionalLong.empty()));
    }

    @Test
    void recordsAreCountedAcrossPartitionsFromTheirLogStart() {
        TopicSizeProbe.TopicSize size = new TopicSizeProbe(catalogWithBytes(OptionalLong.empty()))
                .probe("c", "t", Map.of(p0, 100L, p1, 0L), Map.of(p0, 400L, p1, 50L), SETTINGS);

        assertEquals(350, size.records());
        assertEquals(0, size.partitions().get(0).partition());
        assertEquals(300, size.partitions().get(0).records());
        assertEquals(50, size.partitions().get(1).records());
    }
}
