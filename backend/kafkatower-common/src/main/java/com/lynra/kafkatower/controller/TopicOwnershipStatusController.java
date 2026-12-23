package com.lynra.kafkatower.controller;

import com.lynra.kafkatower.model.TopicOwnershipSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells the frontend whether topic ownership is on, so it can hide its views; exists whatever the flag. */
@RestController
@RequestMapping("/api/ownership/status")
public class TopicOwnershipStatusController {

    private final boolean enabled;

    public TopicOwnershipStatusController(@Value("${" + TopicOwnershipSettings.ENABLED_PROPERTY + ":false}") boolean enabled) {
        this.enabled = enabled;
    }

    @GetMapping
    public Status status() {
        return new Status(enabled);
    }

    public record Status(boolean enabled) {}
}
