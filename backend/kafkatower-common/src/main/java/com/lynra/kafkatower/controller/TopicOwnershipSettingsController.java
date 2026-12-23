package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.config.ApplicationRestarter;
import com.lynra.kafkatower.model.TopicOwnershipSettings;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/settings/topic-ownership")
public class TopicOwnershipSettingsController {

    private final AdminSettingsStore settingsStore;
    private final ApplicationRestarter applicationRestarter;
    private final Environment environment;

    public TopicOwnershipSettingsController(AdminSettingsStore settingsStore, ApplicationRestarter applicationRestarter, Environment environment) {
        this.settingsStore = settingsStore;
        this.applicationRestarter = applicationRestarter;
        this.environment = environment;
    }

    /** What is in effect: the saved setting, else whatever yml/env configured (off by default). */
    private TopicOwnershipSettings effectiveSettings() {
        return settingsStore.read(TopicOwnershipSettings.SECTION, TopicOwnershipSettings.class).orElseGet(
                () -> new TopicOwnershipSettings(
                        environment.getProperty(TopicOwnershipSettings.ENABLED_PROPERTY, Boolean.class, false)));
    }

    @GetMapping
    public TopicOwnershipSettings get() {
        return effectiveSettings();
    }

    @PutMapping
    public ResponseEntity<SettingsSaveResponse> save(@RequestBody TopicOwnershipSettings requestedSettings) {
        boolean hasSavedSettings = settingsStore.read(TopicOwnershipSettings.SECTION, TopicOwnershipSettings.class).isPresent();
        if (hasSavedSettings && requestedSettings.equals(effectiveSettings())) {
            return ResponseEntity.ok(new SettingsSaveResponse("saved", "No change.", false));
        }
        settingsStore.write(TopicOwnershipSettings.SECTION, requestedSettings);
        applicationRestarter.restart();
        return ResponseEntity.ok(new SettingsSaveResponse("saved",
                "Saved. The application restarts and is back in a few seconds.", true));
    }
}
