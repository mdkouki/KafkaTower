package com.lynra.kafkatower.access;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipDisabled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Every topic is accessible; in effect while topic ownership is switched off. */
@Component
@ConditionalOnTopicOwnershipDisabled
public class AllowAllTopicAccess implements TopicAccess {

    @Override
    public boolean canAccess(Authentication user, String cluster, String topic) {
        return true;
    }

    @Override
    public boolean isUnrestricted(Authentication user) {
        return true;
    }
}
