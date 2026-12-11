package com.lynra.kafkatower.content;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ContentSearchSettingsTest {

    @Test
    void defaultsAreValidAndMatchThePlan() {
        ContentSearchSettings defaults = ContentSearchSettings.DEFAULTS;

        assertDoesNotThrow(defaults::validate);
        assertEquals(256L * 1024 * 1024, defaults.cacheMaxBytes());
        assertEquals(Duration.ofMinutes(5), defaults.cacheTtl());
        assertEquals(50_000, defaults.smallMaxRecords());
        assertEquals(64L * 1024 * 1024, defaults.smallMaxBytes());
        assertEquals(5_000_000, defaults.largeMinRecords());
    }

    @Test
    void cacheSizeMustBePositiveAndBounded() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(0, 5, 50_000, 1, 5_000_000).validate());
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(8_193, 5, 50_000, 64, 5_000_000).validate());
    }

    @Test
    void cacheLifetimeMustBePositiveAndBounded() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(256, 0, 50_000, 64, 5_000_000).validate());
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(256, 24 * 60 + 1, 50_000, 64, 5_000_000).validate());
    }

    @Test
    void aSmallTopicMustFitInTheCache() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(64, 5, 50_000, 65, 5_000_000).validate());
        assertDoesNotThrow(() -> new ContentSearchSettings(64, 5, 50_000, 64, 5_000_000).validate());
    }

    @Test
    void theLargeLimitMustBeAboveTheSmallLimit() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(256, 5, 50_000, 64, 50_000).validate());
        assertDoesNotThrow(() -> new ContentSearchSettings(256, 5, 50_000, 64, 50_001).validate());
    }

    @Test
    void theSmallRecordLimitMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> new ContentSearchSettings(256, 5, 0, 64, 5_000_000).validate());
    }
}
