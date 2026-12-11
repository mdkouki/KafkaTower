package com.lynra.kafkatower.content;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Content search cache and size-tier settings; admin only (everything under {@code /api/admin} is). */
@RestController
@RequestMapping("/api/admin/settings/content-search")
public class ContentSearchSettingsController {

    private final ContentSearchSettingsService settings;

    public ContentSearchSettingsController(ContentSearchSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    public ContentSearchSettings get() {
        return settings.current();
    }

    @PutMapping
    public ContentSearchSettings save(@RequestBody ContentSearchSettings request) {
        try {
            return settings.save(request);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        }
    }
}
