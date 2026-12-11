package com.lynra.kafkatower.content;

import com.lynra.kafkatower.config.AdminSettingsStore;
import org.springframework.stereotype.Service;

/** The content search settings in effect: the saved ones, else the defaults. Saving applies them to the chunk cache at once. */
@Service
public class ContentSearchSettingsService {

    private final AdminSettingsStore store;
    private final ChunkCache cache;
    private volatile ContentSearchSettings current;

    public ContentSearchSettingsService(AdminSettingsStore store, ChunkCache cache) {
        this.store = store;
        this.cache = cache;
    }

    public ContentSearchSettings current() {
        ContentSearchSettings settings = current;
        return settings != null ? settings : load();
    }

    private synchronized ContentSearchSettings load() {
        if (current == null) {
            apply(store.read(ContentSearchSettings.SECTION, ContentSearchSettings.class).orElse(ContentSearchSettings.DEFAULTS));
        }
        return current;
    }

    /** @throws IllegalArgumentException if a setting is out of range */
    public synchronized ContentSearchSettings save(ContentSearchSettings settings) {
        settings.validate();
        store.write(ContentSearchSettings.SECTION, settings);
        apply(settings);
        return settings;
    }

    private void apply(ContentSearchSettings settings) {
        cache.configure(settings.cacheMaxBytes(), settings.cacheTtl());
        current = settings;
    }
}
