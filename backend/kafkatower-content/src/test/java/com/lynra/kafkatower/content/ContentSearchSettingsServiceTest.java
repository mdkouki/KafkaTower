package com.lynra.kafkatower.content;

import com.lynra.kafkatower.config.AdminSettingsStore;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContentSearchSettingsServiceTest {

    private static final ContentSearchSettings CUSTOM = new ContentSearchSettings(128, 10, 20_000, 32, 2_000_000);

    private final AdminSettingsStore store = mock(AdminSettingsStore.class);
    private final ChunkCache cache = mock(ChunkCache.class);
    private final ContentSearchSettingsService service = new ContentSearchSettingsService(store, cache);

    @Test
    void usesTheDefaultsWhenNothingWasSaved() {
        when(store.read(ContentSearchSettings.SECTION, ContentSearchSettings.class)).thenReturn(Optional.empty());

        assertEquals(ContentSearchSettings.DEFAULTS, service.current());
        verify(cache).configure(ContentSearchSettings.DEFAULTS.cacheMaxBytes(), ContentSearchSettings.DEFAULTS.cacheTtl());
    }

    @Test
    void usesAndAppliesTheSavedSettingsAndReadsThemOnlyOnce() {
        when(store.read(ContentSearchSettings.SECTION, ContentSearchSettings.class)).thenReturn(Optional.of(CUSTOM));

        assertEquals(CUSTOM, service.current());
        assertEquals(CUSTOM, service.current());

        verify(store, times(1)).read(ContentSearchSettings.SECTION, ContentSearchSettings.class);
        verify(cache).configure(128L * 1024 * 1024, Duration.ofMinutes(10));
    }

    @Test
    void savingStoresAndAppliesTheNewSettingsAtOnce() {
        service.save(CUSTOM);

        verify(store).write(ContentSearchSettings.SECTION, CUSTOM);
        verify(cache).configure(128L * 1024 * 1024, Duration.ofMinutes(10));
        assertEquals(CUSTOM, service.current());
        verify(store, never()).read(any(), any());
    }

    @Test
    void invalidSettingsAreRejectedAndNeitherStoredNorApplied() {
        ContentSearchSettings invalid = new ContentSearchSettings(0, 10, 20_000, 32, 2_000_000);

        assertThrows(IllegalArgumentException.class, () -> service.save(invalid));

        verify(store, never()).write(any(), any());
        verify(cache, never()).configure(anyLong(), any());
    }
}
