package com.lynra.kafkatower.ownership.frontend;

import com.lynra.kafkatower.agents.core.specialist.FrontendModule;
import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import org.springframework.stereotype.Component;

/**
 * Declares the topic ownership views (Teams, Requests, Archive, History) as a menu entry, present only
 * while the feature is on. The Svelte page lives under key {@code "ownership"} in
 * {@code frontend/src/modules/pages.js}.
 */
@Component
@ConditionalOnTopicOwnershipEnabled
public class OwnershipFrontendModule implements FrontendModule {

    @Override
    public String key() {
        return "ownership";
    }

    @Override
    public String menuLabel() {
        return "Ownership";
    }
}
